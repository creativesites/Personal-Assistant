/**
 * GET /api/documents/addressees?q=&limit=20
 *
 * For the "Bill to" picker: people and companies the owner has billed before
 * (structuredData.billTo / manualContact on their documents), plus matching
 * contacts. Most recently used first; documents' entries before plain contacts.
 * See docs/STUDIO_DOCUMENTS_LINK_PLAN.md §1.
 */
import type { FastifyInstance } from 'fastify'
import { db } from '../lib/db'
import { authenticate } from '../plugins/authenticate'
import { CONTACT_NAME } from '../lib/contact-match'

type Addressee = {
  source: 'document' | 'contact'
  name: string
  company: string | null
  email: string | null
  phone: string | null
  address: string | null
  contactId: string | null
  lastUsedAt: string | null
}

export async function documentAddresseeRoutes(fastify: FastifyInstance) {
  fastify.get('/api/documents/addressees', { preHandler: authenticate }, async (request) => {
    const { userId } = request.user as { userId: string }
    const qs = request.query as { q?: string; limit?: string }
    const q = (qs.q ?? '').trim()
    const limit = Math.min(Math.max(parseInt(qs.limit ?? '20', 10) || 20, 1), 50)
    const like = `%${q.replace(/[%_\\]/g, (m) => `\\${m}`)}%`

    const { rows: fromDocs } = await db.query(
      `SELECT DISTINCT ON (lower(a->>'name'))
              a->>'name' AS name, a->>'company' AS company, a->>'email' AS email, a->>'phone' AS phone,
              a->>'address' AS address, COALESCE(a->>'contactId', d.contact_id::text) AS contact_id, d.created_at
       FROM documents d
       CROSS JOIN LATERAL (VALUES (COALESCE(d.structured_data->'billTo', d.structured_data->'manualContact'))) v(a)
       WHERE d.user_id = $1 AND a IS NOT NULL AND jsonb_typeof(a) = 'object' AND COALESCE(a->>'name', '') <> ''
         AND ($2 = '' OR a->>'name' ILIKE $3 OR a->>'company' ILIKE $3 OR a->>'email' ILIKE $3)
       ORDER BY lower(a->>'name'), d.created_at DESC`,
      [userId, q, like])
    fromDocs.sort((x, y) => new Date(y.created_at).getTime() - new Date(x.created_at).getTime())

    const { rows: contacts } = await db.query(
      `SELECT co.id, ${CONTACT_NAME} AS name, co.company, co.email, co.phone_number, co.last_message_at
       FROM contacts co
       WHERE co.user_id = $1 AND NOT co.is_group AND co.merged_into_id IS NULL
         AND COALESCE(NULLIF(co.custom_name, ''), NULLIF(co.display_name, '')) IS NOT NULL
         AND ($2 = '' OR ${CONTACT_NAME} ILIKE $3 OR co.company ILIKE $3 OR co.email ILIKE $3 OR co.phone_number ILIKE $3)
       ORDER BY (co.customer_status = 'customer') DESC, co.last_message_at DESC NULLS LAST
       LIMIT $4`,
      [userId, q, like, limit])

    const out: Addressee[] = []
    const seen = new Set<string>()
    for (const r of fromDocs) {
      const key = String(r.name).toLowerCase()
      if (seen.has(key)) continue
      seen.add(key)
      out.push({ source: 'document', name: r.name, company: r.company || null, email: r.email || null, phone: r.phone || null,
        address: r.address || null, contactId: r.contact_id || null, lastUsedAt: new Date(r.created_at).toISOString() })
    }
    for (const r of contacts) {
      const key = String(r.name).toLowerCase()
      if (seen.has(key)) continue
      seen.add(key)
      out.push({ source: 'contact', name: r.name, company: r.company || null, email: r.email || null,
        phone: r.phone_number || null, address: null, contactId: r.id,
        lastUsedAt: r.last_message_at ? new Date(r.last_message_at).toISOString() : null })
    }
    return { addressees: out.slice(0, limit) }
  })
}
