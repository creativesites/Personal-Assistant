import type { FastifyInstance } from 'fastify';
import { jidForPhone } from '../lib/contact-match';
import { db } from '../lib/db';
import { authenticate } from '../plugins/authenticate';
import { mergeContacts } from '../lib/contact-merge';

// Business Workspace Phase 2 §7 — the Inbox AI Action card's signal.
// 'quoted' means the customer asked for pricing; if a live quotation
// already exists there's nothing new to suggest.
function buildDocumentSuggestion(productRows: any[], openQuotationRow: any) {
  if (parseInt(openQuotationRow?.n ?? '0', 10) > 0) return null;

  const quoted = productRows.filter((p) => p.relation_type === 'quoted');
  if (quoted.length === 0) return null;

  const currency = quoted[0].currency ?? 'ZMW';
  let estimatedTotalCents = 0;
  const products = quoted.map((p) => {
    const unitPriceCents = p.price !== null ? Math.round(parseFloat(p.price) * 100) : 0;
    const quantity = p.quantity ?? 1;
    estimatedTotalCents += unitPriceCents * quantity;
    return { productId: p.product_id, name: p.product_name, quantity, unitPriceCents };
  });

  return { products, currency, estimatedTotalCents };
}

// Business Workspace Phase 2 §5 — a derived label, deliberately not a
// stored column: deals.stage remains the one source of truth pre-close,
// this just names the post-close stages from data that already exists
// (document status/paid_at), so it can never drift from what it describes.
const PRE_CLOSE_STAGES = ['discovery', 'qualified', 'proposal', 'negotiation'];
const THIRTY_DAYS_MS = 30 * 24 * 60 * 60 * 1000;

function deriveBusinessStage(deal: any, latestInvoice: any): string | null {
  if (deal && PRE_CLOSE_STAGES.includes(deal.stage)) {
    return deal.stage[0].toUpperCase() + deal.stage.slice(1);
  }
  if (deal?.stage === 'closed_lost') return 'Lost';
  if (deal?.stage === 'closed_won') {
    if (!latestInvoice || latestInvoice.status !== 'paid') return 'Invoice';
    const paidAt = latestInvoice.paid_at ? new Date(latestInvoice.paid_at).getTime() : null;
    if (paidAt && Date.now() - paidAt < THIRTY_DAYS_MS) return 'Payment';
    return 'Support';
  }
  return null;
}

export async function contactsRoutes(fastify: FastifyInstance): Promise<void> {

  // ── List contacts ──────────────────────────────────────────────────────────
  fastify.get('/api/contacts', { preHandler: authenticate }, async (request, reply) => {
    const { userId } = request.user as { userId: string };

    const { rows } = await db.query(
      `SELECT
        co.id,
        COALESCE(NULLIF(co.custom_name, ''), NULLIF(co.display_name, ''), '+' || co.phone_number, CASE WHEN co.is_group THEN 'WhatsApp group' ELSE 'WhatsApp contact' END) AS name,
        co.phone_number,
        co.avatar_url,
        co.email,
        co.company,
        co.job_title,
        co.industry,
        co.notes,
        co.customer_status,
        co.pipeline_stage,
        co.lead_score,
        co.last_message_at,
        r.id AS relationship_id,
        COALESCE(r.relationship_type, 'acquaintance') AS relationship_type,
        COALESCE(r.importance_tier, 3) AS importance_tier,
        COALESCE(r.health_score, 70) AS health_score,
        COALESCE(r.health_trend, 'stable') AS health_trend,
        r.last_interaction_at,
        cp.personality_summary,
        cp.mood_baseline,
        ARRAY_REMOVE(ARRAY_AGG(DISTINCT ct.tag ORDER BY ct.tag), NULL) AS tags,
        COALESCE((
          SELECT COUNT(*) FROM contact_insights ci
          WHERE ci.contact_id = co.id AND ci.user_id = $1 AND ci.is_active = TRUE
        ), 0)::int AS insight_count,
        COALESCE((
          SELECT COUNT(*) FROM proactive_queue pq
          WHERE pq.contact_id = co.id AND pq.user_id = $1 AND pq.status = 'pending'
        ), 0)::int AS pending_actions
      FROM contacts co
      LEFT JOIN relationships r        ON r.contact_id  = co.id AND r.user_id  = $1
      LEFT JOIN contact_profiles cp    ON cp.contact_id = co.id AND cp.user_id = $1
      LEFT JOIN contact_tags ct        ON ct.contact_id = co.id AND ct.user_id = $1
      WHERE co.user_id = $1 AND co.is_group = false AND co.archived_at IS NULL AND co.merged_into_id IS NULL
      GROUP BY co.id, r.id, cp.id
      ORDER BY r.importance_tier ASC NULLS LAST, co.last_message_at DESC NULLS LAST
      LIMIT 500`,
      [userId],
    );

    return reply.send({
      contacts: rows.map((r: any) => ({
        id: r.id,
        name: r.name,
        phone: r.phone_number,
        email: r.email,
        company: r.company,
        jobTitle: r.job_title,
        industry: r.industry,
        notes: r.notes,
        avatarUrl: r.avatar_url,
        customerStatus: r.customer_status,
        pipelineStage: r.pipeline_stage,
        leadScore: r.lead_score,
        lastMessageAt: r.last_message_at,
        tags: r.tags ?? [],
        relationship: {
          type: r.relationship_type,
          importanceTier: r.importance_tier,
          healthScore: r.health_score,
          healthTrend: r.health_trend,
          lastInteractionAt: r.last_interaction_at,
        },
        profile: r.personality_summary
          ? { personalitySummary: r.personality_summary, moodBaseline: r.mood_baseline }
          : null,
        insightCount: r.insight_count,
        pendingActions: r.pending_actions,
      })),
    });
  });

  // ── Get single contact ─────────────────────────────────────────────────────
  fastify.get('/api/contacts/:id', { preHandler: authenticate }, async (request, reply) => {
    const { userId } = request.user as { userId: string };
    const { id } = request.params as { id: string };

    const { rows: [contact] } = await db.query(
      `SELECT
        co.id,
        co.whatsapp_jid,
        co.phone_number,
        co.display_name,
        co.custom_name,
        COALESCE(NULLIF(co.custom_name, ''), NULLIF(co.display_name, ''), '+' || co.phone_number, CASE WHEN co.is_group THEN 'WhatsApp group' ELSE 'WhatsApp contact' END) AS name,
        co.avatar_url,
        co.email,
        co.company,
        co.job_title,
        co.industry,
        co.website,
        co.notes,
        co.customer_status,
        co.pipeline_stage,
        co.lead_score,
        co.source,
        co.source_product_id,
        pr.name AS source_product_name,
        co.source_social_post_id,
        sp.caption AS source_social_post_caption,
        co.last_message_at,
        co.created_at,
        r.id AS relationship_id,
        COALESCE(r.relationship_type, 'acquaintance') AS relationship_type,
        COALESCE(r.importance_tier, 3) AS importance_tier,
        COALESCE(r.health_score, 70) AS health_score,
        COALESCE(r.health_trend, 'stable') AS health_trend,
        r.last_interaction_at,
        r.notes AS relationship_notes,
        COALESCE(r.network_value, '{}') AS network_value,
        cp.personality_summary,
        cp.communication_style,
        cp.emotional_patterns,
        cp.known_triggers,
        cp.current_life_context,
        cp.mood_baseline,
        cp.preferences,
        cp.goals,
        cp.pain_points,
        cp.buying_behaviour,
        cp.relationship_stage,
        COALESCE(cp.locked_fields, '{}')      AS locked_fields,
        COALESCE(cp.user_edited_fields, '{}') AS user_edited_fields,
        cp.updated_at AS profile_updated_at
      FROM contacts co
      LEFT JOIN relationships r     ON r.contact_id  = co.id AND r.user_id  = $2
      LEFT JOIN contact_profiles cp ON cp.contact_id = co.id AND cp.user_id = $2
      LEFT JOIN products pr         ON pr.id = co.source_product_id
      LEFT JOIN social_posts sp     ON sp.id = co.source_social_post_id
      WHERE co.id = $1 AND co.user_id = $2`,
      [id, userId],
    );

    if (!contact) return reply.code(404).send({ error: 'Contact not found' });

    const [insights, healthLogs, msgStats, tagsResult, proactiveResult, eventsResult, opportunitiesResult, connectionsResult, productsResult, lifeEventsResult, openQuotationResult] = await Promise.all([
      db.query(
        `SELECT id, insight_key, insight_value, confidence, supporting_text, created_at
         FROM contact_insights
         WHERE contact_id = $1 AND user_id = $2 AND is_active = TRUE
         ORDER BY confidence DESC NULLS LAST, created_at DESC
         LIMIT 50`,
        [id, userId],
      ),
      db.query(
        `SELECT rhl.health_score, rhl.previous_score, rhl.change_reason,
                rhl.contributing_factors, rhl.logged_at
         FROM relationship_health_logs rhl
         JOIN relationships r ON r.id = rhl.relationship_id
         WHERE r.contact_id = $1 AND r.user_id = $2
         ORDER BY rhl.logged_at DESC
         LIMIT 20`,
        [id, userId],
      ),
      db.query(
        `SELECT
          COUNT(*)                                          AS total_messages,
          COUNT(*) FILTER (WHERE m.sender_type = 'user')    AS sent,
          COUNT(*) FILTER (WHERE m.sender_type = 'contact') AS received,
          MAX(m.whatsapp_timestamp)                         AS last_message_at
         FROM messages m
         JOIN conversations c ON c.id = m.conversation_id
         WHERE c.contact_id = $1 AND c.user_id = $2`,
        [id, userId],
      ),
      db.query(
        `SELECT tag FROM contact_tags WHERE contact_id = $1 AND user_id = $2 ORDER BY tag`,
        [id, userId],
      ),
      db.query(
        `SELECT id, suggestion_type, title, body, draft_message, priority
         FROM proactive_queue
         WHERE contact_id = $1 AND user_id = $2 AND status = 'pending'
         ORDER BY priority ASC, created_at DESC
         LIMIT 3`,
        [id, userId],
      ),
      db.query(
        `SELECT id, event_type, title, event_date::text AS event_date, is_recurring, confidence_score
         FROM events
         WHERE contact_id = $1 AND user_id = $2 AND event_date >= CURRENT_DATE
         ORDER BY event_date ASC
         LIMIT 5`,
        [id, userId],
      ),
      db.query(
        `SELECT id, opportunity_type, title, description, estimated_value_cents, confidence, detected_at
         FROM opportunities
         WHERE contact_id = $1 AND user_id = $2 AND status = 'open'
           AND (expires_at IS NULL OR expires_at > NOW())
         ORDER BY confidence DESC, detected_at DESC
         LIMIT 10`,
        [id, userId],
      ),
      db.query(
        `WITH conn AS (
           SELECT rc.id, rc.connection_type, rc.confidence, rc.source,
                  CASE WHEN rc.contact_a_id = $1 THEN rc.contact_b_id ELSE rc.contact_a_id END AS other_contact_id
           FROM relationship_connections rc
           WHERE rc.user_id = $2 AND (rc.contact_a_id = $1 OR rc.contact_b_id = $1) AND rc.is_active = TRUE
         )
         SELECT conn.id, conn.connection_type, conn.confidence, conn.source, conn.other_contact_id,
                COALESCE(oc.custom_name, oc.display_name, oc.phone_number) AS other_contact_name
         FROM conn
         JOIN contacts oc ON oc.id = conn.other_contact_id
         ORDER BY conn.confidence DESC
         LIMIT 20`,
        [id, userId],
      ),
      db.query(
        `SELECT cp.id, cp.relation_type, cp.quantity, cp.updated_at,
                cp.warranty_expires_at::text AS warranty_expires_at,
                cp.replacement_predicted_at::text AS replacement_predicted_at,
                p.id AS product_id, p.name AS product_name, p.price, p.currency
         FROM contact_products cp
         JOIN products p ON p.id = cp.product_id
         WHERE cp.contact_id = $1 AND cp.user_id = $2
         ORDER BY cp.updated_at DESC
         LIMIT 20`,
        [id, userId],
      ),
      db.query(
        `SELECT id, event_type, title, event_date::text AS event_date, created_at
         FROM contact_life_events
         WHERE contact_id = $1 AND user_id = $2
         ORDER BY COALESCE(event_date, created_at::date) DESC
         LIMIT 20`,
        [id, userId],
      ),
      // Business Workspace Phase 2 §7's Inbox AI Action card is driven by
      // this exact signal (contact_products relation_type='quoted') — no new
      // detector, just a check that a quotation doesn't already exist.
      db.query(
        `SELECT COUNT(*) AS n FROM documents
         WHERE contact_id = $1 AND user_id = $2 AND document_type = 'quotation'
           AND status NOT IN ('rejected', 'expired', 'archived')`,
        [id, userId],
      ),
    ]);

    return reply.send({
      contact: {
        id:             contact.id,
        whatsappJid:    contact.whatsapp_jid,
        name:           contact.name,
        displayName:    contact.display_name,
        customName:     contact.custom_name,
        avatarUrl:      contact.avatar_url,
        phoneNumber:    contact.phone_number,
        email:          contact.email,
        company:        contact.company,
        jobTitle:       contact.job_title,
        industry:       contact.industry,
        website:        contact.website,
        notes:          contact.notes,
        customerStatus: contact.customer_status,
        pipelineStage:  contact.pipeline_stage,
        leadScore:      contact.lead_score,
        source:         contact.source,
        sourceProductId:        contact.source_product_id,
        sourceProductName:      contact.source_product_name,
        sourceSocialPostId:     contact.source_social_post_id,
        sourceSocialPostCaption: contact.source_social_post_caption,
        lastMessageAt:  contact.last_message_at,
        createdAt:      contact.created_at,
        tags:           tagsResult.rows.map((t: any) => t.tag),
        relationship: {
          type:              contact.relationship_type,
          importanceTier:    contact.importance_tier,
          healthScore:       contact.health_score,
          healthTrend:       contact.health_trend,
          lastInteractionAt: contact.last_interaction_at,
          notes:             contact.relationship_notes,
          networkValue:      contact.network_value,
        },
        profile: (contact.personality_summary || contact.preferences || contact.goals || contact.relationship_stage) ? {
          personalitySummary: contact.personality_summary,
          communicationStyle: contact.communication_style,
          emotionalPatterns:  contact.emotional_patterns,
          knownTriggers:      contact.known_triggers,
          currentLifeContext: contact.current_life_context,
          moodBaseline:       contact.mood_baseline,
          preferences:        contact.preferences,
          goals:              contact.goals,
          painPoints:         contact.pain_points,
          buyingBehaviour:    contact.buying_behaviour,
          relationshipStage:  contact.relationship_stage,
          lockedFields:       contact.locked_fields ?? [],
          userEditedFields:   contact.user_edited_fields ?? [],
          updatedAt:          contact.profile_updated_at,
        } : {
          personalitySummary: null,
          communicationStyle: null,
          emotionalPatterns:  null,
          knownTriggers:      null,
          currentLifeContext: null,
          moodBaseline:       null,
          preferences:        null,
          goals:              null,
          painPoints:         null,
          buyingBehaviour:    null,
          relationshipStage:  null,
          lockedFields:       contact.locked_fields ?? [],
          userEditedFields:   contact.user_edited_fields ?? [],
          updatedAt:          null,
        },
        insights: insights.rows.map((i: any) => ({
          id:            i.id,
          key:           i.insight_key,
          value:         i.insight_value,
          confidence:    parseFloat(i.confidence ?? '0'),
          supportingText: i.supporting_text,
          createdAt:     i.created_at,
        })),
        healthHistory: healthLogs.rows.map((h: any) => ({
          score:         h.health_score,
          previousScore: h.previous_score,
          changeReason:  h.change_reason,
          factors:       h.contributing_factors,
          recordedAt:    h.logged_at,
        })),
        stats: {
          totalMessages: parseInt(msgStats.rows[0]?.total_messages || '0'),
          sent:          parseInt(msgStats.rows[0]?.sent || '0'),
          received:      parseInt(msgStats.rows[0]?.received || '0'),
        },
        proactiveSuggestions: proactiveResult.rows.map((p: any) => ({
          id:             p.id,
          suggestionType: p.suggestion_type,
          title:          p.title,
          body:           p.body,
          draftMessage:   p.draft_message,
          priority:       p.priority,
        })),
        upcomingEvents: eventsResult.rows.map((e: any) => ({
          id:         e.id,
          eventType:  e.event_type,
          title:      e.title,
          eventDate:  e.event_date,
          isRecurring:e.is_recurring,
          confidence: parseFloat(e.confidence_score ?? '0'),
        })),
        opportunities: opportunitiesResult.rows.map((o: any) => ({
          id:                  o.id,
          opportunityType:     o.opportunity_type,
          title:               o.title,
          description:         o.description,
          estimatedValueCents: o.estimated_value_cents !== null ? parseInt(o.estimated_value_cents, 10) : null,
          confidence:          parseFloat(o.confidence ?? '0'),
          detectedAt:          o.detected_at,
        })),
        connections: connectionsResult.rows.map((c: any) => ({
          id:               c.id,
          connectionType:   c.connection_type,
          confidence:       parseFloat(c.confidence ?? '0'),
          source:           c.source,
          otherContactId:   c.other_contact_id,
          otherContactName: c.other_contact_name,
        })),
        products: productsResult.rows.map((p: any) => ({
          id:                     p.id,
          productId:              p.product_id,
          productName:            p.product_name,
          relationType:           p.relation_type,
          quantity:               p.quantity,
          price:                  p.price !== null ? parseInt(p.price, 10) : null,
          currency:               p.currency,
          warrantyExpiresAt:      p.warranty_expires_at,
          replacementPredictedAt: p.replacement_predicted_at,
        })),
        lifeEvents: lifeEventsResult.rows.map((e: any) => ({
          id:        e.id,
          eventType: e.event_type,
          title:     e.title,
          eventDate: e.event_date,
          createdAt: e.created_at,
        })),
        documentSuggestion: buildDocumentSuggestion(productsResult.rows, openQuotationResult.rows[0]),
      },
    });
  });

  // ── Create contact manually ────────────────────────────────────────────────
  fastify.post('/api/contacts', { preHandler: authenticate }, async (request, reply) => {
    const { userId } = request.user as { userId: string };
    const body = request.body as {
      phoneNumber?: string
      name?: string
      email?: string
      company?: string
      jobTitle?: string
      industry?: string
      website?: string
      notes?: string
      customerStatus?: string
      pipelineStage?: string
    };

    if (!body.phoneNumber && !body.name) {
      return reply.code(400).send({ error: 'phoneNumber or name is required' });
    }

    // A typed number joins the real WhatsApp contact when there is one.
    const resolved = body.phoneNumber ? await jidForPhone(userId, body.phoneNumber) : null;
    const phone = resolved?.digits ?? '';
    const jid   = resolved?.jid ?? `manual_${Date.now()}_${Math.random().toString(36).slice(2, 7)}@c.us`;

    const { rows: [created] } = await db.query(
      `INSERT INTO contacts (
        user_id, whatsapp_jid, phone_number, display_name, custom_name,
        email, company, job_title, industry, website, notes,
        customer_status, pipeline_stage, source
      ) VALUES ($1,$2,$3,$4,$4,$5,$6,$7,$8,$9,$10,$11,$12,'manual')
      ON CONFLICT (user_id, whatsapp_jid) DO UPDATE SET
        custom_name     = COALESCE(EXCLUDED.custom_name,     contacts.custom_name),
        email           = COALESCE(EXCLUDED.email,           contacts.email),
        company         = COALESCE(EXCLUDED.company,         contacts.company),
        customer_status = COALESCE(EXCLUDED.customer_status, contacts.customer_status),
        updated_at      = NOW()
      RETURNING id`,
      [
        userId, jid, phone || null, body.name ?? null,
        body.email ?? null, body.company ?? null, body.jobTitle ?? null,
        body.industry ?? null, body.website ?? null, body.notes ?? null,
        body.customerStatus ?? 'contact', body.pipelineStage ?? null,
      ],
    );

    return reply.code(201).send({ contact: { id: created.id } });
  });

  // ── Update contact ─────────────────────────────────────────────────────────
  fastify.patch('/api/contacts/:id', { preHandler: authenticate }, async (request, reply) => {
    const { userId } = request.user as { userId: string };
    const { id } = request.params as { id: string };
    const body = request.body as Record<string, unknown>;

    const fieldMap: Record<string, string> = {
      name:           'custom_name',
      customName:     'custom_name',
      phoneNumber:    'phone_number',
      email:          'email',
      company:        'company',
      jobTitle:       'job_title',
      industry:       'industry',
      website:        'website',
      notes:          'notes',
      customerStatus: 'customer_status',
      pipelineStage:  'pipeline_stage',
      leadScore:      'lead_score',
      sourceProductId:    'source_product_id',
      sourceSocialPostId: 'source_social_post_id',
      isPartner:      'is_partner',
    };

    const sets: string[]    = [];
    const values: unknown[] = [id, userId];
    let idx = 3;

    let newJid: string | null = null;
    if ('phoneNumber' in body) {
      const { rows } = await db.query(
        `SELECT is_group, whatsapp_jid FROM contacts WHERE id = $1 AND user_id = $2`,
        [id, userId]
      );
      if (rows[0] && !rows[0].is_group && body.phoneNumber) {
        const cleanPhone = String(body.phoneNumber).replace(/\D/g, '');
        if (cleanPhone) {
          newJid = `${cleanPhone}@c.us`;
          if (newJid !== rows[0].whatsapp_jid) {
            const { rows: conflicts } = await db.query(
              `SELECT id FROM contacts WHERE user_id = $1 AND whatsapp_jid = $2 AND id != $3`,
              [userId, newJid, id]
            );
            if (conflicts.length > 0) {
              return reply.code(400).send({ error: 'A contact with this phone number already exists' });
            }
          }
        }
      }
    }

    for (const [jsKey, sqlCol] of Object.entries(fieldMap)) {
      if (jsKey in body) {
        sets.push(`${sqlCol} = $${idx++}`);
        // Handle customName fallback to name
        if (jsKey === 'customName' || jsKey === 'name') {
          values.push(body.customName ?? body.name ?? null);
        } else if (jsKey === 'isPartner') {
          values.push(body.isPartner === true);
        } else if (jsKey === 'phoneNumber' && body.phoneNumber) {
          // Store clean digit string
          values.push(String(body.phoneNumber).replace(/\D/g, ''));
        } else {
          values.push(body[jsKey] ?? null);
        }
      }
    }

    if (newJid) {
      sets.push(`whatsapp_jid = $${idx++}`);
      values.push(newJid);
    }

    if (sets.length === 0) {
      return reply.code(400).send({ error: 'No updatable fields provided' });
    }
    sets.push('updated_at = NOW()');

    const { rowCount } = await db.query(
      `UPDATE contacts SET ${sets.join(', ')} WHERE id = $1 AND user_id = $2`,
      values,
    );

    if (!rowCount) return reply.code(404).send({ error: 'Contact not found' });
    return reply.send({ ok: true });
  });

  // ── Archive contact ────────────────────────────────────────────────────────
  fastify.delete('/api/contacts/:id', { preHandler: authenticate }, async (request, reply) => {
    const { userId } = request.user as { userId: string };
    const { id } = request.params as { id: string };

    const { rowCount } = await db.query(
      `UPDATE contacts SET archived_at = NOW(), updated_at = NOW()
       WHERE id = $1 AND user_id = $2 AND archived_at IS NULL`,
      [id, userId],
    );

    if (!rowCount) return reply.code(404).send({ error: 'Contact not found' });
    return reply.send({ ok: true });
  });

  // ── Bulk update contacts ───────────────────────────────────────────────────
  fastify.patch('/api/contacts/bulk', { preHandler: authenticate }, async (request, reply) => {
    const { userId } = request.user as { userId: string };
    const { ids, updates } = request.body as {
      ids: string[];
      updates: {
        pipelineStage?: string;
        customerStatus?: string;
        importanceTier?: number;
      };
    };

    if (!ids || !Array.isArray(ids) || ids.length === 0) {
      return reply.code(400).send({ error: 'ids array required' });
    }

    if (updates.pipelineStage || updates.customerStatus) {
      const sets: string[] = [];
      const values: unknown[] = [userId, ids];
      let idx = 3;

      if (updates.pipelineStage !== undefined) {
        sets.push(`pipeline_stage = $${idx++}`);
        values.push(updates.pipelineStage);
      }
      if (updates.customerStatus !== undefined) {
        sets.push(`customer_status = $${idx++}`);
        values.push(updates.customerStatus);
      }
      sets.push('updated_at = NOW()');

      await db.query(
        `UPDATE contacts SET ${sets.join(', ')} WHERE user_id = $1 AND id = ANY($2::uuid[])`,
        values,
      );
    }

    if (updates.importanceTier !== undefined) {
      await db.query(
        `UPDATE relationships SET importance_tier = $1, updated_at = NOW()
         WHERE user_id = $2 AND contact_id = ANY($3::uuid[])`,
        [updates.importanceTier, userId, ids],
      );
    }

    return reply.send({ ok: true, updatedCount: ids.length });
  });

  // ── Bulk import contacts ───────────────────────────────────────────────────
  fastify.post('/api/contacts/bulk-import', { preHandler: authenticate }, async (request, reply) => {
    const { userId } = request.user as { userId: string };
    const { contacts } = request.body as {
      contacts: Array<{
        name: string;
        phoneNumber?: string;
        email?: string;
        company?: string;
        jobTitle?: string;
        industry?: string;
        notes?: string;
        customerStatus?: string;
        pipelineStage?: string;
        tags?: string[];
      }>;
    };

    if (!contacts || !Array.isArray(contacts) || contacts.length === 0) {
      return reply.code(400).send({ error: 'contacts array required' });
    }

    let createdCount = 0;
    for (const item of contacts) {
      if (!item.name && !item.phoneNumber && !item.email) continue;

      const resolved = item.phoneNumber ? await jidForPhone(userId, item.phoneNumber) : null;
      const cleanPhone = resolved?.digits ?? null;
      const jid = resolved?.jid ?? `import_${Date.now()}_${Math.random().toString(36).substring(2, 7)}@c.us`;

      const { rows: [contact] } = await db.query(
        `INSERT INTO contacts (
           user_id, whatsapp_jid, display_name, phone_number, email, company,
           job_title, industry, notes, customer_status, pipeline_stage
         )
         VALUES ($1, $2, $3, $4, $5, $6, $7, $8, $9, $10, $11)
         ON CONFLICT (user_id, whatsapp_jid) DO UPDATE SET
           display_name = COALESCE(EXCLUDED.display_name, contacts.display_name),
           email = COALESCE(EXCLUDED.email, contacts.email),
           company = COALESCE(EXCLUDED.company, contacts.company),
           job_title = COALESCE(EXCLUDED.job_title, contacts.job_title),
           customer_status = COALESCE(EXCLUDED.customer_status, contacts.customer_status),
           pipeline_stage = COALESCE(EXCLUDED.pipeline_stage, contacts.pipeline_stage),
           updated_at = NOW()
         RETURNING id`,
        [
          userId,
          jid,
          item.name || cleanPhone || 'Imported Contact',
          cleanPhone ? `+${cleanPhone}` : null,
          item.email || null,
          item.company || null,
          item.jobTitle || null,
          item.industry || null,
          item.notes || null,
          item.customerStatus || 'contact',
          item.pipelineStage || 'lead',
        ],
      );

      if (contact?.id) {
        createdCount++;
        await db.query(
          `INSERT INTO relationships (user_id, contact_id, health_score, health_trend, importance_tier)
           VALUES ($1, $2, 75, 'stable', 3)
           ON CONFLICT (user_id, contact_id) DO NOTHING`,
          [userId, contact.id],
        );

        if (item.tags && Array.isArray(item.tags)) {
          for (const tag of item.tags) {
            const cleanTag = tag.trim().toLowerCase();
            if (cleanTag) {
              await db.query(
                `INSERT INTO contact_tags (user_id, contact_id, tag)
                 VALUES ($1, $2, $3)
                 ON CONFLICT DO NOTHING`,
                [userId, contact.id, cleanTag],
              );
            }
          }
        }
      }
    }

    return reply.status(201).send({ ok: true, importedCount: createdCount });
  });

  // ── CRM Activity Logging ───────────────────────────────────────────────────
  fastify.get('/api/contacts/:id/activities', { preHandler: authenticate }, async (request, reply) => {
    const { userId } = request.user as { userId: string };
    const { id } = request.params as { id: string };

    const { rows } = await db.query(
      `SELECT id, key as title, value as description, confidence, supporting_text as metadata, created_at
       FROM contact_insights
       WHERE contact_id = $1 AND user_id = $2 AND insight_category = 'crm_activity'
       ORDER BY created_at DESC LIMIT 50`,
      [id, userId],
    );

    return reply.send({
      activities: rows.map(r => ({
        id: r.id,
        title: r.title,
        description: r.description,
        metadata: r.metadata,
        createdAt: r.created_at,
      })),
    });
  });

  fastify.post('/api/contacts/:id/activities', { preHandler: authenticate }, async (request, reply) => {
    const { userId } = request.user as { userId: string };
    const { id } = request.params as { id: string };
    const { activityType, title, description } = request.body as {
      activityType?: 'call' | 'meeting' | 'email' | 'note' | 'deal_stage';
      title: string;
      description?: string;
    };

    if (!title) {
      return reply.code(400).send({ error: 'title is required' });
    }

    const { rows: [activity] } = await db.query(
      `INSERT INTO contact_insights (user_id, contact_id, insight_category, key, value, confidence, supporting_text)
       VALUES ($1, $2, 'crm_activity', $3, $4, 1.0, $5)
       RETURNING id, created_at`,
      [userId, id, title, description || '', activityType || 'note'],
    );

    return reply.status(201).send({ activity });
  });

  // ── Get promises detected in messages with this contact ───────────────────
  fastify.get('/api/contacts/:id/promises', { preHandler: authenticate }, async (request, reply) => {
    const { userId } = request.user as { userId: string };
    const { id } = request.params as { id: string };

    const { rows: [contact] } = await db.query(
      'SELECT id FROM contacts WHERE id = $1 AND user_id = $2',
      [id, userId],
    );
    if (!contact) return reply.code(404).send({ error: 'Contact not found' });

    const { rows } = await db.query(
      `SELECT
        ma.promises_detected,
        ma.analyzed_at,
        m.whatsapp_timestamp AS message_at
       FROM message_analyses ma
       JOIN messages m ON m.id = ma.message_id
       JOIN conversations c ON c.id = m.conversation_id
       WHERE c.contact_id = $1 AND c.user_id = $2
         AND ma.promises_detected IS NOT NULL
         AND jsonb_array_length(ma.promises_detected) > 0
       ORDER BY m.whatsapp_timestamp DESC
       LIMIT 20`,
      [id, userId],
    );

    const promises: Array<{ text: string; detectedAt: string; messageAt: string }> = [];
    for (const row of rows) {
      const detected = row.promises_detected as Array<{ text?: string; promise?: string; content?: string }>;
      if (Array.isArray(detected)) {
        for (const p of detected) {
          const text = p.text ?? p.promise ?? p.content ?? null;
          if (text) {
            promises.push({ text, detectedAt: row.analyzed_at, messageAt: row.message_at });
          }
        }
      }
    }

    return reply.send({ promises });
  });

  // ── Relationship clock — get ───────────────────────────────────────────────
  fastify.get('/api/contacts/:id/clock', { preHandler: authenticate }, async (request, reply) => {
    const { userId } = request.user as { userId: string };
    const { id } = request.params as { id: string };

    const { rows } = await db.query(
      `SELECT rc.id, rc.clock_type, rc.avg_days_between_messages,
              rc.std_dev_days, rc.peak_hours, rc.typical_day_of_week,
              rc.is_active, rc.is_manually_configured, rc.check_interval_days,
              rc.last_checked_at, rc.last_nudge_at, rc.next_check_at, rc.nudge_count,
              rc.created_at, rc.updated_at
       FROM relationship_clocks rc
       JOIN contacts co ON co.id = rc.contact_id
       WHERE rc.contact_id = $1 AND rc.user_id = $2 AND co.user_id = $2
       ORDER BY rc.clock_type ASC`,
      [id, userId],
    );

    return reply.send({
      clocks: rows.map((r: any) => ({
        id:                     r.id,
        clockType:              r.clock_type,
        avgDaysBetweenMessages: r.avg_days_between_messages ? parseFloat(r.avg_days_between_messages) : null,
        stdDevDays:             r.std_dev_days ? parseFloat(r.std_dev_days) : null,
        peakHours:              r.peak_hours,
        isActive:               r.is_active,
        isManuallyConfigured:   r.is_manually_configured,
        checkIntervalDays:      r.check_interval_days,
        lastCheckedAt:          r.last_checked_at,
        lastNudgeAt:            r.last_nudge_at,
        nextCheckAt:            r.next_check_at,
        nudgeCount:             r.nudge_count,
      })),
    });
  });

  // ── Run health recalculation on demand (Cmd+K palette, §11) ──────────────
  fastify.post('/api/contacts/:id/recalculate-health', { preHandler: authenticate }, async (request, reply) => {
    const { userId } = request.user as { userId: string };
    const { id } = request.params as { id: string };

    const { rows: [contact] } = await db.query(
      'SELECT id FROM contacts WHERE id = $1 AND user_id = $2',
      [id, userId],
    );
    if (!contact) return reply.code(404).send({ error: 'Contact not found' });

    const intelligenceUrl = process.env.INTELLIGENCE_SERVICE_URL ?? 'http://localhost:8000';
    try {
      const res = await fetch(`${intelligenceUrl}/internal/relationship-health/recalculate`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ contactId: id, userId }),
      });
      if (!res.ok) return reply.code(502).send({ error: 'Intelligence service error' });
      return reply.send(await res.json());
    } catch {
      return reply.code(502).send({ error: 'Intelligence service unavailable' });
    }
  });

  // ── Add tag ────────────────────────────────────────────────────────────────
  fastify.post('/api/contacts/:id/tags', { preHandler: authenticate }, async (request, reply) => {
    const { userId } = request.user as { userId: string };
    const { id } = request.params as { id: string };
    const { tag } = (request.body ?? {}) as { tag?: string };

    if (!tag?.trim()) return reply.code(400).send({ error: 'tag is required' });

    await db.query(
      `INSERT INTO contact_tags (user_id, contact_id, tag)
       VALUES ($1, $2, $3)
       ON CONFLICT (user_id, contact_id, tag) DO NOTHING`,
      [userId, id, tag.trim().toLowerCase()],
    );

    return reply.send({ ok: true });
  });

  // ── Remove tag ─────────────────────────────────────────────────────────────
  fastify.delete('/api/contacts/:id/tags/:tag', { preHandler: authenticate }, async (request, reply) => {
    const { userId } = request.user as { userId: string };
    const { id, tag } = request.params as { id: string; tag: string };

    await db.query(
      'DELETE FROM contact_tags WHERE user_id = $1 AND contact_id = $2 AND tag = $3',
      [userId, id, tag],
    );

    return reply.send({ ok: true });
  });

  // ── Relationship clock — update ────────────────────────────────────────────
  fastify.put('/api/contacts/:id/clock/:clockType', { preHandler: authenticate }, async (request, reply) => {
    const { userId } = request.user as { userId: string };
    const { id, clockType } = request.params as { id: string; clockType: string };
    const body = request.body as { isActive?: boolean; checkIntervalDays?: number };

    const validClockTypes = ['dormancy_watch', 'weekly_touchpoint', 'daily_checkin', 'post_event_followup'];
    if (!validClockTypes.includes(clockType)) {
      return reply.code(400).send({ error: 'Invalid clock type' });
    }

    const { rowCount } = await db.query(
      `UPDATE relationship_clocks
       SET is_active              = COALESCE($3, is_active),
           check_interval_days   = COALESCE($4, check_interval_days),
           is_manually_configured = TRUE,
           updated_at             = NOW()
       WHERE contact_id = $1 AND user_id = $2 AND clock_type = $5`,
      [id, userId, body.isActive ?? null, body.checkIntervalDays ?? null, clockType],
    );

    if (!rowCount) return reply.code(404).send({ error: 'Clock not found' });
    return reply.send({ ok: true });
  });

  // ── Tasks — list ──────────────────────────────────────────────────────────
  fastify.get('/api/contacts/:id/tasks', { preHandler: authenticate }, async (request, reply) => {
    const { userId } = request.user as { userId: string };
    const { id } = request.params as { id: string };

    const { rows } = await db.query(
      `SELECT id, title, description, due_date, completed_at, created_by, sort_order, created_at
       FROM contact_tasks
       WHERE contact_id = $1 AND user_id = $2
       ORDER BY completed_at IS NOT NULL ASC, due_date ASC NULLS LAST, sort_order ASC, created_at ASC`,
      [id, userId],
    );

    return reply.send({ tasks: rows.map((r: any) => ({
      id: r.id,
      title: r.title,
      description: r.description,
      dueDate: r.due_date,
      completedAt: r.completed_at,
      createdBy: r.created_by,
      sortOrder: r.sort_order,
      createdAt: r.created_at,
    })) });
  });

  // ── Tasks — create ────────────────────────────────────────────────────────
  fastify.post('/api/contacts/:id/tasks', { preHandler: authenticate }, async (request, reply) => {
    const { userId } = request.user as { userId: string };
    const { id } = request.params as { id: string };
    const body = request.body as { title?: string; description?: string; dueDate?: string };

    if (!body.title?.trim()) return reply.code(400).send({ error: 'title is required' });

    const { rows: [task] } = await db.query(
      `INSERT INTO contact_tasks (user_id, contact_id, title, description, due_date)
       VALUES ($1, $2, $3, $4, $5)
       RETURNING id, title, description, due_date, completed_at, created_by, created_at`,
      [userId, id, body.title.trim(), body.description ?? null, body.dueDate ?? null],
    );

    return reply.code(201).send({ task: {
      id: task.id,
      title: task.title,
      description: task.description,
      dueDate: task.due_date,
      completedAt: task.completed_at,
      createdBy: task.created_by,
      createdAt: task.created_at,
    } });
  });

  // ── Tasks — update ────────────────────────────────────────────────────────
  fastify.patch('/api/contacts/:id/tasks/:taskId', { preHandler: authenticate }, async (request, reply) => {
    const { userId } = request.user as { userId: string };
    const { id, taskId } = request.params as { id: string; taskId: string };
    const body = request.body as { title?: string; description?: string; dueDate?: string; completed?: boolean };

    const sets: string[] = [];
    const values: unknown[] = [taskId, userId, id];
    let idx = 4;

    if (body.title !== undefined)       { sets.push(`title = $${idx++}`);       values.push(body.title.trim()); }
    if (body.description !== undefined) { sets.push(`description = $${idx++}`); values.push(body.description || null); }
    if (body.dueDate !== undefined)     { sets.push(`due_date = $${idx++}`);    values.push(body.dueDate || null); }
    if (body.completed !== undefined)   {
      sets.push(`completed_at = $${idx++}`);
      values.push(body.completed ? new Date().toISOString() : null);
    }

    if (sets.length === 0) return reply.code(400).send({ error: 'Nothing to update' });
    sets.push('updated_at = NOW()');

    const { rowCount } = await db.query(
      `UPDATE contact_tasks SET ${sets.join(', ')} WHERE id = $1 AND user_id = $2 AND contact_id = $3`,
      values,
    );

    if (!rowCount) return reply.code(404).send({ error: 'Task not found' });
    return reply.send({ ok: true });
  });

  // ── Tasks — delete ────────────────────────────────────────────────────────
  fastify.delete('/api/contacts/:id/tasks/:taskId', { preHandler: authenticate }, async (request, reply) => {
    const { userId } = request.user as { userId: string };
    const { id, taskId } = request.params as { id: string; taskId: string };

    await db.query(
      'DELETE FROM contact_tasks WHERE id = $1 AND user_id = $2 AND contact_id = $3',
      [taskId, userId, id],
    );

    return reply.send({ ok: true });
  });

  // ── Context pins — list ───────────────────────────────────────────────────
  fastify.get('/api/contacts/:id/context', { preHandler: authenticate }, async (request, reply) => {
    const { userId } = request.user as { userId: string };
    const { id } = request.params as { id: string };

    const { rows } = await db.query(
      `SELECT id, content, sort_order, created_at
       FROM contact_context_pins
       WHERE contact_id = $1 AND user_id = $2
       ORDER BY sort_order ASC, created_at ASC`,
      [id, userId],
    );

    return reply.send({ pins: rows.map((r: any) => ({ id: r.id, content: r.content, createdAt: r.created_at })) });
  });

  // ── Context pins — create ─────────────────────────────────────────────────
  fastify.post('/api/contacts/:id/context', { preHandler: authenticate }, async (request, reply) => {
    const { userId } = request.user as { userId: string };
    const { id } = request.params as { id: string };
    const body = request.body as { content?: string };

    if (!body.content?.trim()) return reply.code(400).send({ error: 'content is required' });

    const { rows: [pin] } = await db.query(
      `INSERT INTO contact_context_pins (user_id, contact_id, content)
       VALUES ($1, $2, $3)
       ON CONFLICT (contact_id, user_id, content) DO UPDATE SET updated_at = NOW()
       RETURNING id, content, created_at`,
      [userId, id, body.content.trim()],
    );

    return reply.code(201).send({ pin: { id: pin.id, content: pin.content, createdAt: pin.created_at } });
  });

  // ── Context pins — delete ─────────────────────────────────────────────────
  fastify.delete('/api/contacts/:id/context/:pinId', { preHandler: authenticate }, async (request, reply) => {
    const { userId } = request.user as { userId: string };
    const { id, pinId } = request.params as { id: string; pinId: string };

    await db.query(
      'DELETE FROM contact_context_pins WHERE id = $1 AND user_id = $2 AND contact_id = $3',
      [pinId, userId, id],
    );

    return reply.send({ ok: true });
  });

  // ── DELETE /api/contacts/:id/insights/:insightId — soft-delete, matches
  //     the contact_insights is_active convention used everywhere else ────
  fastify.delete('/api/contacts/:id/insights/:insightId', { preHandler: authenticate }, async (request, reply) => {
    const { userId } = request.user as { userId: string };
    const { id, insightId } = request.params as { id: string; insightId: string };

    const { rowCount } = await db.query(
      `UPDATE contact_insights SET is_active = FALSE
       WHERE id = $1 AND user_id = $2 AND contact_id = $3`,
      [insightId, userId, id],
    );
    if (!rowCount) return reply.code(404).send({ error: 'Insight not found' });

    return reply.send({ ok: true });
  });

  // ── Profile field update (AI-generated with lock tracking) ──────────────
  fastify.patch('/api/contacts/:id/profile', { preHandler: authenticate }, async (request, reply) => {
    const { userId } = request.user as { userId: string };
    const { id } = request.params as { id: string };
    const body = request.body as {
      field: string;
      value: string | null;
      lockAction?: 'lock' | 'unlock' | 'none';
    };

    const fieldMap: Record<string, string> = {
      personalitySummary: 'personality_summary',
      communicationStyle: 'communication_style',
      currentLifeContext: 'current_life_context',
      moodBaseline:       'mood_baseline',
      preferences:        'preferences',
      goals:              'goals',
      painPoints:         'pain_points',
      buyingBehaviour:    'buying_behaviour',
      relationshipStage:  'relationship_stage',
    };

    const sqlField = fieldMap[body.field];
    if (!sqlField) return reply.code(400).send({ error: 'Invalid field' });

    // Ensure a profile row exists for this contact
    await db.query(
      `INSERT INTO contact_profiles (user_id, contact_id) VALUES ($1, $2) ON CONFLICT (contact_id) DO NOTHING`,
      [userId, id],
    );

    const fieldKey = `$4::text`;
    const sets: string[] = [`${sqlField} = $3`, 'updated_at = NOW()'];
    const values: unknown[] = [id, userId, body.value, body.field];

    const action = body.lockAction ?? 'none';
    if (action === 'lock') {
      sets.push(`locked_fields      = array_append(array_remove(locked_fields, ${fieldKey}), ${fieldKey})`);
      sets.push(`user_edited_fields = array_append(array_remove(user_edited_fields, ${fieldKey}), ${fieldKey})`);
    } else if (action === 'unlock') {
      sets.push(`locked_fields      = array_remove(locked_fields, ${fieldKey})`);
      sets.push(`user_edited_fields = array_append(array_remove(user_edited_fields, ${fieldKey}), ${fieldKey})`);
    } else {
      // no lock change — just mark as user-edited
      sets.push(`user_edited_fields = array_append(array_remove(user_edited_fields, ${fieldKey}), ${fieldKey})`);
    }

    const { rowCount } = await db.query(
      `UPDATE contact_profiles SET ${sets.join(', ')} WHERE contact_id = $1 AND user_id = $2`,
      values,
    );

    if (!rowCount) return reply.code(404).send({ error: 'Profile not found' });
    return reply.send({ ok: true });
  });

  // ── Documents — list ─────────────────────────────────────────────────────
  fastify.get('/api/contacts/:id/documents', { preHandler: authenticate }, async (request, reply) => {
    const { userId } = request.user as { userId: string };
    const { id } = request.params as { id: string };

    const { rows } = await db.query(
      `SELECT id, file_name, file_type, file_size, storage_url, doc_category, notes, uploaded_at
       FROM contact_documents
       WHERE contact_id = $1 AND user_id = $2
       ORDER BY uploaded_at DESC`,
      [id, userId],
    );

    return reply.send({ documents: rows.map((r: any) => ({
      id:          r.id,
      fileName:    r.file_name,
      fileType:    r.file_type,
      fileSize:    r.file_size,
      storageUrl:  r.storage_url,
      docCategory: r.doc_category,
      notes:       r.notes,
      uploadedAt:  r.uploaded_at,
    })) });
  });

  // ── Documents — create ───────────────────────────────────────────────────
  fastify.post('/api/contacts/:id/documents', { preHandler: authenticate }, async (request, reply) => {
    const { userId } = request.user as { userId: string };
    const { id } = request.params as { id: string };
    const body = request.body as {
      fileName?: string;
      storageUrl?: string;
      docCategory?: string;
      notes?: string;
      fileType?: string;
    };

    if (!body.fileName?.trim()) return reply.code(400).send({ error: 'fileName is required' });
    if (!body.storageUrl?.trim()) return reply.code(400).send({ error: 'storageUrl is required' });

    const validCategories = ['invoice','contract','receipt','image','pdf','vehicle_photo','other'];
    const category = validCategories.includes(body.docCategory ?? '') ? body.docCategory : 'other';

    const { rows: [doc] } = await db.query(
      `INSERT INTO contact_documents (user_id, contact_id, file_name, storage_url, doc_category, notes, file_type)
       VALUES ($1, $2, $3, $4, $5, $6, $7)
       RETURNING id, file_name, file_type, storage_url, doc_category, notes, uploaded_at`,
      [userId, id, body.fileName.trim(), body.storageUrl.trim(), category, body.notes ?? null, body.fileType ?? null],
    );

    return reply.code(201).send({ document: {
      id: doc.id, fileName: doc.file_name, fileType: doc.file_type,
      storageUrl: doc.storage_url, docCategory: doc.doc_category,
      notes: doc.notes, uploadedAt: doc.uploaded_at,
    } });
  });

  // ── Documents — delete ───────────────────────────────────────────────────
  fastify.delete('/api/contacts/:id/documents/:docId', { preHandler: authenticate }, async (request, reply) => {
    const { userId } = request.user as { userId: string };
    const { id, docId } = request.params as { id: string; docId: string };

    await db.query(
      'DELETE FROM contact_documents WHERE id = $1 AND user_id = $2 AND contact_id = $3',
      [docId, userId, id],
    );

    return reply.send({ ok: true });
  });

  // ── Events — create manual event ─────────────────────────────────────────
  fastify.post('/api/contacts/:id/events', { preHandler: authenticate }, async (request, reply) => {
    const { userId } = request.user as { userId: string };
    const { id } = request.params as { id: string };
    const body = request.body as {
      eventType?: string;
      title?: string;
      description?: string;
      eventDate?: string;
      isRecurring?: boolean;
    };

    if (!body.title?.trim()) return reply.code(400).send({ error: 'title is required' });
    if (!body.eventDate) return reply.code(400).send({ error: 'eventDate is required' });

    const validTypes = ['birthday','anniversary','job_change','life_event','travel','appointment','deadline','celebration','loss','other','meeting','payment','delivery','service_reminder'];
    const eventType = validTypes.includes(body.eventType ?? '') ? body.eventType : 'other';

    const { rows: [event] } = await db.query(
      `INSERT INTO events (user_id, contact_id, event_type, title, description, event_date, is_recurring, source, is_confirmed)
       VALUES ($1, $2, $3::event_type, $4, $5, $6, $7, 'user_input', true)
       RETURNING id, event_type, title, event_date::text AS event_date, is_recurring`,
      [userId, id, eventType, body.title.trim(), body.description ?? null, body.eventDate, body.isRecurring ?? false],
    );

    return reply.code(201).send({ event: {
      id: event.id, eventType: event.event_type, title: event.title,
      eventDate: event.event_date, isRecurring: event.is_recurring,
    } });
  });

  // ── Events — delete ──────────────────────────────────────────────────────
  fastify.delete('/api/contacts/:id/events/:eventId', { preHandler: authenticate }, async (request, reply) => {
    const { userId } = request.user as { userId: string };
    const { id, eventId } = request.params as { id: string; eventId: string };

    await db.query(
      'DELETE FROM events WHERE id = $1 AND user_id = $2 AND contact_id = $3',
      [eventId, userId, id],
    );

    return reply.send({ ok: true });
  });

  // ── Contact messages ──────────────────────────────────────────────────────
  fastify.get('/api/contacts/:id/messages', { preHandler: authenticate }, async (request, reply) => {
    const { userId } = request.user as { userId: string };
    const { id } = request.params as { id: string };

    const { rows: [conv] } = await db.query(
      'SELECT id FROM conversations WHERE contact_id = $1 AND user_id = $2 LIMIT 1',
      [id, userId],
    );

    if (!conv) return reply.send({ messages: [], conversationId: null });

    const { rows } = await db.query(
      `SELECT * FROM (
        SELECT
          m.id,
          m.sender_type,
          m.message_type,
          m.body,
          m.whatsapp_timestamp,
          m.media_url,
          m.media_mime_type,
          m.transcription,
          m.quoted_message_id,
          m.is_ai_generated,
          (SELECT COUNT(*) FROM suggested_replies sr WHERE sr.message_id = m.id AND sr.status = 'pending') AS pending_suggestions
        FROM messages m
        WHERE m.conversation_id = $1 AND m.is_deleted = false
        ORDER BY m.whatsapp_timestamp DESC
        LIMIT 100
      ) sub
      ORDER BY whatsapp_timestamp ASC`,
      [conv.id],
    );

    return reply.send({
      conversationId: conv.id,
      messages: rows.map((m: any) => ({
        id: m.id,
        senderType: m.sender_type,
        messageType: m.message_type,
        body: m.body,
        timestamp: m.whatsapp_timestamp,
        mediaUrl: m.media_url,
        mediaMimeType: m.media_mime_type,
        transcription: m.transcription,
        quotedMessageId: m.quoted_message_id,
        isAiGenerated: m.is_ai_generated,
        pendingSuggestions: parseInt(m.pending_suggestions, 10),
      })),
    });
  });

  // ── GET /api/contacts/:id/business-timeline — Business Workspace Phase 1.
  // A read-time composition across sources that already exist, exactly the
  // pattern /api/proactive/brief already established (UNION ALL, not a new
  // write-time log table). See docs/BUSINESS_WORKSPACE_PLAN.md §4.
  fastify.get('/api/contacts/:id/business-timeline', { preHandler: authenticate }, async (request, reply) => {
    const { userId } = request.user as { userId: string };
    const { id } = request.params as { id: string };

    const { rows: [contact] } = await db.query('SELECT id FROM contacts WHERE id = $1 AND user_id = $2', [id, userId]);
    if (!contact) return reply.code(404).send({ error: 'Contact not found' });

    const [{ rows: [latestDeal] }, { rows: [latestInvoice] }] = await Promise.all([
      db.query(
        `SELECT stage FROM deals WHERE contact_id = $1 AND user_id = $2 ORDER BY updated_at DESC LIMIT 1`,
        [id, userId],
      ),
      db.query(
        `SELECT status, paid_at FROM documents
         WHERE contact_id = $1 AND user_id = $2 AND document_type = 'invoice'
         ORDER BY created_at DESC LIMIT 1`,
        [id, userId],
      ),
    ]);
    const businessStage = deriveBusinessStage(latestDeal, latestInvoice);

    const { rows } = await db.query(
      `WITH timeline AS (
         SELECT 'document'::text AS source_type, de.event_type,
                (INITCAP(d.document_type) || ' ' || d.document_number) AS headline,
                d.title AS detail, de.occurred_at
         FROM document_events de JOIN documents d ON d.id = de.document_id
         WHERE d.contact_id = $1 AND d.user_id = $2

         UNION ALL

         SELECT 'opportunity', 'detected', o.title, o.description, o.detected_at
         FROM opportunities o WHERE o.contact_id = $1 AND o.user_id = $2

         UNION ALL

         SELECT 'opportunity', o.status, o.title, o.description, o.resolved_at
         FROM opportunities o WHERE o.contact_id = $1 AND o.user_id = $2 AND o.resolved_at IS NOT NULL

         UNION ALL

         SELECT 'deal_stage', dsh.to_stage, ('Deal moved to ' || INITCAP(dsh.to_stage)), d2.title, dsh.changed_at
         FROM deal_stage_history dsh JOIN deals d2 ON d2.id = dsh.deal_id
         WHERE d2.contact_id = $1 AND d2.user_id = $2

         UNION ALL

         SELECT 'calendar', 'scheduled', ce.title, ce.description, ce.start_at
         FROM calendar_events ce WHERE ce.contact_id = $1 AND ce.user_id = $2
       )
       SELECT * FROM timeline ORDER BY occurred_at DESC LIMIT 100`,
      [id, userId],
    );

    return reply.send({
      businessStage,
      timeline: rows.map((r: any) => ({
        sourceType: r.source_type,
        eventType: r.event_type,
        headline: r.headline,
        detail: r.detail,
        occurredAt: r.occurred_at,
      })),
    });
  });

  // ── Duplicate detection + merge (docs/PLATFORM_POLISH_PLAN.md §5.3) ─────────
  // Plain SQL, no fuzzy-string library — a normalized-phone match (last 9
  // digits, tolerant of country-code prefix variants) or an exact
  // case-insensitive name match between two distinct, not-yet-merged
  // contacts for the same user. An honest simplification of true fuzzy
  // matching, not Levenshtein distance — same "ship a real slice" discipline
  // as every other deterministic detector in this codebase.
  fastify.get('/api/contacts/duplicates', { preHandler: authenticate }, async (request, reply) => {
    const { userId } = request.user as { userId: string };

    const { rows } = await db.query(
      `SELECT
         a.id AS contact_a_id, COALESCE(a.custom_name, a.display_name, a.phone_number) AS contact_a_name,
         b.id AS contact_b_id, COALESCE(b.custom_name, b.display_name, b.phone_number) AS contact_b_name,
         CASE WHEN RIGHT(REGEXP_REPLACE(a.phone_number, '\\D', '', 'g'), 9) =
                   RIGHT(REGEXP_REPLACE(b.phone_number, '\\D', '', 'g'), 9)
              THEN 'phone' ELSE 'name' END AS match_reason
       FROM contacts a
       JOIN contacts b ON b.user_id = a.user_id AND b.id > a.id
       WHERE a.user_id = $1 AND a.is_group = false AND b.is_group = false
         AND a.merged_into_id IS NULL AND b.merged_into_id IS NULL
         AND (
           (a.phone_number IS NOT NULL AND b.phone_number IS NOT NULL
            AND LENGTH(REGEXP_REPLACE(a.phone_number, '\\D', '', 'g')) >= 9
            AND RIGHT(REGEXP_REPLACE(a.phone_number, '\\D', '', 'g'), 9) =
                RIGHT(REGEXP_REPLACE(b.phone_number, '\\D', '', 'g'), 9))
           OR
           (COALESCE(a.custom_name, a.display_name) IS NOT NULL
            AND LOWER(TRIM(COALESCE(a.custom_name, a.display_name))) = LOWER(TRIM(COALESCE(b.custom_name, b.display_name))))
         )
       ORDER BY match_reason, contact_a_name
       LIMIT 50`,
      [userId],
    );

    return reply.send({
      duplicates: rows.map((r: any) => ({
        contactA: { id: r.contact_a_id, name: r.contact_a_name },
        contactB: { id: r.contact_b_id, name: r.contact_b_name },
        matchReason: r.match_reason,
      })),
    });
  });

  fastify.post('/api/contacts/:id/merge', { preHandler: authenticate }, async (request, reply) => {
    const { userId } = request.user as { userId: string };
    const { id } = request.params as { id: string };
    const { duplicateContactId } = request.body as { duplicateContactId?: string };

    if (!duplicateContactId) {
      return reply.code(400).send({ error: 'duplicateContactId is required' });
    }

    try {
      await mergeContacts(userId, id, duplicateContactId);
    } catch (err: any) {
      return reply.code(400).send({ error: err.message ?? 'Merge failed' });
    }

    return reply.send({ ok: true, primaryContactId: id, mergedContactId: duplicateContactId });
  });

  // ── POST /api/contacts/:id/refresh-avatar ──────────────────────────────────
  fastify.post('/api/contacts/:id/refresh-avatar', { preHandler: authenticate }, async (request, reply) => {
    const { userId } = request.user as { userId: string };
    const { id } = request.params as { id: string };

    const { rows: [contact] } = await db.query(
      `SELECT c.id, c.whatsapp_jid, c.avatar_url FROM contacts c WHERE c.id = $1 AND c.user_id = $2`,
      [id, userId]
    );

    if (!contact) return reply.code(404).send({ error: 'Contact not found' });

    // Call WhatsApp service to fetch profile picture
    try {
      const waRes = await fetch(`${process.env.WHATSAPP_SERVICE_URL || 'http://localhost:3001'}/session/${userId}/profile-picture/${encodeURIComponent(contact.whatsapp_jid)}`, {
        headers: { 'X-Internal-Secret': process.env.INTERNAL_API_SECRET || '' }
      });

      if (waRes.ok) {
        const data = await waRes.json() as { avatarUrl?: string | null };
        if (data.avatarUrl) {
          await db.query(
            `UPDATE contacts SET avatar_url = $1, avatar_last_fetched_at = NOW() WHERE id = $2`,
            [data.avatarUrl, id]
          );
          return reply.send({ ok: true, avatarUrl: data.avatarUrl });
        }
      }
    } catch (err: any) {
      request.log.error(err, 'Failed to fetch profile picture from WhatsApp service');
    }

    return reply.send({ ok: true, avatarUrl: contact.avatar_url ?? null });
  });
}
