/**
 * MeetingMind handoff — see docs/MEETING_HANDOFF.md.
 *
 *   POST /api/meetings/import                         a handed-over meeting → calendar, memory items, warmth
 *   GET  /api/meetings?contactId=                     imported meetings, newest first
 *   GET  /api/meetings/:id                            one meeting with attendees and its memory items
 *   PUT  /api/meetings/:id/attendees/:position        { contactId } — resolve an unmatched attendee
 *
 * Re-importing the same meeting (same app + id) updates it and adds only
 * action items and decisions it hasn't seen; nothing the owner touched changes.
 */
import type { FastifyInstance } from 'fastify'
import { z } from 'zod'
import { db } from '../lib/db'
import { redis } from '../lib/redis'
import { authenticate } from '../plugins/authenticate'
import { getEffectiveScope } from '../lib/org-scope'
import { matchContact, CONTACT_NAME } from '../lib/contact-match'
import { itemShape, loadItem } from './memory-hub'

const INTELLIGENCE = () => process.env.INTELLIGENCE_SERVICE_URL ?? 'http://localhost:8000'
const iso = z.string().datetime({ offset: true })
const MAX_NEW_PER_DAY = 40
const MAX_RECAPS_PER_DAY = 15
const clip = (s: string, n: number) => (s.length > n ? `${s.slice(0, n - 1)}…` : s)

const person = z.object({
  name: z.string().max(200).nullish(),
  email: z.string().max(255).nullish(),
  phone: z.string().max(40).nullish(),
  isMe: z.boolean().default(false),
})

export const handoffSchema = z.object({
  schema: z.literal('meetingmind.meeting.v1'),
  app: z.object({ package: z.string().min(1).max(80), versionName: z.string().max(40).nullish() }),
  meeting: z.object({
    id: z.string().min(1).max(128),
    title: z.string().min(1).max(300),
    type: z.string().max(40).nullish(),
    startedAt: iso,
    endedAt: iso.nullish(),
    language: z.string().max(20).nullish(),
    attendees: z.array(person.extend({ name: z.string().min(1).max(200) })).max(50).default([]),
    summary: z.string().max(20_000).nullish(),
    decisions: z.array(z.object({ text: z.string().min(1).max(1000), evidence: z.string().max(1000).nullish() })).max(50).default([]),
    actionItems: z.array(z.object({
      id: z.string().max(128).nullish(),
      text: z.string().min(1).max(1000),
      owner: person.nullish(),
      dueAt: iso.nullish(),
      dueText: z.string().max(200).nullish(),
      done: z.boolean().default(false),
      evidence: z.string().max(1000).nullish(),
    })).max(100).default([]),
    keyQuotes: z.array(z.object({ speaker: z.string().max(200).nullish(), text: z.string().min(1).max(1000), atSec: z.number().nullish() })).max(30).default([]),
    transcript: z.array(z.object({ speaker: z.string().max(200).nullish(), text: z.string().max(5000), startSec: z.number().nullish() })).max(10_000).nullish(),
  }),
  options: z.object({ draftRecap: z.boolean().default(false) }).default({}),
})

async function owner(request: { user: unknown }): Promise<string> {
  const { userId } = request.user as { userId: string }
  return (await getEffectiveScope(userId)).ownerUserId
}

export async function meetingRoutes(fastify: FastifyInstance) {
  fastify.post('/api/meetings/import', { preHandler: authenticate, bodyLimit: 8 * 1024 * 1024 }, async (request, reply) => {
    const p = handoffSchema.safeParse(request.body)
    if (!p.success) return reply.code(400).send({ error: 'invalid_body', details: p.error.flatten() })
    const ownerId = await owner(request)
    const { app, meeting: m, options } = p.data

    // Flood guard: a rogue app on the phone could fire imports. Re-sends of a
    // known meeting are free; new meetings and recap drafts are capped per day.
    const { rows: [lim] } = await db.query<{ known: boolean; new_today: number; recaps_today: number }>(
      `SELECT EXISTS (SELECT 1 FROM meeting_imports WHERE user_id = $1 AND source_app = $2 AND external_id = $3) AS known,
              (SELECT COUNT(*)::int FROM meeting_imports WHERE user_id = $1 AND created_at > NOW() - INTERVAL '1 day') AS new_today,
              (SELECT COUNT(*)::int FROM memory_items WHERE user_id = $1 AND origin = 'meetingmind' AND followup_draft IS NOT NULL
                 AND created_at > NOW() - INTERVAL '1 day') AS recaps_today`,
      [ownerId, app.package, m.id])
    if (!lim.known && lim.new_today >= MAX_NEW_PER_DAY) {
      return reply.code(429).send({ error: 'daily_import_limit', limit: MAX_NEW_PER_DAY })
    }
    if (options.draftRecap && lim.recaps_today >= MAX_RECAPS_PER_DAY) options.draftRecap = false

    // ── Attendees → contacts ──
    const attendees: Array<{ position: number; name: string; isMe: boolean; contactId: string | null;
      candidates: Array<{ contactId: string; name: string }> }> = []
    for (const [i, a] of m.attendees.entries()) {
      const match = a.isMe ? { contactId: null, candidates: [] } : await matchContact(ownerId, a)
      attendees.push({ position: i, name: a.name, isMe: a.isMe, ...match })
    }
    const others = attendees.filter((a) => !a.isMe)
    const primary = others.find((a) => a.contactId)?.contactId ?? null

    // ── The meeting row (idempotent on app + id) ──
    const { rows: [row] } = await db.query<{ id: string; event_id: string | null; inserted: boolean }>(
      `INSERT INTO meeting_imports (user_id, source_app, external_id, title, meeting_type, started_at, ended_at, summary, payload)
       VALUES ($1, $2, $3, $4, $5, $6, $7, $8, $9)
       ON CONFLICT (user_id, source_app, external_id) DO UPDATE SET title = EXCLUDED.title, meeting_type = EXCLUDED.meeting_type,
         started_at = EXCLUDED.started_at, ended_at = EXCLUDED.ended_at, summary = EXCLUDED.summary,
         payload = EXCLUDED.payload, updated_at = NOW()
       RETURNING id, event_id, (xmax = 0) AS inserted`,
      [ownerId, app.package, m.id, m.title, m.type ?? null, m.startedAt, m.endedAt ?? null, m.summary ?? null, JSON.stringify(p.data)],
    )
    const meetingId = row.id

    // Attendees: keep a contact the owner picked earlier.
    const { rows: prevAtt } = await db.query<{ position: number; contact_id: string | null }>(
      `SELECT position, contact_id FROM meeting_import_attendees WHERE meeting_id = $1`, [meetingId])
    const kept = new Map(prevAtt.map((a) => [a.position, a.contact_id]))
    await db.query(`DELETE FROM meeting_import_attendees WHERE meeting_id = $1`, [meetingId])
    for (const a of attendees) {
      a.contactId = a.contactId ?? kept.get(a.position) ?? null
      await db.query(
        `INSERT INTO meeting_import_attendees (meeting_id, position, name, contact_id, is_me) VALUES ($1, $2, $3, $4, $5)`,
        [meetingId, a.position, a.name, a.contactId, a.isMe])
    }

    // ── Calendar: a Zuri "meeting" event ──
    const description = [m.summary ? clip(m.summary, 1500) : null, `From ${app.package.split('.').pop()}`].filter(Boolean).join('\n\n')
    let eventId = row.event_id
    if (eventId) {
      await db.query(
        `UPDATE events SET title = $3, description = $4, event_datetime = $5, event_date = ($5::timestamptz)::date,
           contact_id = COALESCE(contact_id, $6), updated_at = NOW() WHERE user_id = $1 AND id = $2`,
        [ownerId, eventId, m.title, description, m.startedAt, primary])
    } else {
      const { rows: [ev] } = await db.query<{ id: string }>(
        `INSERT INTO events (user_id, contact_id, event_type, title, description, event_date, event_datetime, source,
           is_confirmed, confidence_score, metadata)
         VALUES ($1, $2, 'meeting', $3, $4, ($5::timestamptz)::date, $5, 'user_input', true, 1.0, $6) RETURNING id`,
        [ownerId, primary, m.title, description, m.startedAt,
         JSON.stringify({ meetingImportId: meetingId, sourceApp: app.package, endedAt: m.endedAt ?? null })])
      eventId = ev.id
      await db.query(`UPDATE meeting_imports SET event_id = $2 WHERE id = $1`, [meetingId, eventId])
    }

    // ── Action items and decisions → memory items (suggested, for review) ──
    const { rows: seen } = await db.query<{ text: string }>(
      `SELECT text FROM memory_items WHERE meeting_id = $1`, [meetingId])
    const seenTexts = new Set(seen.map((s) => s.text.trim().toLowerCase()))
    const createdIds: string[] = []
    const insertItem = async (it: { kind: string; text: string; contactId: string | null; dueAt?: string | null;
      dueText?: string | null; status?: string; quote?: string | null }) => {
      if (seenTexts.has(it.text.trim().toLowerCase())) return
      seenTexts.add(it.text.trim().toLowerCase())
      const { rows: [r] } = await db.query<{ id: string }>(
        `INSERT INTO memory_items (user_id, origin, kind, text, contact_id, due_at, due_text, due_has_time, status, review,
           source_quote, source_sent_at, meeting_id)
         VALUES ($1, 'meetingmind', $2, $3, $4, $5, $6, $7, $8, 'suggested', $9, $10, $11) RETURNING id`,
        [ownerId, it.kind, it.text, it.contactId, it.dueAt ?? null, it.dueText ?? null,
         !!it.dueAt && !/T00:00(:00(\.0+)?)?(Z|[+-]\d\d:?\d\d)$/.test(it.dueAt), it.status ?? 'open', it.quote ?? null, m.startedAt, meetingId])
      createdIds.push(r.id)
    }
    for (const a of m.actionItems) {
      let kind = 'task'
      let contactId = primary
      if (a.owner?.isMe) {
        kind = primary ? 'my_promise' : 'task'
      } else if (a.owner?.name || a.owner?.phone || a.owner?.email) {
        const att = others.find((o) => o.name.toLowerCase() === (a.owner?.name ?? '').toLowerCase())
        const id = att?.contactId ?? (await matchContact(ownerId, a.owner)).contactId
        if (id) { kind = 'their_promise'; contactId = id }
      }
      await insertItem({ kind, text: a.text, contactId, dueAt: a.dueAt, dueText: a.dueText,
        status: a.done ? 'done' : 'open', quote: a.evidence })
    }
    for (const d of m.decisions) {
      await insertItem({ kind: 'note', text: `Decided in "${clip(m.title, 80)}": ${d.text}`, contactId: primary, quote: d.evidence })
    }

    // ── Optional: a recap message in the owner's voice ──
    let recap: { itemId: string; messages: string[] } | { error: string } | undefined
    if (options.draftRecap) {
      if (!primary) recap = { error: 'no_matched_attendee' }
      else {
        const parts = [
          m.decisions.length ? `decided: ${m.decisions.map((d) => d.text).join('; ')}` : '',
          m.actionItems.length ? `next steps: ${m.actionItems.map((a) => a.text).join('; ')}` : '',
        ].filter(Boolean).join('. ')
        const reason = clip(`Send a short, warm recap after today's meeting "${m.title}". ${parts}`, 400)
        try {
          const res = await fetch(`${INTELLIGENCE()}/internal/ai/network/opener`, {
            method: 'POST', headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({ user_id: ownerId, contact_id: primary, reason }),
            signal: AbortSignal.timeout(180_000),
          })
          const j = (await res.json().catch(() => ({}))) as { messages?: string[]; model?: string }
          if (res.ok && j.messages?.length) {
            const { rows: [r] } = await db.query<{ id: string }>(
              `INSERT INTO memory_items (user_id, origin, kind, text, contact_id, review, meeting_id, followup_draft)
               VALUES ($1, 'meetingmind', 'task', $2, $3, 'confirmed', $4, $5) RETURNING id`,
              [ownerId, `Send a recap of "${clip(m.title, 120)}"`, primary, meetingId,
               JSON.stringify({ messages: j.messages, model: j.model ?? null, createdAt: new Date().toISOString() })])
            createdIds.push(r.id)
            recap = { itemId: r.id, messages: j.messages }
          } else recap = { error: 'draft_failed' }
        } catch {
          recap = { error: 'engine_unavailable' }
        }
      }
    }

    if (createdIds.length) redis.publish(`memory:changed:${ownerId}`, '{}').catch(() => {})
    const items = []
    for (const id of createdIds) items.push(itemShape(await loadItem(ownerId, id)))
    return reply.code(row.inserted ? 201 : 200).send({
      meetingId, eventId, created: row.inserted,
      attendees: attendees.map((a) => ({ position: a.position, name: a.name, isMe: a.isMe, contactId: a.contactId,
        candidates: a.contactId || a.isMe ? [] : a.candidates })),
      items,
      ...(recap ? { recap } : {}),
    })
  })

  fastify.get('/api/meetings', { preHandler: authenticate }, async (request) => {
    const q = request.query as { contactId?: string; limit?: string }
    const ownerId = await owner(request)
    const limit = Math.min(parseInt(q.limit ?? '30', 10) || 30, 100)
    const { rows } = await db.query(
      `SELECT mi.id, mi.title, mi.meeting_type, mi.started_at, mi.ended_at, mi.summary, mi.source_app, mi.event_id,
              (SELECT json_agg(json_build_object('name', a.name, 'contactId', a.contact_id, 'isMe', a.is_me) ORDER BY a.position)
                 FROM meeting_import_attendees a WHERE a.meeting_id = mi.id) AS attendees
       FROM meeting_imports mi
       WHERE mi.user_id = $1 AND ($2::uuid IS NULL OR EXISTS (
         SELECT 1 FROM meeting_import_attendees a WHERE a.meeting_id = mi.id AND a.contact_id = $2))
       ORDER BY mi.started_at DESC LIMIT $3`,
      [ownerId, q.contactId ?? null, limit])
    return { meetings: rows.map((r) => ({ id: r.id, title: r.title, type: r.meeting_type, startedAt: r.started_at,
      endedAt: r.ended_at, summary: r.summary, sourceApp: r.source_app, eventId: r.event_id, attendees: r.attendees ?? [] })) }
  })

  fastify.get('/api/meetings/:id', { preHandler: authenticate }, async (request, reply) => {
    const { id } = request.params as { id: string }
    if (!z.string().uuid().safeParse(id).success) return reply.code(404).send({ error: 'not_found' })
    const ownerId = await owner(request)
    const { rows: [mt] } = await db.query(`SELECT * FROM meeting_imports WHERE user_id = $1 AND id = $2`, [ownerId, id])
    if (!mt) return reply.code(404).send({ error: 'not_found' })
    const { rows: att } = await db.query(
      `SELECT a.position, a.name, a.is_me, a.contact_id, ${CONTACT_NAME} AS contact_name
       FROM meeting_import_attendees a LEFT JOIN contacts co ON co.id = a.contact_id
       WHERE a.meeting_id = $1 ORDER BY a.position`, [id])
    const { rows: its } = await db.query(`SELECT id FROM memory_items WHERE meeting_id = $1 AND deleted_at IS NULL ORDER BY created_at`, [id])
    const items = []
    for (const r of its) items.push(itemShape(await loadItem(ownerId, r.id)))
    const payload = typeof mt.payload === 'string' ? JSON.parse(mt.payload) : mt.payload
    return {
      meeting: { id: mt.id, title: mt.title, type: mt.meeting_type, startedAt: mt.started_at, endedAt: mt.ended_at,
        summary: mt.summary, sourceApp: mt.source_app, eventId: mt.event_id,
        decisions: payload?.meeting?.decisions ?? [], keyQuotes: payload?.meeting?.keyQuotes ?? [],
        hasTranscript: Array.isArray(payload?.meeting?.transcript) && payload.meeting.transcript.length > 0 },
      attendees: att.map((a) => ({ position: a.position, name: a.name, isMe: a.is_me, contactId: a.contact_id, contactName: a.contact_name })),
      items,
    }
  })

  fastify.put('/api/meetings/:id/attendees/:position', { preHandler: authenticate }, async (request, reply) => {
    const { id, position } = request.params as { id: string; position: string }
    const p = z.object({ contactId: z.string().uuid().nullable() }).safeParse(request.body)
    if (!p.success || !z.string().uuid().safeParse(id).success) return reply.code(400).send({ error: 'invalid_body' })
    const ownerId = await owner(request)
    const { rows: [mt] } = await db.query<{ id: string; event_id: string | null }>(
      `SELECT id, event_id FROM meeting_imports WHERE user_id = $1 AND id = $2`, [ownerId, id])
    if (!mt) return reply.code(404).send({ error: 'not_found' })
    if (p.data.contactId) {
      const { rows } = await db.query(`SELECT 1 FROM contacts WHERE user_id = $1 AND id = $2`, [ownerId, p.data.contactId])
      if (!rows.length) return reply.code(404).send({ error: 'contact_not_found' })
    }
    const r = await db.query(`UPDATE meeting_import_attendees SET contact_id = $3 WHERE meeting_id = $1 AND position = $2 AND NOT is_me`,
      [id, parseInt(position, 10), p.data.contactId])
    if (!r.rowCount) return reply.code(404).send({ error: 'not_found' })
    if (p.data.contactId) {
      // The meeting's items and event had no person yet: give them this one.
      await db.query(`UPDATE memory_items SET contact_id = $2, updated_at = NOW() WHERE meeting_id = $1 AND contact_id IS NULL`, [id, p.data.contactId])
      if (mt.event_id) await db.query(`UPDATE events SET contact_id = COALESCE(contact_id, $2) WHERE id = $1`, [mt.event_id, p.data.contactId])
      redis.publish(`memory:changed:${ownerId}`, '{}').catch(() => {})
    }
    return reply.code(204).send()
  })
}
