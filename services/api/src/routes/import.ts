/**
 * Business Studio import with undo (docs/STUDIO_DOCUMENTS_LINK_PLAN.md §4).
 *
 * The phone parses the file (samples, AI prompt, forgiving parsing) and sends
 * rows here. Field names match the phone's importer:
 *   customers: name, phone, email, company
 *   products:  name, price, type, category, cost, stock, reorder_at, sku
 *   suppliers: company, contact, phone, email, payment_terms
 *   deals:     title, customer, value, stage
 *   projects:  title, due_date
 *
 *   POST /api/import/preview   { customers?, products?, suppliers?, deals?, projects? } → per-row create | update | error
 *   POST /api/import/commit    same body (+ sourceName?) → { importId, summary, errors }
 *   POST /api/import/:id/undo  → removes what it created, restores what it changed
 *   GET  /api/import/runs      → recent imports
 *
 * Existing rows are matched (customers by phone, email or name; products by
 * SKU or name; suppliers by company; deals by title; projects by title) and
 * only filled in where empty — an import never overwrites what's there.
 */
import type { FastifyInstance } from 'fastify'
import { z } from 'zod'
import { db } from '../lib/db'
import { authenticate } from '../plugins/authenticate'
import { jidForPhone, matchContact } from '../lib/contact-match'

const MAX_ROWS = 2000
const DEAL_STAGES = ['discovery', 'qualified', 'proposal', 'negotiation', 'closed_won', 'closed_lost']
const ITEM_TYPES = ['product', 'service', 'bundle', 'subscription', 'package', 'digital_product']

const str = (max: number) => z.union([z.string(), z.number()]).transform((v) => String(v).trim()).pipe(z.string().max(max)).nullish()
const num = z.union([z.number(), z.string()]).nullish().transform((v, ctx) => {
  if (v === null || v === undefined || v === '') return null
  if (typeof v === 'number') return v
  const cleaned = v.replace(/[^\d.,-]/g, '').replace(/,(?=\d{3}(\D|$))/g, '').replace(',', '.')
  const n = Number(cleaned)
  if (!Number.isFinite(n)) { ctx.addIssue({ code: 'custom', message: `"${v}" is not a number` }); return z.NEVER }
  return n
})

const bodySchema = z.object({
  sourceName: z.string().max(255).optional(),
  customers: z.array(z.object({ name: str(255), phone: str(40), email: str(255), company: str(255) }).passthrough()).max(MAX_ROWS).default([]),
  products: z.array(z.object({ name: str(255), price: num, type: str(40), category: str(100), cost: num, stock: num,
    reorder_at: num, sku: str(100), currency: str(10), description: str(4000) }).passthrough()).max(MAX_ROWS).default([]),
  suppliers: z.array(z.object({ company: str(255), contact: str(255), phone: str(40), email: str(255), payment_terms: str(255) }).passthrough()).max(MAX_ROWS).default([]),
  deals: z.array(z.object({ title: str(255), customer: str(255), value: num, stage: str(40), currency: str(10) }).passthrough()).max(MAX_ROWS).default([]),
  projects: z.array(z.object({ title: str(255), due_date: str(40), customer: str(255) }).passthrough()).max(MAX_ROWS).default([]),
})
type Body = z.infer<typeof bodySchema>

type Plan = { kind: string; index: number; action: 'create' | 'update' | 'error'; matchId?: string; reason?: string }
type Created = { table: string; id: string }
type Updated = { table: string; id: string; before: Record<string, unknown> }

function isoDate(s: string | null | undefined): string | null {
  if (!s) return null
  const m = s.match(/^(\d{4})-(\d{2})-(\d{2})/)
  if (m) return `${m[1]}-${m[2]}-${m[3]}`
  const d = new Date(s)
  return Number.isNaN(d.getTime()) ? null : d.toISOString().slice(0, 10)
}

/** Fill only empty columns of an existing row; returns the old values of what changed. */
async function fillEmpty(table: string, id: string, values: Record<string, unknown>): Promise<Updated | null> {
  const cols = Object.keys(values).filter((k) => values[k] !== null && values[k] !== undefined && values[k] !== '')
  if (!cols.length) return null
  const { rows: [cur] } = await db.query(`SELECT ${cols.join(', ')} FROM ${table} WHERE id = $1`, [id])
  const change = cols.filter((c) => cur[c] === null || cur[c] === '' || (c === 'customer_status' && cur[c] === 'contact'))
  if (!change.length) return null
  const before: Record<string, unknown> = {}
  for (const c of change) before[c] = cur[c]
  await db.query(
    `UPDATE ${table} SET ${change.map((c, i) => `${c} = $${i + 2}`).join(', ')}, updated_at = NOW() WHERE id = $1`,
    [id, ...change.map((c) => values[c])])
  return { table, id, before }
}

async function findCustomer(userId: string, r: { name?: string | null; phone?: string | null; email?: string | null }) {
  const m = await matchContact(userId, { name: r.name, phone: r.phone, email: r.email })
  return m.contactId
}

async function findProduct(userId: string, r: { name?: string | null; sku?: string | null }) {
  const { rows } = await db.query<{ id: string }>(
    `SELECT id FROM products WHERE user_id = $1 AND ((NULLIF($2, '') IS NOT NULL AND lower(sku) = lower($2)) OR lower(name) = lower($3))
     ORDER BY (lower(sku) = lower($2)) DESC NULLS LAST LIMIT 1`, [userId, r.sku ?? '', r.name ?? ''])
  return rows[0]?.id ?? null
}

async function findBy(table: string, col: string, userId: string, v: string | null | undefined) {
  if (!v) return null
  const { rows } = await db.query<{ id: string }>(`SELECT id FROM ${table} WHERE user_id = $1 AND lower(${col}) = lower($2) LIMIT 1`, [userId, v])
  return rows[0]?.id ?? null
}

async function plan(userId: string, b: Body): Promise<Plan[]> {
  const out: Plan[] = []
  for (const [i, r] of b.customers.entries()) {
    if (!r.name && !r.phone && !r.email) { out.push({ kind: 'customers', index: i, action: 'error', reason: 'needs a name, phone or email' }); continue }
    const id = await findCustomer(userId, r)
    out.push(id ? { kind: 'customers', index: i, action: 'update', matchId: id } : { kind: 'customers', index: i, action: 'create' })
  }
  for (const [i, r] of b.products.entries()) {
    if (!r.name) { out.push({ kind: 'products', index: i, action: 'error', reason: 'needs a name' }); continue }
    const id = await findProduct(userId, r)
    out.push(id ? { kind: 'products', index: i, action: 'update', matchId: id } : { kind: 'products', index: i, action: 'create' })
  }
  for (const [i, r] of b.suppliers.entries()) {
    if (!r.company) { out.push({ kind: 'suppliers', index: i, action: 'error', reason: 'needs a company' }); continue }
    const id = await findBy('suppliers', 'company', userId, r.company)
    out.push(id ? { kind: 'suppliers', index: i, action: 'update', matchId: id } : { kind: 'suppliers', index: i, action: 'create' })
  }
  for (const [i, r] of b.deals.entries()) {
    if (!r.title) { out.push({ kind: 'deals', index: i, action: 'error', reason: 'needs a title' }); continue }
    if (!r.customer) { out.push({ kind: 'deals', index: i, action: 'error', reason: 'needs a customer' }); continue }
    if (r.stage && !DEAL_STAGES.includes(r.stage.toLowerCase().replace(/\s+/g, '_'))) {
      out.push({ kind: 'deals', index: i, action: 'error', reason: `stage must be one of ${DEAL_STAGES.join(', ')}` }); continue
    }
    const id = await findBy('deals', 'title', userId, r.title)
    out.push(id ? { kind: 'deals', index: i, action: 'update', matchId: id } : { kind: 'deals', index: i, action: 'create' })
  }
  for (const [i, r] of b.projects.entries()) {
    if (!r.title) { out.push({ kind: 'projects', index: i, action: 'error', reason: 'needs a title' }); continue }
    if (r.due_date && !isoDate(r.due_date)) { out.push({ kind: 'projects', index: i, action: 'error', reason: `"${r.due_date}" is not a date` }); continue }
    const id = await findBy('projects', 'title', userId, r.title)
    out.push(id ? { kind: 'projects', index: i, action: 'update', matchId: id } : { kind: 'projects', index: i, action: 'create' })
  }
  return out
}

function summarise(p: Plan[]) {
  const s: Record<string, { create: number; update: number; error: number }> = {}
  for (const x of p) {
    s[x.kind] ??= { create: 0, update: 0, error: 0 }
    s[x.kind][x.action]++
  }
  return s
}

export async function importRoutes(fastify: FastifyInstance) {
  fastify.post('/api/import/preview', { preHandler: authenticate, bodyLimit: 10 * 1024 * 1024 }, async (request, reply) => {
    const { userId } = request.user as { userId: string }
    const p = bodySchema.safeParse(request.body)
    if (!p.success) return reply.code(400).send({ error: 'invalid_body', details: p.error.flatten() })
    const rows = await plan(userId, p.data)
    return { rows, summary: summarise(rows) }
  })

  fastify.post('/api/import/commit', { preHandler: authenticate, bodyLimit: 10 * 1024 * 1024 }, async (request, reply) => {
    const { userId } = request.user as { userId: string }
    const p = bodySchema.safeParse(request.body)
    if (!p.success) return reply.code(400).send({ error: 'invalid_body', details: p.error.flatten() })
    const b = p.data
    const rows = await plan(userId, b)
    const created: Created[] = []
    const updated: Updated[] = []
    const errors: Plan[] = rows.filter((r) => r.action === 'error')
    const at = (kind: string, i: number) => rows.find((r) => r.kind === kind && r.index === i)!
    const customerIds = new Map<string, string>()   // lower(name) -> id, for deals in the same file

    const tryRow = async (kind: string, i: number, fn: () => Promise<void>) => {
      try { await fn() } catch (e) { errors.push({ kind, index: i, action: 'error', reason: (e as Error).message.slice(0, 200) }) }
    }

    for (const [i, r] of b.customers.entries()) {
      const pl = at('customers', i)
      if (pl.action === 'error') continue
      await tryRow('customers', i, async () => {
        if (pl.action === 'update') {
          const u = await fillEmpty('contacts', pl.matchId!, { custom_name: r.name, email: r.email, company: r.company, customer_status: 'customer' })
          if (u) updated.push(u)
          if (r.name) customerIds.set(r.name.toLowerCase(), pl.matchId!)
          return
        }
        const resolved = r.phone ? await jidForPhone(userId, r.phone) : null
        const jid = resolved?.jid ?? `import_${Date.now()}_${Math.random().toString(36).slice(2, 7)}@c.us`
        const { rows: [c] } = await db.query<{ id: string }>(
          `INSERT INTO contacts (user_id, whatsapp_jid, display_name, custom_name, phone_number, email, company, customer_status, source)
           VALUES ($1, $2, $3, $3, $4, $5, $6, 'customer', 'import') RETURNING id`,
          [userId, jid, r.name || r.phone || r.email, resolved?.digits ?? null, r.email ?? null, r.company ?? null])
        created.push({ table: 'contacts', id: c.id })
        if (r.name) customerIds.set(r.name.toLowerCase(), c.id)
      })
    }

    for (const [i, r] of b.products.entries()) {
      const pl = at('products', i)
      if (pl.action === 'error') continue
      const type = r.type && ITEM_TYPES.includes(r.type.toLowerCase()) ? r.type.toLowerCase() : 'product'
      await tryRow('products', i, async () => {
        const values = {
          price: r.price, selling_price: r.price, purchase_cost: r.cost, category: r.category, sku: r.sku,
          description: r.description, stock: r.stock === null ? null : Math.round(r.stock as number),
          minimum_stock: r.reorder_at === null ? null : Math.round(r.reorder_at as number),
        }
        if (pl.action === 'update') {
          const u = await fillEmpty('products', pl.matchId!, values)
          if (u) updated.push(u)
          return
        }
        const track = type === 'product' || type === 'bundle'
        const { rows: [prod] } = await db.query<{ id: string }>(
          `INSERT INTO products (user_id, name, description, price, selling_price, purchase_cost, currency, category, sku, item_type,
                                 stock, available, minimum_stock, track_inventory, status)
           VALUES ($1, $2, $3, $4, $4, $5, $6, $7, $8, $9, $10, $10, $11, $12, 'active') RETURNING id`,
          [userId, r.name, values.description ?? null, values.price ?? null, values.purchase_cost ?? 0,
           (r.currency || 'ZMW').toUpperCase().slice(0, 10), values.category ?? null, values.sku ?? null, type,
           track ? (values.stock ?? 0) : 0, track ? (values.minimum_stock ?? 0) : 0, track])
        created.push({ table: 'products', id: prod.id })
      })
    }

    for (const [i, r] of b.suppliers.entries()) {
      const pl = at('suppliers', i)
      if (pl.action === 'error') continue
      await tryRow('suppliers', i, async () => {
        const values = { contact: r.contact, phone: r.phone, email: r.email, payment_terms: r.payment_terms }
        if (pl.action === 'update') {
          const u = await fillEmpty('suppliers', pl.matchId!, values)
          if (u) updated.push(u)
          return
        }
        const { rows: [s] } = await db.query<{ id: string }>(
          `INSERT INTO suppliers (user_id, company, contact, phone, whatsapp, email, payment_terms)
           VALUES ($1, $2, $3, $4, $4, $5, $6) RETURNING id`,
          [userId, r.company, r.contact ?? null, r.phone ?? null, r.email ?? null, r.payment_terms ?? null])
        created.push({ table: 'suppliers', id: s.id })
      })
    }

    for (const [i, r] of b.deals.entries()) {
      const pl = at('deals', i)
      if (pl.action === 'error') continue
      await tryRow('deals', i, async () => {
        const stage = r.stage ? r.stage.toLowerCase().replace(/\s+/g, '_') : 'discovery'
        const valueCents = r.value === null ? null : Math.round((r.value as number) * 100)
        if (pl.action === 'update') {
          const u = await fillEmpty('deals', pl.matchId!, { value_cents: valueCents })
          if (u) updated.push(u)
          return
        }
        let contactId = customerIds.get(r.customer!.toLowerCase()) ?? (await findCustomer(userId, { name: r.customer }))
        if (!contactId) {
          const { rows: [c] } = await db.query<{ id: string }>(
            `INSERT INTO contacts (user_id, whatsapp_jid, display_name, custom_name, customer_status, source)
             VALUES ($1, $2, $3, $3, 'customer', 'import') RETURNING id`,
            [userId, `import_${Date.now()}_${Math.random().toString(36).slice(2, 7)}@c.us`, r.customer])
          created.push({ table: 'contacts', id: c.id })
          customerIds.set(r.customer!.toLowerCase(), c.id)
          contactId = c.id
        }
        const { rows: [d] } = await db.query<{ id: string }>(
          `INSERT INTO deals (user_id, contact_id, title, stage, value_cents, currency, source)
           VALUES ($1, $2, $3, $4, $5, $6, 'manual') RETURNING id`,
          [userId, contactId, r.title, stage, valueCents ?? 0, (r.currency || 'ZMW').toUpperCase().slice(0, 10)])
        created.push({ table: 'deals', id: d.id })
      })
    }

    for (const [i, r] of b.projects.entries()) {
      const pl = at('projects', i)
      if (pl.action === 'error') continue
      await tryRow('projects', i, async () => {
        const due = isoDate(r.due_date)
        const contactId = r.customer ? (customerIds.get(r.customer.toLowerCase()) ?? (await findCustomer(userId, { name: r.customer }))) : null
        if (pl.action === 'update') {
          const u = await fillEmpty('projects', pl.matchId!, { due_date: due, contact_id: contactId })
          if (u) updated.push(u)
          return
        }
        const { rows: [pr] } = await db.query<{ id: string }>(
          `INSERT INTO projects (user_id, title, due_date, contact_id) VALUES ($1, $2, $3, $4) RETURNING id`,
          [userId, r.title, due, contactId])
        created.push({ table: 'projects', id: pr.id })
      })
    }

    const done = rows.filter((r) => r.action !== 'error' && !errors.some((e) => e.kind === r.kind && e.index === r.index))
    const summary = summarise([...done, ...errors])
    const { rows: [run] } = await db.query<{ id: string }>(
      `INSERT INTO import_runs (user_id, source_name, summary, created_rows, updated_rows, errors)
       VALUES ($1, $2, $3, $4, $5, $6) RETURNING id`,
      [userId, b.sourceName ?? null, JSON.stringify(summary), JSON.stringify(created), JSON.stringify(updated), JSON.stringify(errors)])
    return reply.code(201).send({ importId: run.id, summary, created: created.length, updated: updated.length, errors })
  })

  fastify.post('/api/import/:id/undo', { preHandler: authenticate }, async (request, reply) => {
    const { userId } = request.user as { userId: string }
    const { id } = request.params as { id: string }
    if (!z.string().uuid().safeParse(id).success) return reply.code(404).send({ error: 'not_found' })
    const { rows: [run] } = await db.query(`SELECT * FROM import_runs WHERE id = $1 AND user_id = $2`, [id, userId])
    if (!run) return reply.code(404).send({ error: 'not_found' })
    if (run.status === 'undone') return reply.code(409).send({ error: 'already_undone' })
    const created = (typeof run.created_rows === 'string' ? JSON.parse(run.created_rows) : run.created_rows) as Created[]
    const updated = (typeof run.updated_rows === 'string' ? JSON.parse(run.updated_rows) : run.updated_rows) as Updated[]
    const allowed = new Set(['contacts', 'products', 'suppliers', 'deals', 'projects'])

    let removed = 0, kept = 0, restored = 0
    // Children first: projects and deals point at contacts.
    const order = ['projects', 'deals', 'products', 'suppliers', 'contacts']
    for (const table of order) {
      for (const c of created.filter((x) => x.table === table && allowed.has(x.table))) {
        try {
          if (table === 'contacts') {
            // Only remove an imported contact nobody has talked to since.
            const r = await db.query(
              `DELETE FROM contacts WHERE id = $1 AND user_id = $2
                 AND NOT EXISTS (SELECT 1 FROM conversations cv WHERE cv.contact_id = contacts.id)
                 AND NOT EXISTS (SELECT 1 FROM documents d WHERE d.contact_id = contacts.id)
                 AND NOT EXISTS (SELECT 1 FROM deals dl WHERE dl.contact_id = contacts.id)`, [c.id, userId])
            if (r.rowCount) removed++; else kept++
          } else if (table === 'products') {
            const r = await db.query(
              `DELETE FROM products WHERE id = $1 AND user_id = $2
                 AND NOT EXISTS (SELECT 1 FROM stock_movements sm WHERE sm.product_id = products.id)
                 AND NOT EXISTS (SELECT 1 FROM contact_products cp WHERE cp.product_id = products.id)`, [c.id, userId])
            if (r.rowCount) removed++
            else { await db.query(`UPDATE products SET status = 'archived', updated_at = NOW() WHERE id = $1 AND user_id = $2`, [c.id, userId]); kept++ }
          } else {
            const r = await db.query(`DELETE FROM ${table} WHERE id = $1 AND user_id = $2`, [c.id, userId])
            if (r.rowCount) removed++
          }
        } catch {
          kept++
        }
      }
    }
    for (const u of updated.filter((x) => allowed.has(x.table))) {
      const cols = Object.keys(u.before)
      if (!cols.length) continue
      await db.query(
        `UPDATE ${u.table} SET ${cols.map((c, i) => `${c} = $${i + 3}`).join(', ')}, updated_at = NOW() WHERE id = $1 AND user_id = $2`,
        [u.id, userId, ...cols.map((c) => u.before[c])]).then(() => { restored++ }).catch(() => {})
    }
    await db.query(`UPDATE import_runs SET status = 'undone', undone_at = NOW() WHERE id = $1`, [id])
    return { removed, kept, restored }
  })

  fastify.get('/api/import/runs', { preHandler: authenticate }, async (request) => {
    const { userId } = request.user as { userId: string }
    const { rows } = await db.query(
      `SELECT id, source_name, status, summary, jsonb_array_length(created_rows) AS created, jsonb_array_length(updated_rows) AS updated,
              jsonb_array_length(errors) AS errors, created_at, undone_at
       FROM import_runs WHERE user_id = $1 ORDER BY created_at DESC LIMIT 30`, [userId])
    return { runs: rows.map((r) => ({ id: r.id, sourceName: r.source_name, status: r.status, summary: r.summary,
      created: r.created, updated: r.updated, errors: r.errors, createdAt: r.created_at, undoneAt: r.undone_at })) }
  })
}
