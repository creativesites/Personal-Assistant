/**
 * Memory hub — see docs/MEMORY_API.md.
 *
 * One place to see, correct and act on everything Zuri remembers:
 *   - memory_items: the phone's extracted items (uploaded only while the
 *     owner's cloud-sync toggle is on), plus tasks/notes/facts added here;
 *   - contact_insights, contact_life_events, business_facts, advisor_memories
 *     (server-side knowledge), shown through one feed.
 * Corrections land in memory_feedback and become lessons for the extractors;
 * actions turn a memory into a task, a calendar event or a follow-up draft.
 */
import type { FastifyInstance, FastifyReply } from 'fastify'
import { z } from 'zod'
import { db } from '../lib/db'
import { redis } from '../lib/redis'
import { authenticate } from '../plugins/authenticate'
import { getEffectiveScope } from '../lib/org-scope'

const INTELLIGENCE = () => process.env.INTELLIGENCE_SERVICE_URL ?? 'http://localhost:8000'
const NAME = `COALESCE(NULLIF(co.custom_name, ''), NULLIF(co.display_name, ''), '+' || co.phone_number)`

const KINDS = ['my_promise', 'their_promise', 'request_to_me', 'event', 'fact', 'task', 'note'] as const
const SOURCES = ['item', 'insight', 'life_event', 'business_fact', 'advisor_memory'] as const
type Source = (typeof SOURCES)[number]
const REASONS = ['wrong_person', 'not_a_promise', 'joke', 'already_done', 'wrong_date', 'wrong_kind', 'other'] as const

async function owner(request: { user: unknown }): Promise<string> {
  const { userId } = request.user as { userId: string }
  return (await getEffectiveScope(userId)).ownerUserId
}

async function cloudSyncOn(ownerId: string): Promise<boolean> {
  const { rows } = await db.query<{ cloud_sync: boolean }>(`SELECT cloud_sync FROM memory_settings WHERE user_id = $1`, [ownerId])
  return rows[0]?.cloud_sync ?? false
}

function changed(ownerId: string): void {
  redis.publish(`memory:changed:${ownerId}`, JSON.stringify({ at: new Date().toISOString() })).catch(() => {})
}

const ITEM_SELECT = `
  SELECT mi.*, ${NAME} AS contact_name, ev.event_datetime AS event_start, sm.id AS source_message_id
  FROM memory_items mi
  LEFT JOIN contacts co ON co.id = mi.contact_id
  LEFT JOIN events ev ON ev.id = mi.event_id
  LEFT JOIN LATERAL (SELECT m.id FROM messages m WHERE mi.source_wa_message_id IS NOT NULL
    AND m.whatsapp_message_id = mi.source_wa_message_id AND m.conversation_id = mi.conversation_id LIMIT 1) sm ON true`

// First source message of a JSONB id array → its conversation and WhatsApp id.
const SRC_MSG = (col: string) => `LEFT JOIN LATERAL (
    SELECT m.id, m.whatsapp_message_id, m.conversation_id FROM messages m
    WHERE m.id = CASE WHEN (${col}->>0) ~ '^[0-9a-fA-F-]{36}$' THEN (${col}->>0)::uuid END) sm ON true`

function itemShape(r: any) {
  return {
    id: r.id, origin: r.origin, deviceId: r.device_id, kind: r.kind, text: r.text,
    contactId: r.contact_id, contactName: r.contact_name ?? null, conversationId: r.conversation_id,
    sourceWaMessageId: r.source_wa_message_id, sourceMessageId: r.source_message_id ?? null, sourceQuote: r.source_quote, sourceSentAt: r.source_sent_at,
    dueAt: r.due_at, dueText: r.due_text, dueHasTime: r.due_has_time, remindAt: r.remind_at,
    confidence: r.confidence, status: r.status, review: r.review, pinned: r.pinned,
    eventId: r.event_id, eventStart: r.event_start ?? null, deviceCalendarRef: r.device_calendar_ref,
    followupDraft: typeof r.followup_draft === 'string' ? JSON.parse(r.followup_draft) : r.followup_draft,
    derivedFrom: r.derived_from_source ? { source: r.derived_from_source, id: r.derived_from_id } : null,
    createdAt: r.created_at, updatedAt: r.updated_at, deletedAt: r.deleted_at,
  }
}

async function loadItem(ownerId: string, id: string) {
  const { rows } = await db.query(`${ITEM_SELECT} WHERE mi.user_id = $1 AND mi.id = $2`, [ownerId, id])
  return rows[0] ?? null
}

function humanKey(k: string): string {
  return k.replace(/_/g, ' ').replace(/^\w/, (c) => c.toUpperCase())
}

/** A server-side memory, normalised for the feed. */
async function loadSource(ownerId: string, source: Source, id: string) {
  switch (source) {
    case 'insight': {
      const { rows } = await db.query(
        `SELECT ci.id, ci.contact_id, ${NAME} AS contact_name, ci.insight_key, ci.insight_value, ci.confidence, ci.created_at
         FROM contact_insights ci LEFT JOIN contacts co ON co.id = ci.contact_id
         WHERE ci.user_id = $1 AND ci.id = $2 AND ci.is_active AND ci.rejected_at IS NULL`, [ownerId, id])
      const r = rows[0]
      return r && { text: `${humanKey(r.insight_key)}: ${r.insight_value}`, contactId: r.contact_id, kind: r.insight_key }
    }
    case 'life_event': {
      const { rows } = await db.query(
        `SELECT id, contact_id, title, event_date, event_type FROM contact_life_events WHERE user_id = $1 AND id = $2`, [ownerId, id])
      const r = rows[0]
      return r && { text: r.title, contactId: r.contact_id, kind: r.event_type, date: r.event_date }
    }
    case 'business_fact': {
      const { rows } = await db.query(
        `SELECT id, category, fact_key, fact_value FROM business_facts WHERE user_id = $1 AND id = $2 AND is_active`, [ownerId, id])
      const r = rows[0]
      return r && { text: `${humanKey(r.fact_key)}: ${r.fact_value}`, contactId: null, kind: r.category }
    }
    case 'advisor_memory': {
      const { rows } = await db.query(
        `SELECT id, memory_type, memory_key, memory_value FROM advisor_memories WHERE user_id = $1 AND id = $2 AND is_active`, [ownerId, id])
      const r = rows[0]
      return r && { text: `${humanKey(r.memory_key)}: ${r.memory_value}`, contactId: null, kind: r.memory_type }
    }
    default:
      return null
  }
}

async function logFeedback(ownerId: string, f: {
  source: Source; itemId: string; kind?: string | null; action: string; reason?: string | null
  originalText?: string | null; correctedText?: string | null; sourceQuote?: string | null
}) {
  await db.query(
    `INSERT INTO memory_feedback (user_id, source, item_id, kind, action, reason, original_text, corrected_text, source_quote)
     VALUES ($1, $2, $3, $4, $5, $6, $7, $8, $9)`,
    [ownerId, f.source, f.itemId, f.kind ?? null, f.action, f.reason ?? null, f.originalText ?? null,
     f.correctedText ?? null, f.sourceQuote ?? null],
  )
}

const iso = z.string().datetime({ offset: true })
const uploadItem = z.object({
  id: z.string().uuid(),
  origin: z.enum(['device_model', 'device_rules']).default('device_model'),
  kind: z.enum(KINDS),
  text: z.string().min(1).max(2000),
  conversationId: z.string().uuid().nullish(),
  sourceWaMessageId: z.string().max(255).nullish(),
  sourceQuote: z.string().max(4000).nullish(),
  sourceSentAt: iso.nullish(),
  dueAt: iso.nullish(),
  dueText: z.string().max(200).nullish(),
  dueHasTime: z.boolean().default(false),
  remindAt: iso.nullish(),
  confidence: z.number().min(0).max(1).nullish(),
  status: z.enum(['open', 'done', 'dismissed']).default('open'),
  review: z.enum(['suggested', 'confirmed']).default('suggested'),
  pinned: z.boolean().default(false),
  deviceCalendarRef: z.string().max(255).nullish(),
  updatedAt: iso,
})

const patchItem = z.object({
  text: z.string().min(1).max(2000).optional(),
  kind: z.enum(KINDS).optional(),
  status: z.enum(['open', 'done', 'dismissed']).optional(),
  review: z.enum(['suggested', 'confirmed']).optional(),
  pinned: z.boolean().optional(),
  contactId: z.string().uuid().nullable().optional(),
  dueAt: iso.nullable().optional(),
  dueHasTime: z.boolean().optional(),
  remindAt: iso.nullable().optional(),
  deviceCalendarRef: z.string().max(255).nullable().optional(),
})

const feedbackBody = z.object({
  source: z.enum(SOURCES),
  itemId: z.string().uuid(),
  action: z.enum(['confirm', 'reject', 'edit', 'done']),
  reason: z.enum(REASONS).optional(),
  kind: z.string().max(40).optional(),
  originalText: z.string().max(2000).optional(),
  correctedText: z.string().max(2000).optional(),
  sourceQuote: z.string().max(4000).optional(),
})

const actionBody = z.object({
  type: z.enum(['task', 'calendar', 'followup', 'pin']),
  dueAt: iso.optional(),
  dueHasTime: z.boolean().optional(),
  remindAt: iso.optional(),
  title: z.string().min(1).max(300).optional(),
  durationMinutes: z.number().int().min(5).max(24 * 60).optional(),
})

function bad(reply: FastifyReply, error: string, extra: Record<string, unknown> = {}) {
  return reply.code(400).send({ error, ...extra })
}

export async function memoryHubRoutes(fastify: FastifyInstance) {
  // ── Settings ──────────────────────────────────────────────────────────────
  fastify.get('/api/memory/settings', { preHandler: authenticate }, async (request) => {
    return { cloudSync: await cloudSyncOn(await owner(request)) }
  })

  fastify.put('/api/memory/settings', { preHandler: authenticate }, async (request, reply) => {
    const p = z.object({ cloudSync: z.boolean(), purge: z.boolean().default(false) }).safeParse(request.body)
    if (!p.success) return bad(reply, 'invalid_body')
    const ownerId = await owner(request)
    await db.query(
      `INSERT INTO memory_settings (user_id, cloud_sync) VALUES ($1, $2)
       ON CONFLICT (user_id) DO UPDATE SET cloud_sync = EXCLUDED.cloud_sync, updated_at = NOW()`,
      [ownerId, p.data.cloudSync],
    )
    let purged = 0
    if (!p.data.cloudSync && p.data.purge) {
      // Everything that came from the phone leaves the server, lessons included.
      await db.query(
        `DELETE FROM memory_feedback f USING memory_items mi
         WHERE f.user_id = $1 AND f.source = 'item' AND f.item_id = mi.id AND mi.origin LIKE 'device%'`, [ownerId])
      const r = await db.query(`DELETE FROM memory_items WHERE user_id = $1 AND origin LIKE 'device%'`, [ownerId])
      purged = r.rowCount ?? 0
    }
    return reply.send({ cloudSync: p.data.cloudSync, purged })
  })

  // ── Device upload (only while cloud sync is on) ──────────────────────────
  fastify.post('/api/memory/items::batch', { preHandler: authenticate }, async (request, reply) => {
    const p = z.object({
      deviceId: z.string().min(1).max(128),
      items: z.array(uploadItem).max(500).default([]),
      deleted: z.array(z.string().uuid()).max(500).default([]),
    }).safeParse(request.body)
    if (!p.success) return bad(reply, 'invalid_body', { details: p.error.flatten() })
    const ownerId = await owner(request)
    if (!(await cloudSyncOn(ownerId))) return reply.code(403).send({ error: 'cloud_sync_off' })

    let upserted = 0
    for (const it of p.data.items) {
      const r = await db.query(
        `INSERT INTO memory_items (id, user_id, origin, device_id, kind, text, contact_id, conversation_id,
           source_wa_message_id, source_quote, source_sent_at, due_at, due_text, due_has_time, remind_at,
           confidence, status, review, pinned, device_calendar_ref, updated_at)
         SELECT $1, $2, $3, $4, $5, $6, cv.contact_id, cv.id, $8, $9, $10, $11, $12, $13, $14, $15, $16, $17, $18, $19, $20
         FROM (SELECT 1) one LEFT JOIN conversations cv ON cv.id = $7 AND cv.user_id = $2
         ON CONFLICT (id) DO UPDATE SET
           kind = EXCLUDED.kind, text = EXCLUDED.text, due_at = EXCLUDED.due_at, due_text = EXCLUDED.due_text,
           due_has_time = EXCLUDED.due_has_time, remind_at = EXCLUDED.remind_at, confidence = EXCLUDED.confidence,
           status = EXCLUDED.status, review = EXCLUDED.review, pinned = EXCLUDED.pinned,
           device_calendar_ref = COALESCE(EXCLUDED.device_calendar_ref, memory_items.device_calendar_ref),
           updated_at = EXCLUDED.updated_at, deleted_at = NULL
         WHERE memory_items.user_id = EXCLUDED.user_id AND memory_items.updated_at <= EXCLUDED.updated_at`,
        [it.id, ownerId, it.origin, p.data.deviceId, it.kind, it.text, it.conversationId ?? null,
         it.sourceWaMessageId ?? null, it.sourceQuote ?? null, it.sourceSentAt ?? null, it.dueAt ?? null,
         it.dueText ?? null, it.dueHasTime, it.remindAt ?? null, it.confidence ?? null, it.status, it.review,
         it.pinned, it.deviceCalendarRef ?? null, it.updatedAt],
      )
      upserted += r.rowCount ?? 0
    }
    let deleted = 0
    if (p.data.deleted.length) {
      const r = await db.query(
        `UPDATE memory_items SET deleted_at = NOW(), updated_at = NOW()
         WHERE user_id = $1 AND id = ANY($2::uuid[]) AND deleted_at IS NULL`, [ownerId, p.data.deleted])
      deleted = r.rowCount ?? 0
    }
    return { upserted, deleted }
  })

  // ── Change feed for the phone (cursor = updatedAt|id) ────────────────────
  fastify.get('/api/memory/items', { preHandler: authenticate }, async (request) => {
    const q = request.query as { cursor?: string; limit?: string }
    const ownerId = await owner(request)
    const limit = Math.min(Math.max(parseInt(q.limit ?? '200', 10) || 200, 1), 500)
    let afterTs = '1970-01-01T00:00:00Z'
    let afterId = '00000000-0000-0000-0000-000000000000'
    if (q.cursor) {
      const [ts, id] = Buffer.from(q.cursor, 'base64url').toString().split('|')
      if (ts && id) { afterTs = ts; afterId = id }
    }
    const sync = await cloudSyncOn(ownerId)
    const { rows } = await db.query(
      `${ITEM_SELECT}
       WHERE mi.user_id = $1 AND (mi.updated_at, mi.id) > ($2::timestamptz, $3::uuid)
         AND ($4 OR mi.origin NOT LIKE 'device%')
       ORDER BY mi.updated_at, mi.id LIMIT $5`,
      [ownerId, afterTs, afterId, sync, limit + 1],
    )
    const hasMore = rows.length > limit
    const page = rows.slice(0, limit)
    const last = page[page.length - 1]
    const nextCursor = last
      ? Buffer.from(`${new Date(last.updated_at).toISOString()}|${last.id}`).toString('base64url')
      : q.cursor ?? null
    return { items: page.map(itemShape), nextCursor, hasMore }
  })

  // ── Create a task / note / fact by hand ──────────────────────────────────
  fastify.post('/api/memory/items', { preHandler: authenticate }, async (request, reply) => {
    const p = z.object({
      kind: z.enum(KINDS), text: z.string().min(1).max(2000),
      contactId: z.string().uuid().nullish(), dueAt: iso.nullish(), dueHasTime: z.boolean().default(false),
      remindAt: iso.nullish(), pinned: z.boolean().default(false),
    }).safeParse(request.body)
    if (!p.success) return bad(reply, 'invalid_body', { details: p.error.flatten() })
    const ownerId = await owner(request)
    const b = p.data
    const { rows: [row] } = await db.query(
      `INSERT INTO memory_items (user_id, origin, kind, text, contact_id, due_at, due_has_time, remind_at, pinned, review)
       SELECT $1, 'user', $2, $3, co.id, $5, $6, $7, $8, 'confirmed'
       FROM (SELECT 1) one LEFT JOIN contacts co ON co.id = $4 AND co.user_id = $1
       RETURNING id`,
      [ownerId, b.kind, b.text, b.contactId ?? null, b.dueAt ?? null, b.dueHasTime, b.remindAt ?? null, b.pinned || b.kind === 'fact'],
    )
    changed(ownerId)
    return reply.code(201).send({ item: itemShape(await loadItem(ownerId, row.id)) })
  })

  // ── Unified feed across every memory source ──────────────────────────────
  fastify.get('/api/memory/feed', { preHandler: authenticate }, async (request) => {
    const q = request.query as { contactId?: string; source?: string; before?: string; limit?: string }
    const ownerId = await owner(request)
    const limit = Math.min(Math.max(parseInt(q.limit ?? '50', 10) || 50, 1), 200)
    const before = q.before && !Number.isNaN(Date.parse(q.before)) ? q.before : new Date(Date.now() + 86_400_000).toISOString()
    const contact = q.contactId ?? null
    const want = (s: Source) => !q.source || q.source === s
    const sync = await cloudSyncOn(ownerId)
    type Row = { source: Source; id: string; kind: string; text: string; contactId: string | null; contactName: string | null
      confidence: number | null; createdAt: Date; status: string; pinned: boolean; dueAt: Date | null; review?: string
      conversationId: string | null; messageId: string | null; waMessageId: string | null }
    const out: Row[] = []

    if (want('item')) {
      const { rows } = await db.query(
        `${ITEM_SELECT} WHERE mi.user_id = $1 AND mi.deleted_at IS NULL AND mi.status <> 'dismissed'
           AND ($2::uuid IS NULL OR mi.contact_id = $2) AND mi.created_at < $3 AND ($5 OR mi.origin NOT LIKE 'device%')
         ORDER BY mi.created_at DESC LIMIT $4`, [ownerId, contact, before, limit, sync])
      out.push(...rows.map((r) => ({ source: 'item' as const, id: r.id, kind: r.kind, text: r.text, contactId: r.contact_id,
        contactName: r.contact_name, confidence: r.confidence, createdAt: r.created_at, status: r.status, pinned: r.pinned,
        dueAt: r.due_at, review: r.review, conversationId: r.conversation_id, messageId: r.source_message_id ?? null,
        waMessageId: r.source_wa_message_id })))
    }
    if (want('insight')) {
      const { rows } = await db.query(
        `SELECT ci.id, ci.insight_key, ci.insight_value, ci.contact_id, ${NAME} AS contact_name, ci.confidence, ci.created_at,
                sm.id AS message_id, sm.whatsapp_message_id, sm.conversation_id
         FROM contact_insights ci JOIN contacts co ON co.id = ci.contact_id ${SRC_MSG('ci.source_message_ids')}
         WHERE ci.user_id = $1 AND ci.is_active AND ci.rejected_at IS NULL AND NOT co.is_group
           AND ($2::uuid IS NULL OR ci.contact_id = $2) AND ci.created_at < $3
         ORDER BY ci.created_at DESC LIMIT $4`, [ownerId, contact, before, limit])
      out.push(...rows.map((r) => ({ source: 'insight' as const, id: r.id, kind: r.insight_key,
        text: `${humanKey(r.insight_key)}: ${r.insight_value}`, contactId: r.contact_id, contactName: r.contact_name,
        confidence: r.confidence === null ? null : Number(r.confidence), createdAt: r.created_at, status: 'open', pinned: false, dueAt: null,
        conversationId: r.conversation_id, messageId: r.message_id, waMessageId: r.whatsapp_message_id })))
    }
    if (want('life_event')) {
      const { rows } = await db.query(
        `SELECT le.id, le.event_type, le.title, le.event_date, le.contact_id, ${NAME} AS contact_name, le.created_at,
                sm.id AS message_id, sm.whatsapp_message_id, sm.conversation_id
         FROM contact_life_events le LEFT JOIN contacts co ON co.id = le.contact_id ${SRC_MSG('le.source_message_ids')}
         WHERE le.user_id = $1 AND ($2::uuid IS NULL OR le.contact_id = $2) AND le.created_at < $3
         ORDER BY le.created_at DESC LIMIT $4`, [ownerId, contact, before, limit])
      out.push(...rows.map((r) => ({ source: 'life_event' as const, id: r.id, kind: r.event_type, text: r.title,
        contactId: r.contact_id, contactName: r.contact_name, confidence: null, createdAt: r.created_at, status: 'open',
        pinned: false, dueAt: r.event_date, conversationId: r.conversation_id, messageId: r.message_id,
        waMessageId: r.whatsapp_message_id })))
    }
    if (!contact && want('business_fact')) {
      const { rows } = await db.query(
        `SELECT id, category, fact_key, fact_value, confidence, created_at FROM business_facts
         WHERE user_id = $1 AND is_active AND created_at < $2 ORDER BY created_at DESC LIMIT $3`, [ownerId, before, limit])
      out.push(...rows.map((r) => ({ source: 'business_fact' as const, id: r.id, kind: r.category,
        text: `${humanKey(r.fact_key)}: ${r.fact_value}`, contactId: null, contactName: null,
        confidence: r.confidence === null ? null : Number(r.confidence), createdAt: r.created_at, status: 'open', pinned: false, dueAt: null,
        conversationId: null, messageId: null, waMessageId: null })))
    }
    if (!contact && want('advisor_memory')) {
      const { rows } = await db.query(
        `SELECT id, memory_type, memory_key, memory_value, confidence, created_at FROM advisor_memories
         WHERE user_id = $1 AND is_active AND created_at < $2 ORDER BY created_at DESC LIMIT $3`, [ownerId, before, limit])
      out.push(...rows.map((r) => ({ source: 'advisor_memory' as const, id: r.id, kind: r.memory_type,
        text: `${humanKey(r.memory_key)}: ${r.memory_value}`, contactId: null, contactName: null,
        confidence: r.confidence === null ? null : Number(r.confidence), createdAt: r.created_at, status: 'open', pinned: false, dueAt: null,
        conversationId: null, messageId: null, waMessageId: null })))
    }

    out.sort((a, b) => new Date(b.createdAt).getTime() - new Date(a.createdAt).getTime())
    const page = out.slice(0, limit)
    let upcoming: unknown[] | undefined
    if (contact) {
      const { rows } = await db.query(
        `SELECT id, title, event_type, COALESCE(event_datetime, event_date::timestamptz) AS starts_at
         FROM events WHERE user_id = $1 AND contact_id = $2 AND COALESCE(event_datetime, event_date::timestamptz) >= NOW() - INTERVAL '1 day'
         ORDER BY 4 LIMIT 10`, [ownerId, contact])
      upcoming = rows.map((r) => ({ id: r.id, title: r.title, type: r.event_type, startsAt: r.starts_at }))
    }
    return {
      memories: page,
      nextBefore: page.length === limit ? new Date(page[page.length - 1].createdAt).toISOString() : null,
      ...(upcoming ? { upcoming } : {}),
    }
  })

  // ── Edit any memory ──────────────────────────────────────────────────────
  fastify.patch('/api/memory/:source/:id', { preHandler: authenticate }, async (request, reply) => {
    const { source, id } = request.params as { source: Source; id: string }
    if (!SOURCES.includes(source) || !z.string().uuid().safeParse(id).success) return reply.code(404).send({ error: 'not_found' })
    const ownerId = await owner(request)

    if (source === 'item') {
      const p = patchItem.safeParse(request.body)
      if (!p.success) return bad(reply, 'invalid_body', { details: p.error.flatten() })
      const cur = await loadItem(ownerId, id)
      if (!cur || cur.deleted_at) return reply.code(404).send({ error: 'not_found' })
      const b = p.data
      const sets: string[] = []
      const vals: unknown[] = []
      const set = (col: string, v: unknown) => { vals.push(v); sets.push(`${col} = $${vals.length + 2}`) }
      if (b.text !== undefined) set('text', b.text)
      if (b.kind !== undefined) set('kind', b.kind)
      if (b.status !== undefined) set('status', b.status)
      if (b.review !== undefined) set('review', b.review)
      if (b.pinned !== undefined) set('pinned', b.pinned)
      if (b.contactId !== undefined) set('contact_id', b.contactId)
      if (b.dueAt !== undefined) set('due_at', b.dueAt)
      if (b.dueHasTime !== undefined) set('due_has_time', b.dueHasTime)
      if (b.remindAt !== undefined) set('remind_at', b.remindAt)
      if (b.deviceCalendarRef !== undefined) set('device_calendar_ref', b.deviceCalendarRef)
      if (!sets.length) return bad(reply, 'nothing_to_change')
      await db.query(`UPDATE memory_items SET ${sets.join(', ')}, updated_at = NOW() WHERE user_id = $1 AND id = $2`, [ownerId, id, ...vals])
      // Keep the Zuri calendar event on the same time.
      if (b.dueAt && cur.event_id) {
        await db.query(`UPDATE events SET event_datetime = $3, event_date = ($3::timestamptz)::date, updated_at = NOW()
                        WHERE user_id = $1 AND id = $2`, [ownerId, cur.event_id, b.dueAt])
      }
      if (b.text !== undefined && b.text !== cur.text) {
        await logFeedback(ownerId, { source, itemId: id, kind: b.kind ?? cur.kind, action: 'edit',
          originalText: cur.text, correctedText: b.text, sourceQuote: cur.source_quote })
      }
      if (b.kind !== undefined && b.kind !== cur.kind) {
        await logFeedback(ownerId, { source, itemId: id, kind: cur.kind, action: 'edit', reason: 'wrong_kind',
          originalText: `${cur.kind}: ${cur.text}`, correctedText: `${b.kind}: ${b.text ?? cur.text}`, sourceQuote: cur.source_quote })
      }
      changed(ownerId)
      return { item: itemShape(await loadItem(ownerId, id)) }
    }

    const p = z.object({ text: z.string().min(1).max(2000), date: z.string().date().optional() }).safeParse(request.body)
    if (!p.success) return bad(reply, 'invalid_body')
    const cur = await loadSource(ownerId, source, id)
    if (!cur) return reply.code(404).send({ error: 'not_found' })
    const value = p.data.text.replace(/^[^:]{1,60}:\s*/, (m) => (cur.text.startsWith(m) ? '' : m))
    if (source === 'insight') await db.query(`UPDATE contact_insights SET insight_value = $3, confidence = GREATEST(confidence, 0.95) WHERE user_id = $1 AND id = $2`, [ownerId, id, value])
    if (source === 'business_fact') await db.query(`UPDATE business_facts SET fact_value = $3, is_approved = true, approved_at = NOW(), updated_at = NOW() WHERE user_id = $1 AND id = $2`, [ownerId, id, value])
    if (source === 'advisor_memory') await db.query(`UPDATE advisor_memories SET memory_value = $3, confidence = GREATEST(confidence, 0.95), last_seen_at = NOW() WHERE user_id = $1 AND id = $2`, [ownerId, id, value])
    if (source === 'life_event') await db.query(`UPDATE contact_life_events SET title = $3, event_date = COALESCE($4::date, event_date) WHERE user_id = $1 AND id = $2`, [ownerId, id, p.data.text, p.data.date ?? null])
    await logFeedback(ownerId, { source, itemId: id, kind: cur.kind, action: 'edit', originalText: cur.text, correctedText: p.data.text })
    return reply.code(204).send()
  })

  // ── Forget ───────────────────────────────────────────────────────────────
  fastify.delete('/api/memory/:source/:id', { preHandler: authenticate }, async (request, reply) => {
    const { source, id } = request.params as { source: Source; id: string }
    if (!SOURCES.includes(source) || !z.string().uuid().safeParse(id).success) return reply.code(404).send({ error: 'not_found' })
    const ownerId = await owner(request)
    let n = 0
    if (source === 'item') n = (await db.query(`UPDATE memory_items SET deleted_at = NOW(), updated_at = NOW() WHERE user_id = $1 AND id = $2 AND deleted_at IS NULL`, [ownerId, id])).rowCount ?? 0
    if (source === 'insight') n = (await db.query(`UPDATE contact_insights SET is_active = false, rejected_at = NOW() WHERE user_id = $1 AND id = $2 AND is_active`, [ownerId, id])).rowCount ?? 0
    if (source === 'life_event') n = (await db.query(`DELETE FROM contact_life_events WHERE user_id = $1 AND id = $2`, [ownerId, id])).rowCount ?? 0
    if (source === 'business_fact') n = (await db.query(`UPDATE business_facts SET is_active = false, updated_at = NOW() WHERE user_id = $1 AND id = $2 AND is_active`, [ownerId, id])).rowCount ?? 0
    if (source === 'advisor_memory') n = (await db.query(`UPDATE advisor_memories SET is_active = false WHERE user_id = $1 AND id = $2 AND is_active`, [ownerId, id])).rowCount ?? 0
    if (!n) return reply.code(404).send({ error: 'not_found' })
    await logFeedback(ownerId, { source, itemId: id, action: 'forget' })
    if (source === 'item') changed(ownerId)
    return reply.code(204).send()
  })

  // ── Confirm / reject / done (swipe deck), with a reason ──────────────────
  fastify.post('/api/memory/feedback', { preHandler: authenticate }, async (request, reply) => {
    const p = feedbackBody.safeParse(request.body)
    if (!p.success) return bad(reply, 'invalid_body', { details: p.error.flatten() })
    const ownerId = await owner(request)
    const b = p.data
    if (b.source === 'item') {
      const cur = await loadItem(ownerId, b.itemId)
      if (!cur || cur.deleted_at) return reply.code(404).send({ error: 'not_found' })
      if (b.action === 'confirm') await db.query(`UPDATE memory_items SET review = 'confirmed', updated_at = NOW() WHERE id = $1`, [b.itemId])
      if (b.action === 'reject') await db.query(`UPDATE memory_items SET status = 'dismissed', updated_at = NOW() WHERE id = $1`, [b.itemId])
      if (b.action === 'done') await db.query(`UPDATE memory_items SET status = 'done', updated_at = NOW() WHERE id = $1`, [b.itemId])
      await logFeedback(ownerId, { source: 'item', itemId: b.itemId, kind: cur.kind, action: b.action, reason: b.reason,
        originalText: b.originalText ?? cur.text, correctedText: b.correctedText, sourceQuote: b.sourceQuote ?? cur.source_quote })
      changed(ownerId)
      return reply.code(204).send()
    }
    const cur = await loadSource(ownerId, b.source, b.itemId)
    if (!cur) return reply.code(404).send({ error: 'not_found' })
    if (b.source === 'insight') {
      if (b.action === 'confirm') await db.query(`UPDATE contact_insights SET confidence = GREATEST(confidence, 0.95), evidence_count = evidence_count + 1 WHERE id = $1`, [b.itemId])
      if (b.action === 'reject') await db.query(`UPDATE contact_insights SET is_active = false, rejected_at = NOW() WHERE id = $1`, [b.itemId])
    }
    if (b.source === 'business_fact') {
      if (b.action === 'confirm') await db.query(`UPDATE business_facts SET is_approved = true, approved_at = NOW() WHERE id = $1`, [b.itemId])
      if (b.action === 'reject') await db.query(`UPDATE business_facts SET is_active = false WHERE id = $1`, [b.itemId])
    }
    if (b.source === 'advisor_memory') {
      if (b.action === 'confirm') await db.query(`UPDATE advisor_memories SET confidence = GREATEST(confidence, 0.95), evidence_count = evidence_count + 1, last_seen_at = NOW() WHERE id = $1`, [b.itemId])
      if (b.action === 'reject') await db.query(`UPDATE advisor_memories SET is_active = false WHERE id = $1`, [b.itemId])
    }
    if (b.source === 'life_event' && b.action === 'reject') await db.query(`DELETE FROM contact_life_events WHERE id = $1`, [b.itemId])
    await logFeedback(ownerId, { source: b.source, itemId: b.itemId, kind: b.kind ?? cur.kind, action: b.action, reason: b.reason,
      originalText: cur.text, correctedText: b.correctedText })
    return reply.code(204).send()
  })

  // ── Lessons for the phone's extractor (few-shot corrections) ────────────
  fastify.get('/api/memory/lessons', { preHandler: authenticate }, async (request, reply) => {
    const q = request.query as { kind?: string; limit?: string }
    const ownerId = await owner(request)
    if (!(await cloudSyncOn(ownerId))) return reply.code(403).send({ error: 'cloud_sync_off' })
    const limit = Math.min(parseInt(q.limit ?? '40', 10) || 40, 100)
    const { rows } = await db.query(
      `SELECT kind, action, reason, original_text, corrected_text, source_quote, created_at FROM memory_feedback
       WHERE user_id = $1 AND source = 'item' AND action IN ('reject', 'edit', 'confirm')
         AND ($2::text IS NULL OR kind = $2) AND source_quote IS NOT NULL
       ORDER BY created_at DESC LIMIT $3`, [ownerId, q.kind ?? null, limit])
    const { rows: stats } = await db.query(
      `SELECT kind, COUNT(*) FILTER (WHERE action = 'confirm')::int AS confirmed,
              COUNT(*) FILTER (WHERE action = 'reject')::int AS rejected,
              COUNT(*) FILTER (WHERE action = 'edit')::int AS edited
       FROM memory_feedback WHERE user_id = $1 AND source = 'item' AND created_at > NOW() - INTERVAL '30 days' AND kind IS NOT NULL
       GROUP BY kind`, [ownerId])
    return {
      lessons: rows.map((r) => ({ kind: r.kind, action: r.action, reason: r.reason, originalText: r.original_text,
        correctedText: r.corrected_text, sourceQuote: r.source_quote, at: r.created_at })),
      // Accuracy per kind over 30 days: confirmed ÷ (confirmed + rejected + edited).
      accuracy: stats.map((s) => {
        const total = s.confirmed + s.rejected + s.edited
        return { kind: s.kind, confirmed: s.confirmed, rejected: s.rejected, edited: s.edited, rate: total ? s.confirmed / total : null }
      }),
    }
  })

  // ── Turn a memory into a task / calendar event / follow-up / pinned fact ─
  fastify.post('/api/memory/:source/:id/actions', { preHandler: authenticate }, async (request, reply) => {
    const { source, id } = request.params as { source: Source; id: string }
    if (!SOURCES.includes(source) || !z.string().uuid().safeParse(id).success) return reply.code(404).send({ error: 'not_found' })
    const p = actionBody.safeParse(request.body)
    if (!p.success) return bad(reply, 'invalid_body', { details: p.error.flatten() })
    const ownerId = await owner(request)
    const b = p.data

    // Server-side memories get a linked item to carry the action.
    let itemId = id
    if (source !== 'item') {
      const src = await loadSource(ownerId, source, id)
      if (!src) return reply.code(404).send({ error: 'not_found' })
      const kind = b.type === 'pin' ? 'fact' : b.type === 'calendar' ? 'event' : 'task'
      const { rows: [existing] } = await db.query(
        `SELECT id FROM memory_items WHERE user_id = $1 AND derived_from_source = $2 AND derived_from_id = $3 AND kind = $4 AND deleted_at IS NULL`,
        [ownerId, source, id, kind])
      if (existing) itemId = existing.id
      else {
        const due = (src as { date?: Date }).date ?? null
        const { rows: [row] } = await db.query(
          `INSERT INTO memory_items (user_id, origin, kind, text, contact_id, due_at, review, derived_from_source, derived_from_id)
           VALUES ($1, 'derived', $2, $3, $4, $5, 'confirmed', $6, $7) RETURNING id`,
          [ownerId, kind, b.title ?? src.text, src.contactId, due, source, id])
        itemId = row.id
      }
    }
    const item = await loadItem(ownerId, itemId)
    if (!item || item.deleted_at) return reply.code(404).send({ error: 'not_found' })
    const dueAt = b.dueAt ?? item.due_at
    const dueHasTime = b.dueHasTime ?? (b.dueAt ? true : item.due_has_time)

    if (b.type === 'task') {
      await db.query(
        `UPDATE memory_items SET review = 'confirmed', status = 'open', due_at = $2, due_has_time = $3,
           remind_at = COALESCE($4, remind_at), text = COALESCE($5, text), updated_at = NOW() WHERE id = $1`,
        [itemId, dueAt, dueHasTime, b.remindAt ?? null, b.title ?? null])
    }
    if (b.type === 'pin') {
      await db.query(`UPDATE memory_items SET pinned = true, review = 'confirmed', updated_at = NOW() WHERE id = $1`, [itemId])
    }
    if (b.type === 'calendar') {
      if (!dueAt) return bad(reply, 'due_required', { itemId })
      const type = item.kind === 'event' ? 'appointment' : item.kind === 'their_promise' ? 'follow_up'
        : item.kind === 'fact' ? 'other' : 'reminder'
      const title = b.title ?? item.text
      if (item.event_id) {
        await db.query(`UPDATE events SET title = $3, event_datetime = $4, event_date = ($4::timestamptz)::date, updated_at = NOW()
                        WHERE user_id = $1 AND id = $2`, [ownerId, item.event_id, title, dueHasTime ? dueAt : null])
      } else {
        const { rows: [ev] } = await db.query(
          `INSERT INTO events (user_id, contact_id, event_type, title, description, event_date, event_datetime,
             source, is_confirmed, confidence_score, metadata)
           VALUES ($1, $2, $3::event_type, $4, $5, ($6::timestamptz)::date, $7, 'user_input', true, 1.0, $8)
           RETURNING id`,
          [ownerId, item.contact_id, type, title, item.source_quote ? `From chat: "${String(item.source_quote).slice(0, 300)}"` : null,
           dueAt, dueHasTime ? dueAt : null, JSON.stringify({ memoryItemId: itemId, durationMinutes: b.durationMinutes ?? 60 })])
        await db.query(`UPDATE memory_items SET event_id = $2 WHERE id = $1`, [itemId, ev.id])
      }
      await db.query(
        `UPDATE memory_items SET review = 'confirmed', due_at = $2, due_has_time = $3, remind_at = COALESCE($4, remind_at), updated_at = NOW() WHERE id = $1`,
        [itemId, dueAt, dueHasTime, b.remindAt ?? null])
    }
    if (b.type === 'followup') {
      if (!item.contact_id) return bad(reply, 'contact_required', { itemId })
      const when = item.due_at ? ` (it was due ${new Date(item.due_at).toDateString()})` : ''
      const reason = item.kind === 'their_promise'
        ? `Gently follow up: ${item.contact_name} said they would ${item.text}${when}. Keep it light, no guilt.`
        : item.kind === 'request_to_me' || item.kind === 'my_promise'
          ? `Follow up on this: ${item.text}${when}. Update them or deliver; don't make excuses.`
          : `Check in about: ${item.text}${when}.`
      try {
        const res = await fetch(`${INTELLIGENCE()}/internal/ai/network/opener`, {
          method: 'POST', headers: { 'Content-Type': 'application/json' },
          body: JSON.stringify({ user_id: ownerId, contact_id: item.contact_id, reason }),
          signal: AbortSignal.timeout(180_000),
        })
        const j = (await res.json().catch(() => ({}))) as { messages?: string[]; model?: string }
        if (!res.ok || !j.messages?.length) return reply.code(502).send({ error: 'draft_failed', itemId })
        await db.query(`UPDATE memory_items SET followup_draft = $2, review = 'confirmed', updated_at = NOW() WHERE id = $1`,
          [itemId, JSON.stringify({ messages: j.messages, model: j.model ?? null, createdAt: new Date().toISOString() })])
      } catch {
        return reply.code(502).send({ error: 'engine_unavailable', itemId })
      }
    }
    changed(ownerId)
    return { item: itemShape(await loadItem(ownerId, itemId)) }
  })

  // ── Teach Zuri ("Mwila is allergic to peanuts", "remind me to call Dad Sunday") ─
  fastify.post('/api/memory/teach', { preHandler: authenticate }, async (request, reply) => {
    const p = z.object({ text: z.string().min(2).max(2000), tz: z.string().max(64).optional() }).safeParse(request.body)
    if (!p.success) return bad(reply, 'invalid_body')
    const ownerId = await owner(request)
    let parsed: { items?: Array<{ kind: string; text: string; personName: string | null; dueAt: string | null; dueHasTime: boolean; remindAt: string | null }>; model?: string }
    try {
      const res = await fetch(`${INTELLIGENCE()}/internal/ai/memory/teach`, {
        method: 'POST', headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ user_id: ownerId, text: p.data.text, tz: p.data.tz ?? 'Africa/Lusaka' }),
        signal: AbortSignal.timeout(90_000),
      })
      if (!res.ok) return reply.code(502).send({ error: 'engine_unavailable' })
      parsed = await res.json() as typeof parsed
    } catch {
      return reply.code(502).send({ error: 'engine_unavailable' })
    }
    const created: unknown[] = []
    const needsPerson: Array<{ itemId: string; personName: string; candidates: Array<{ contactId: string; name: string }> }> = []
    for (const it of parsed.items ?? []) {
      let contactId: string | null = null
      let candidates: Array<{ contactId: string; name: string }> = []
      if (it.personName) {
        const { rows } = await db.query<{ id: string; name: string; exact: boolean }>(
          `SELECT co.id, ${NAME} AS name, (lower(${NAME}) = lower($2)) AS exact
           FROM contacts co LEFT JOIN conversations cv ON cv.contact_id = co.id
           WHERE co.user_id = $1 AND NOT co.is_group AND co.merged_into_id IS NULL
             AND (lower(${NAME}) = lower($2) OR ${NAME} ILIKE $2 || ' %' OR ${NAME} ILIKE '% ' || $2 OR ${NAME} ILIKE $2 || '%')
           GROUP BY co.id
           ORDER BY bool_or(lower(${NAME}) = lower($2)) DESC, max(cv.last_message_at) DESC NULLS LAST LIMIT 5`,
          [ownerId, it.personName])
        const exact = rows.filter((r) => r.exact)
        if (exact.length === 1) contactId = exact[0].id
        else if (rows.length === 1) contactId = rows[0].id
        else candidates = rows.map((r) => ({ contactId: r.id, name: r.name }))
      }
      const { rows: [row] } = await db.query(
        `INSERT INTO memory_items (user_id, origin, kind, text, contact_id, due_at, due_has_time, remind_at, review, pinned)
         VALUES ($1, 'teach', $2, $3, $4, $5, $6, $7, 'confirmed', $8) RETURNING id`,
        [ownerId, it.kind, it.text, contactId, it.dueAt, it.dueHasTime, it.remindAt, it.kind === 'fact'])
      created.push(itemShape(await loadItem(ownerId, row.id)))
      if (it.personName && !contactId) needsPerson.push({ itemId: row.id, personName: it.personName, candidates })
    }
    if (created.length) changed(ownerId)
    return { items: created, needsPerson, model: parsed.model ?? null }
  })
}
