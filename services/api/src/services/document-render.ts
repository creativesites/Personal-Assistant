import * as fs from 'fs/promises';
import { db } from '../lib/db';
import { config } from '../config';
import {
  renderDocumentPdf, renderResumePdf, renderCoverLetterPdf, renderReferenceSheetPdf, renderPortfolioPdf,
  storagePathFor,
} from '../lib/pdf/render';
import { buildBusinessContext, buildDocumentContext } from '../lib/pdf/context';
import type { BusinessProfileRow, ContactRow, DocumentRow } from '../lib/pdf/context';
import type { BusinessContext, DocumentContext, ContactContext } from '@zuri/pdf-templates';

// CV Studio Phase 9 (docs/CV_STUDIO_PLAN.md §12, §13) — the four letter-
// shaped Supporting Document types added this phase reuse cover_letter's
// exact render path/structured_data shape; reference_sheet/portfolio_pdf
// get their own templates but share the same "no business/contact" render
// branch as resume/cover_letter below.
const CAREER_DOCUMENT_TYPES = new Set([
  'resume', 'cover_letter', 'application_letter', 'expression_of_interest',
  'personal_statement', 'motivation_letter', 'reference_sheet', 'portfolio_pdf',
]);

export interface RenderResult {
  id: string;
  status: string;
  storagePath: string;
  aiSummary: string | null;
}

// Node/TS port of services/intelligence/app/services/document_generator.py's
// render_and_save() — the rendering-engine swap (Jinja2+Playwright -> this)
// changes nothing about how ai_summary/embedding are computed, since those
// are purely derived from structured_data text, never from the rendered PDF
// bytes. That computation stays in Python (it's where the AI client lives)
// and is triggered here as a fire-and-forget follow-up call so the PDF
// response doesn't wait on it — same non-blocking feel as before.
type DocumentRowFull = DocumentRow & {
  id: string; status: string; template_id: string | null; business_profile_id: string | null; contact_id: string | null;
};

// Resolves the exact same {businessProfile, contact, layoutKey} triple
// renderAndSaveDocument() always has — factored out so both the server
// render path (headless flows) and getDocumentRenderContext() (the
// frontend's client-side render path, see docs/PDF_TEMPLATE_GUIDE.md) pick
// the identical brand profile/contact/template, never two implementations
// silently drifting on which business profile "wins".
async function resolveRenderInputs(document: DocumentRowFull, userId: string) {
  // Reusable named Brand Profiles — a document pinned to a specific
  // business_profile_id (e.g. invoicing as a side company) renders with
  // that profile's logo/address/bank details instead of the user's default.
  const { rows: [businessProfile] } = document.business_profile_id
    ? await db.query<BusinessProfileRow & { default_template_id: string | null }>(
        'SELECT * FROM business_profiles WHERE id = $1 AND user_id = $2', [document.business_profile_id, userId],
      )
    : await db.query<BusinessProfileRow & { default_template_id: string | null }>(
        'SELECT * FROM business_profiles WHERE user_id = $1 AND is_default = true', [userId],
      );

  let contact: ContactRow | null = null;
  // "Bill to" can differ from the linked contact (who it's sent to and whose
  // timeline it sits on): structured_data.billTo wins for the PDF.
  const billTo = document.structured_data?.billTo as
    { name?: string; company?: string | null; email?: string | null; phone?: string | null; address?: string | null } | null | undefined;
  if (billTo?.name) {
    contact = {
      custom_name: billTo.name,
      display_name: null,
      phone_number: billTo.phone || null,
      company: billTo.company || null,
      email: billTo.email || null,
      address: billTo.address || null,
    };
  } else if (document.contact_id) {
    const { rows: [contactRow] } = await db.query<ContactRow>(
      'SELECT custom_name, display_name, phone_number, company, email, whatsapp_jid FROM contacts WHERE id = $1',
      [document.contact_id],
    );
    contact = contactRow ?? null;
  } else {
    // No linked contact — e.g. /documents/new's "enter client details
    // manually" path — fall back to the freeform contact stashed in
    // structured_data at creation time (see createBody's manualContact).
    const manual = document.structured_data?.manualContact as
      { name: string; company?: string; email?: string; phone?: string } | null | undefined;
    if (manual) {
      contact = {
        custom_name: manual.name,
        display_name: null,
        phone_number: manual.phone ?? null,
        company: manual.company ?? null,
        email: manual.email ?? null,
      };
    }
  }

  let layoutKey = 'minimal';
  const templateId = document.template_id ?? businessProfile?.default_template_id ?? null;
  if (templateId) {
    const { rows: [template] } = await db.query<{ layout_key: string }>(
      'SELECT layout_key FROM document_templates WHERE id = $1', [templateId],
    );
    if (template) layoutKey = template.layout_key;
  }

  return { businessProfile: businessProfile ?? null, contact, layoutKey };
}

export async function renderAndSaveDocument(documentId: string, userId: string): Promise<RenderResult> {
  const { rows: [document] } = await db.query<DocumentRowFull>(
    'SELECT * FROM documents WHERE id = $1 AND user_id = $2', [documentId, userId],
  );
  if (!document) throw new NotFoundError('Document not found');

  if (CAREER_DOCUMENT_TYPES.has(document.document_type)) {
    return renderAndSaveResumeOrCoverLetter(document, documentId, userId);
  }

  const { businessProfile, contact, layoutKey } = await resolveRenderInputs(document, userId);
  const pdfBuffer = await renderDocumentPdf(document, businessProfile, contact, layoutKey);
  return persistRenderedPdf(documentId, userId, document.status, pdfBuffer);
}

// The bookkeeping half of renderAndSaveDocument() — write bytes to storage,
// flip draft->generated, log the document_events row, kick off the
// fire-and-forget summarize call — extracted so the client-side render path
// (the browser renders the PDF, then POSTs the resulting bytes here) gets
// identical bookkeeping to the server-side render path, without a second,
// drifting copy of this logic.
export async function persistRenderedPdf(
  documentId: string, userId: string, currentStatus: string, pdfBuffer: Buffer,
): Promise<RenderResult> {
  const storagePath = await storagePathFor(userId, documentId);
  await fs.writeFile(storagePath, pdfBuffer);

  const newStatus = currentStatus === 'draft' ? 'generated' : currentStatus;

  await db.query(
    `UPDATE documents SET storage_path = $1, status = $2, updated_at = NOW() WHERE id = $3`,
    [storagePath, newStatus, documentId],
  );
  await db.query(
    `INSERT INTO document_events (document_id, event_type, metadata) VALUES ($1, 'generated', '{}')`,
    [documentId],
  );

  // Fire-and-forget — ai_summary/embedding are advisory metadata, not part
  // of what makes a PDF "generated"; don't make the caller wait on them.
  summarizeDocument(documentId, userId).catch(() => {});

  return { id: documentId, status: newStatus, storagePath, aiSummary: null };
}

export interface DocumentRenderContext {
  documentType: string;
  templateKey: string;
  document: DocumentContext;
  business: BusinessContext;
  contact: ContactContext;
}

// The data-only counterpart to renderAndSaveDocument() — assembles exactly
// what a business-document template needs (see @zuri/pdf-templates'
// TemplateProps) without rendering anything, so the frontend can fetch this
// once and render client-side using the user's actually-chosen template
// (see docs/PDF_TEMPLATE_GUIDE.md). CAREER_DOCUMENT_TYPES (resume/cover
// letter/etc.) aren't business/contact-shaped documents — callers should
// route those through the career-specific endpoints instead.
export async function getDocumentRenderContext(documentId: string, userId: string): Promise<DocumentRenderContext> {
  const { rows: [document] } = await db.query<DocumentRowFull>(
    'SELECT * FROM documents WHERE id = $1 AND user_id = $2', [documentId, userId],
  );
  if (!document) throw new NotFoundError('Document not found');
  if (CAREER_DOCUMENT_TYPES.has(document.document_type)) {
    throw new UnsupportedDocumentTypeError(document.document_type);
  }

  const { businessProfile, contact, layoutKey } = await resolveRenderInputs(document, userId);
  const business = await buildBusinessContext(businessProfile, document.signature_id);
  const { document: documentContext, contact: contactContext } = buildDocumentContext(document, contact);

  return { documentType: document.document_type, templateKey: layoutKey, document: documentContext, business, contact: contactContext };
}

// Career & Growth Engine Phase 3 — resume/cover_letter documents have no
// business/contact, only the user themselves, so this is a fully separate
// path from the business/contact-shaped renderAndSaveDocument above rather
// than threading nulls through buildBusinessContext/buildDocumentContext.
async function renderAndSaveResumeOrCoverLetter(
  document: DocumentRow & { id: string; status: string; document_type: string; structured_data: any },
  documentId: string, userId: string,
): Promise<RenderResult> {
  const { rows: [user] } = await db.query<{ full_name: string | null; email: string }>(
    'SELECT full_name, email FROM users WHERE id = $1', [userId],
  );
  const { rows: [careerProfile] } = await db.query<{ linkedin_url: string | null; github_url: string | null; country: string | null }>(
    'SELECT linkedin_url, github_url, country FROM career_profiles WHERE user_id = $1', [userId],
  );
  const fullName = user?.full_name || user?.email || 'Applicant';
  const contactLine = [user?.email, careerProfile?.country, careerProfile?.linkedin_url, careerProfile?.github_url]
    .filter(Boolean).join(' · ');

  const pdfBuffer = document.document_type === 'resume'
    ? await renderResumePdf(document.structured_data ?? {}, fullName, contactLine)
    : document.document_type === 'reference_sheet'
    ? await renderReferenceSheetPdf(document.structured_data ?? {}, fullName, contactLine)
    : document.document_type === 'portfolio_pdf'
    ? await renderPortfolioPdf(document.structured_data ?? {}, fullName, contactLine)
    : await renderCoverLetterPdf(document.structured_data ?? {}, fullName, contactLine); // every letter-shaped type

  const storagePath = await storagePathFor(userId, documentId);
  await fs.writeFile(storagePath, pdfBuffer);

  const newStatus = document.status === 'draft' ? 'generated' : document.status;
  await db.query(
    `UPDATE documents SET storage_path = $1, status = $2, updated_at = NOW() WHERE id = $3`,
    [storagePath, newStatus, documentId],
  );
  await db.query(
    `INSERT INTO document_events (document_id, event_type, metadata) VALUES ($1, 'generated', '{}')`,
    [documentId],
  );

  summarizeDocument(documentId, userId).catch(() => {});

  return { id: documentId, status: newStatus, storagePath, aiSummary: null };
}

async function summarizeDocument(documentId: string, userId: string): Promise<void> {
  const intelligenceUrl = process.env.INTELLIGENCE_SERVICE_URL ?? config.INTELLIGENCE_SERVICE_URL;
  await fetch(`${intelligenceUrl}/internal/documents/${documentId}/summarize`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ user_id: userId }),
  });
}

export class NotFoundError extends Error {}
export class UnsupportedDocumentTypeError extends Error {}
