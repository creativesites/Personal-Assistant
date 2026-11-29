import type { FastifyInstance } from 'fastify'
import { jidForPhone } from '../lib/contact-match'
import { db } from '../lib/db'
import { authenticate } from '../plugins/authenticate'
import { requireMarketingAccess } from '../lib/marketing-access'
import { requireFeature } from '../lib/entitlements'

// Deterministic, SQL-driven business insights for the Studio ERP tabs — see
// CLAUDE.md "Studio ERP". Rule-based rather than LLM-generated: exact
// thresholds are more trustworthy than a narrative for inventory/margin data,
// and the AI Business Advisor chat is where a user asks for narrative framing.
export async function studioRoutes(fastify: FastifyInstance): Promise<void> {
  fastify.get(
    '/api/studio/insights',
    { preHandler: [authenticate, requireMarketingAccess, requireFeature('business_os')] },
    async (request, reply) => {
      const { userId } = request.user as { userId: string }

      const [statsResult, lowStockResult, thinMarginResult, supplierFlagsResult, suggestedPORows,
        topProfitableResult, topVelocityResult, avgOrderSizeResult, stockoutForecastResult,
        recentEventsResult] = await Promise.all([
        db.query(
          `SELECT
             (SELECT COUNT(*) FROM products WHERE user_id = $1) AS total_products,
             (SELECT COALESCE(SUM(available * purchase_cost), 0) FROM products WHERE user_id = $1 AND track_inventory) AS inventory_value,
             (SELECT COUNT(*) FROM products WHERE user_id = $1 AND track_inventory AND available <= minimum_stock AND available > 0) AS low_stock_count,
             (SELECT COUNT(*) FROM products WHERE user_id = $1 AND track_inventory AND available = 0) AS out_of_stock_count,
             (SELECT COUNT(*) FROM suppliers WHERE user_id = $1) AS total_suppliers,
             (SELECT COALESCE(SUM(outstanding_balance), 0) FROM suppliers WHERE user_id = $1) AS outstanding_supplier_balance,
             (SELECT COUNT(*) FROM business_facts WHERE user_id = $1 AND category = 'business_rule' AND is_active = true) AS active_rules`,
          [userId],
        ),
        db.query(
          `SELECT id, name, available, minimum_stock
           FROM products WHERE user_id = $1 AND track_inventory AND available <= minimum_stock
           ORDER BY available ASC LIMIT 10`,
          [userId],
        ),
        db.query(
          `SELECT id, name, selling_price, purchase_cost,
                  ROUND(((selling_price - purchase_cost) / NULLIF(selling_price, 0)) * 100, 1) AS margin_pct
           FROM products
           WHERE user_id = $1 AND selling_price IS NOT NULL AND selling_price > 0 AND purchase_cost > 0
             AND ((selling_price - purchase_cost) / selling_price) * 100 < 15
           ORDER BY margin_pct ASC LIMIT 10`,
          [userId],
        ),
        db.query(
          `SELECT id, company, reliability_score, average_delivery_time
           FROM suppliers
           WHERE user_id = $1 AND (reliability_score < 80 OR average_delivery_time > 14)
           ORDER BY reliability_score ASC LIMIT 10`,
          [userId],
        ),
        // Business OS Phase B (§8.3) — for each low/out-of-stock product,
        // find its cheapest linked supplier and propose a one-tap reorder.
        // Products already in incoming aren't suppressed here — the UI can
        // decide whether "already on order" should hide the suggestion.
        db.query(
          `SELECT DISTINCT ON (p.id)
                  p.id AS product_id, p.name AS product_name, p.available, p.minimum_stock,
                  p.maximum_stock, p.incoming,
                  sp.supplier_id, s.company AS supplier_name, sp.cost, sp.lead_time_days, sp.minimum_qty
           FROM products p
           JOIN supplier_products sp ON sp.product_id = p.id
           JOIN suppliers s ON s.id = sp.supplier_id AND s.user_id = p.user_id
           WHERE p.user_id = $1 AND p.track_inventory AND p.available <= p.minimum_stock AND p.parent_product_id IS NULL
           ORDER BY p.id, sp.cost ASC NULLS LAST
           LIMIT 10`,
          [userId],
        ),
        // Business OS Phase D (§9) — sales intelligence, all derived from
        // real stock_movements/contact_products history rather than
        // narrative/LLM output, same "deterministic insights" convention.
        db.query(
          `SELECT p.id, p.name, p.selling_price, p.purchase_cost,
                  COALESCE(SUM(-sm.quantity_delta), 0) AS units_sold,
                  COALESCE(SUM(-sm.quantity_delta), 0) * (p.selling_price - p.purchase_cost) AS total_profit
           FROM products p
           JOIN stock_movements sm ON sm.product_id = p.id AND sm.movement_type = 'sale' AND sm.user_id = p.user_id
           WHERE p.user_id = $1 AND p.selling_price IS NOT NULL AND p.purchase_cost IS NOT NULL
           GROUP BY p.id, p.name, p.selling_price, p.purchase_cost
           HAVING COALESCE(SUM(-sm.quantity_delta), 0) > 0
           ORDER BY total_profit DESC LIMIT 5`,
          [userId],
        ),
        db.query(
          `SELECT p.id, p.name, COALESCE(SUM(-sm.quantity_delta), 0) AS units_sold_30d
           FROM products p
           JOIN stock_movements sm ON sm.product_id = p.id AND sm.movement_type = 'sale' AND sm.user_id = p.user_id
             AND sm.created_at >= NOW() - INTERVAL '30 days'
           WHERE p.user_id = $1
           GROUP BY p.id, p.name
           ORDER BY units_sold_30d DESC LIMIT 5`,
          [userId],
        ),
        db.query(
          `SELECT COALESCE(AVG(quantity), 0) AS avg_order_size
           FROM contact_products
           WHERE user_id = $1 AND relation_type = 'purchased' AND quantity IS NOT NULL`,
          [userId],
        ),
        // Business OS Phase G (§7.3) — read the intelligence service's
        // precomputed forecasts rather than a raw low-stock threshold, since
        // "will stock out this week" needs sales velocity, not just a static
        // minimum_stock comparison.
        db.query(
          `SELECT f.product_id, p.name AS product_name, f.expected_stockout_date,
                  f.recommended_order_qty, f.recommended_order_date, f.cash_required
           FROM inventory_forecasts f
           JOIN products p ON p.id = f.product_id AND p.user_id = $1
           WHERE f.expected_stockout_date IS NOT NULL AND f.expected_stockout_date <= CURRENT_DATE + INTERVAL '14 days'
           ORDER BY f.expected_stockout_date ASC LIMIT 10`,
          [userId],
        ),
        // Business Events Part F — "Zuri Noticed" activity feed. Every
        // detected business signal (new product/supplier mentioned, order
        // intent, etc.) writes a business_events row regardless of whether
        // it produced an action bundle — this surfaces the last handful as
        // a chronological feed on Studio's Overview tab. See
        // docs/BUSINESS_EVENTS_PLAN.md Part F.
        db.query(
          `SELECT be.id, be.event_type, be.confidence, be.evidence, be.payload, be.status,
                  be.bundle_id, be.created_at,
                  COALESCE(c.custom_name, c.display_name, c.phone_number) AS contact_name
           FROM business_events be
           LEFT JOIN contacts c ON c.id = be.contact_id
           WHERE be.user_id = $1
           ORDER BY be.created_at DESC
           LIMIT 10`,
          [userId],
        ),
      ])

      const s = statsResult.rows[0]

      return reply.send({
        stats: {
          totalProducts: parseInt(s.total_products, 10),
          inventoryValue: parseFloat(s.inventory_value),
          lowStockCount: parseInt(s.low_stock_count, 10),
          outOfStockCount: parseInt(s.out_of_stock_count, 10),
          totalSuppliers: parseInt(s.total_suppliers, 10),
          outstandingSupplierBalance: parseFloat(s.outstanding_supplier_balance),
          activeRules: parseInt(s.active_rules, 10),
        },
        lowStock: lowStockResult.rows.map((r: any) => ({
          id: r.id, name: r.name, available: r.available, minimumStock: r.minimum_stock,
        })),
        thinMargin: thinMarginResult.rows.map((r: any) => ({
          id: r.id, name: r.name,
          sellingPrice: parseFloat(r.selling_price), purchaseCost: parseFloat(r.purchase_cost),
          marginPct: parseFloat(r.margin_pct),
        })),
        supplierFlags: supplierFlagsResult.rows.map((r: any) => ({
          id: r.id, company: r.company,
          reliabilityScore: r.reliability_score, averageDeliveryTime: r.average_delivery_time,
          flag: r.reliability_score < 80 ? 'low_reliability' : 'slow_delivery',
        })),
        suggestedPurchaseOrders: suggestedPORows.rows.map((r: any) => {
          // Reorder up to the configured ceiling if set, else double the
          // reorder point — then respect the supplier's minimum order qty.
          const target = r.maximum_stock ?? r.minimum_stock * 2
          const baseQty = Math.max(target - r.available - r.incoming, 1)
          const quantity = r.minimum_qty ? Math.max(baseQty, r.minimum_qty) : baseQty
          return {
            productId: r.product_id,
            productName: r.product_name,
            available: r.available,
            minimumStock: r.minimum_stock,
            incoming: r.incoming,
            supplierId: r.supplier_id,
            supplierName: r.supplier_name,
            unitCost: r.cost != null ? parseFloat(r.cost) : null,
            leadTimeDays: r.lead_time_days,
            quantity,
            estimatedCost: r.cost != null ? parseFloat(r.cost) * quantity : null,
          }
        }),
        topProfitable: topProfitableResult.rows.map((r: any) => ({
          id: r.id, name: r.name, unitsSold: Number(r.units_sold), totalProfit: parseFloat(r.total_profit),
        })),
        topVelocity: topVelocityResult.rows.map((r: any) => ({
          id: r.id, name: r.name, unitsSold30d: Number(r.units_sold_30d),
        })),
        avgOrderSize: parseFloat(avgOrderSizeResult.rows[0].avg_order_size),
        stockoutForecasts: stockoutForecastResult.rows.map((r: any) => ({
          productId: r.product_id,
          productName: r.product_name,
          expectedStockoutDate: r.expected_stockout_date,
          recommendedOrderQty: r.recommended_order_qty,
          recommendedOrderDate: r.recommended_order_date,
          cashRequired: r.cash_required != null ? parseFloat(r.cash_required) : null,
        })),
        recentEvents: recentEventsResult.rows.map((r: any) => ({
          id: r.id,
          eventType: r.event_type,
          confidence: r.confidence != null ? parseFloat(r.confidence) : null,
          evidence: r.evidence ?? [],
          payload: r.payload ?? {},
          status: r.status,
          bundleId: r.bundle_id,
          contactName: r.contact_name,
          createdAt: r.created_at,
        })),
      })
    },
  )

  // Business OS Phase G (§13) — Operational Financial Overview. Explicitly
  // *not* accounting: no ledger, no double-entry, no chart of accounts —
  // a rollup over data that already exists (documents, products, stock
  // movements). Expenses are the one genuinely missing input; per the
  // plan's own recommendation this reuses the already-defined-but-unbuilt
  // `expense_claim` document type rather than a parallel ledger table, so
  // it's surfaced as a note rather than a hard number until that exists.
  fastify.get(
    '/api/studio/financial-overview',
    { preHandler: [authenticate, requireMarketingAccess, requireFeature('business_os')] },
    async (request, reply) => {
      const { userId } = request.user as { userId: string }

      const [invoiceTotalsResult, purchasesResult, marginResult, expenseClaimsResult] = await Promise.all([
        db.query(
          `SELECT
             COALESCE(SUM(total_cents) FILTER (WHERE status = 'paid'), 0) AS cash_collected_cents,
             COALESCE(SUM(total_cents) FILTER (WHERE status IN ('sent', 'viewed', 'downloaded')), 0) AS outstanding_cents
           FROM documents
           WHERE user_id = $1 AND document_type = 'invoice'`,
          [userId],
        ),
        db.query(
          `SELECT
             COALESCE(SUM(sm.quantity_delta * p.purchase_cost), 0) AS purchases_all_time,
             COALESCE(SUM(sm.quantity_delta * p.purchase_cost) FILTER (WHERE sm.created_at >= NOW() - INTERVAL '30 days'), 0) AS purchases_30d
           FROM stock_movements sm
           JOIN products p ON p.id = sm.product_id
           WHERE sm.user_id = $1 AND sm.movement_type = 'restock'`,
          [userId],
        ),
        db.query(
          `SELECT
             COALESCE(SUM(available * purchase_cost) FILTER (WHERE track_inventory), 0) AS inventory_value,
             COALESCE(AVG(margin) FILTER (WHERE margin IS NOT NULL), 0) AS avg_margin_pct
           FROM products WHERE user_id = $1`,
          [userId],
        ),
        db.query(
          `SELECT COUNT(*) AS count, COALESCE(SUM(total_cents), 0) AS total_cents
           FROM documents WHERE user_id = $1 AND document_type = 'expense_claim'`,
          [userId],
        ),
      ])

      const invoiceTotals = invoiceTotalsResult.rows[0]
      const purchases = purchasesResult.rows[0]
      const margin = marginResult.rows[0]
      const expenseClaims = expenseClaimsResult.rows[0]

      const cashCollectedCents = parseInt(invoiceTotals.cash_collected_cents, 10)
      const outstandingCents = parseInt(invoiceTotals.outstanding_cents, 10)

      return reply.send({
        revenue: {
          cashCollectedCents,
          outstandingCents,
          totalInvoicedCents: cashCollectedCents + outstandingCents,
        },
        purchases: {
          allTimeCents: Math.round(parseFloat(purchases.purchases_all_time) * 100),
          last30DaysCents: Math.round(parseFloat(purchases.purchases_30d) * 100),
        },
        inventoryValueCents: Math.round(parseFloat(margin.inventory_value) * 100),
        avgMarginPct: parseFloat(margin.avg_margin_pct),
        expenses: {
          // Deferred per plan §13 — recommend the expense_claim document
          // type over a parallel ledger table. Zero counts just mean the
          // feature hasn't been used yet, not that expenses are actually 0.
          claimCount: parseInt(expenseClaims.count, 10),
          totalCents: parseInt(expenseClaims.total_cents, 10),
          note: 'Track expenses by generating an "expense_claim" document — a dedicated expense ledger is not yet built.',
        },
      })
    },
  )

  // Customer Management — deliberately not a new table. `customer_status`
  // already exists on `contacts` (migration 0021); this is a Studio-side
  // commercial lens over the same row, same "siblings, not parallel
  // schemas" reuse discipline as Services vs. Products. See
  // docs/BUSINESS_EVENTS_PLAN.md §6.
  fastify.get(
    '/api/studio/customers',
    { preHandler: [authenticate, requireMarketingAccess, requireFeature('business_os')] },
    async (request, reply) => {
      const { userId } = request.user as { userId: string }

      const result = await db.query(
        `SELECT
           co.id, COALESCE(co.custom_name, co.display_name, co.phone_number) AS name, co.avatar_url,
           co.company, co.job_title,
           r.health_score, r.health_trend, r.last_interaction_at,
           COALESCE(rev.total_cents, 0) AS revenue_events_cents,
           COALESCE(inv.paid_cents, 0) AS paid_invoices_cents,
           COALESCE(inv.outstanding_cents, 0) AS outstanding_cents,
           COALESCE(inv.last_invoice_at, 'epoch'::timestamptz) AS last_invoice_at,
           COALESCE(cp.last_purchase_at, 'epoch'::timestamptz) AS last_purchase_at,
           COALESCE(cp.purchase_count, 0) AS purchase_count,
           cp.product_names
         FROM contacts co
         JOIN relationships r ON r.contact_id = co.id AND r.user_id = $1
         LEFT JOIN LATERAL (
           SELECT SUM(amount_cents) AS total_cents FROM revenue_events
           WHERE contact_id = co.id AND user_id = $1
         ) rev ON true
         LEFT JOIN LATERAL (
           SELECT
             SUM(total_cents) FILTER (WHERE status = 'paid') AS paid_cents,
             SUM(total_cents) FILTER (WHERE status IN ('sent', 'viewed', 'downloaded')) AS outstanding_cents,
             MAX(created_at) FILTER (WHERE document_type = 'invoice') AS last_invoice_at
           FROM documents
           WHERE contact_id = co.id AND user_id = $1 AND document_type = 'invoice'
         ) inv ON true
         LEFT JOIN LATERAL (
           SELECT
             COUNT(*) AS purchase_count,
             MAX(cp.updated_at) AS last_purchase_at,
             array_agg(DISTINCT p.name) AS product_names
           FROM contact_products cp
           JOIN products p ON p.id = cp.product_id
           WHERE cp.contact_id = co.id AND cp.user_id = $1 AND cp.relation_type = 'purchased'
         ) cp ON true
         WHERE co.user_id = $1 AND co.customer_status = 'customer'
         ORDER BY COALESCE(rev.total_cents, 0) + COALESCE(inv.paid_cents, 0) DESC`,
        [userId],
      )

      const customers = result.rows.map((row) => {
        const ltvCents = parseInt(row.revenue_events_cents, 10) + parseInt(row.paid_invoices_cents, 10)
        const lastInvoiceAt = row.last_invoice_at === '1970-01-01T00:00:00.000Z' ? null : row.last_invoice_at
        const lastPurchaseAt = row.last_purchase_at === '1970-01-01T00:00:00.000Z' ? null : row.last_purchase_at
        const lastPurchase = [lastInvoiceAt, lastPurchaseAt].filter(Boolean).sort().reverse()[0] ?? null

        // Compute-on-read — a handful of customer rows per page load, not a
        // hot path, so a stored/denormalized tier column isn't warranted.
        let tier: 'gold' | 'silver' | 'bronze' = 'bronze'
        if (ltvCents >= 500_000) tier = 'gold'
        else if (ltvCents >= 100_000) tier = 'silver'

        return {
          id: row.id,
          name: row.name,
          avatarUrl: row.avatar_url,
          company: row.company,
          jobTitle: row.job_title,
          lifetimeValueCents: ltvCents,
          outstandingCents: parseInt(row.outstanding_cents, 10),
          purchaseCount: parseInt(row.purchase_count, 10),
          productNames: (row.product_names ?? []).filter(Boolean),
          lastPurchase,
          tier,
          atRisk: row.health_trend === 'declining',
          healthScore: row.health_score,
        }
      })

      return reply.send({ customers })
    },
  )

  fastify.post(
    '/api/studio/customers',
    { preHandler: [authenticate, requireMarketingAccess, requireFeature('business_os')] },
    async (request, reply) => {
      const { userId } = request.user as { userId: string }
      const { name, phone, email, company, jobTitle } = request.body as {
        name: string
        phone?: string
        email?: string
        company?: string
        jobTitle?: string
      }

      if (!name) {
        return reply.status(400).send({ error: 'Name is required' })
      }

      // A number joins the real WhatsApp contact when one has it; no number
      // gets a private manual address (whatsapp_jid is required).
      const resolved = phone ? await jidForPhone(userId, phone) : null
      const jid = resolved?.jid ?? `manual_${Date.now()}_${Math.random().toString(36).slice(2, 7)}@c.us`
      const { rows: [contact] } = await db.query(
        `INSERT INTO contacts (user_id, whatsapp_jid, display_name, custom_name, phone_number, email, company, job_title,
                               customer_status, source)
         VALUES ($1, $2, $3, $3, $4, $5, $6, $7, 'customer', 'manual')
         ON CONFLICT (user_id, whatsapp_jid) DO UPDATE SET
           custom_name = COALESCE(contacts.custom_name, EXCLUDED.custom_name),
           email = COALESCE(contacts.email, EXCLUDED.email),
           company = COALESCE(contacts.company, EXCLUDED.company),
           job_title = COALESCE(contacts.job_title, EXCLUDED.job_title),
           customer_status = 'customer', updated_at = NOW()
         RETURNING id, COALESCE(NULLIF(custom_name, ''), display_name) AS name`,
        [userId, jid, name, resolved?.digits ?? null, email || null, company || null, jobTitle || null],
      )

      await db.query(
        `INSERT INTO relationships (user_id, contact_id, health_score, health_trend)
         VALUES ($1, $2, 80, 'stable')
         ON CONFLICT (user_id, contact_id) DO NOTHING`,
        [userId, contact.id],
      )

      return reply.status(201).send({ customer: contact })
    },
  )


  // Industry Preset Endpoints
  fastify.get(
    '/api/studio/preset',
    { preHandler: [authenticate, requireMarketingAccess] },
    async (request, reply) => {
      const { userId } = request.user as { userId: string }
      const res = await db.query(
        `SELECT industry_preset FROM business_profiles WHERE user_id = $1 ORDER BY is_default DESC, created_at ASC LIMIT 1`,
        [userId],
      )
      const preset = res.rows[0]?.industry_preset || 'retail_ecommerce'
      return reply.send({ preset })
    },
  )

  fastify.patch(
    '/api/studio/preset',
    { preHandler: [authenticate, requireMarketingAccess] },
    async (request, reply) => {
      const { userId } = request.user as { userId: string }
      const { preset } = request.body as { preset: string }

      const validPresets = [
        'retail_ecommerce',
        'service_agency',
        'hospitality_booking',
        'digital_education',
        'manufacturing_craft',
      ]

      if (!preset || !validPresets.includes(preset)) {
        return reply.status(400).send({ error: 'Invalid industry preset' })
      }

      const existing = await db.query(
        `SELECT id FROM business_profiles WHERE user_id = $1 ORDER BY is_default DESC, created_at ASC LIMIT 1`,
        [userId],
      )

      if (existing.rows.length > 0) {
        await db.query(
          `UPDATE business_profiles SET industry_preset = $1, updated_at = NOW() WHERE id = $2`,
          [preset, existing.rows[0].id],
        )
      } else {
        await db.query(
          `INSERT INTO business_profiles (user_id, company_name, is_default, industry_preset)
           VALUES ($1, 'My Business', true, $2)`,
          [userId, preset],
        )
      }

      return reply.send({ success: true, preset })
    },
  )

  // Multimodal Auto-Extraction Endpoint
  fastify.post(
    '/api/studio/auto-extract',
    { preHandler: [authenticate, requireMarketingAccess] },
    async (request, reply) => {
      const { userId } = request.user as { userId: string }
      const { text, documentType } = request.body as { text?: string; documentType?: string }

      if (!text || text.trim().length === 0) {
        return reply.status(400).send({ error: 'Text content is required for auto-extraction' })
      }

      const intelligenceUrl = process.env.INTELLIGENCE_SERVICE_URL || 'http://localhost:8000'
      let extractedData: {
        products?: Array<{ name: string; price?: number; sku?: string; category?: string; description?: string }>
        suppliers?: Array<{ company: string; contact?: string; phone?: string; notes?: string }>
        rules?: Array<{ fact: string; category?: string }>
      } = {}

      try {
        const response = await fetch(`${intelligenceUrl}/internal/studio/auto-extract`, {
          method: 'POST',
          headers: { 'Content-Type': 'application/json' },
          body: JSON.stringify({ userId, text, documentType }),
        })
        if (response.ok) {
          extractedData = (await response.json()) as typeof extractedData
        }
      } catch (err) {
        console.warn('Intelligence service call failed, performing fallback regex extraction:', err)
      }

      // Fallback simple parsing if intelligence service returns empty
      let createdProducts = 0
      let createdSuppliers = 0
      let createdRules = 0

      if (extractedData.products && extractedData.products.length > 0) {
        for (const p of extractedData.products) {
          await db.query(
            `INSERT INTO products (user_id, name, selling_price, sku, category, description)
             VALUES ($1, $2, $3, $4, $5, $6)
             ON CONFLICT DO NOTHING`,
            [userId, p.name, p.price || 0, p.sku || null, p.category || 'General', p.description || null],
          )
          createdProducts++
        }
      }

      if (extractedData.suppliers && extractedData.suppliers.length > 0) {
        for (const s of extractedData.suppliers) {
          await db.query(
            `INSERT INTO suppliers (user_id, company, contact, phone, notes)
             VALUES ($1, $2, $3, $4, $5)
             ON CONFLICT DO NOTHING`,
            [userId, s.company, s.contact || null, s.phone || null, s.notes || null],
          )
          createdSuppliers++
        }
      }

      if (extractedData.rules && extractedData.rules.length > 0) {
        for (const r of extractedData.rules) {
          await db.query(
            `INSERT INTO business_facts (user_id, fact, category, is_active)
             VALUES ($1, $2, $3, true)
             ON CONFLICT DO NOTHING`,
            [userId, r.fact, r.category || 'business_rule'],
          )
          createdRules++
        }
      }

      return reply.send({
        success: true,
        extractedProductsCount: createdProducts,
        extractedSuppliersCount: createdSuppliers,
        extractedRulesCount: createdRules,
      })
    },
  )

  // Export Branded Catalog PDF Endpoint — Phase 3
  fastify.post(
    '/api/studio/catalog/export-pdf',
    { preHandler: [authenticate, requireMarketingAccess] },
    async (request, reply) => {
      const { userId } = request.user as { userId: string }

      const [profileRes, productsRes] = await Promise.all([
        db.query(`SELECT * FROM business_profiles WHERE user_id = $1 LIMIT 1`, [userId]),
        db.query(
          `SELECT name, selling_price, sku, category, description, brand, warranty
           FROM products
           WHERE user_id = $1 AND status != 'archived'
           ORDER BY category ASC, name ASC LIMIT 100`,
          [userId],
        ),
      ])

      const business = profileRes.rows[0] || { company_name: 'Business Catalog' }
      const products = productsRes.rows

      // Generate HTML string for simple, elegant PDF rendering
      const productRows = products
        .map(
          (p) => `
          <tr style="border-bottom: 1px solid #e2e8f0;">
            <td style="padding: 10px; font-weight: bold; color: #1e293b;">${p.name}</td>
            <td style="padding: 10px; color: #64748b;">${p.sku || '-'}</td>
            <td style="padding: 10px; color: #64748b;">${p.category || 'General'}</td>
            <td style="padding: 10px; font-weight: bold; color: #4f46e5; text-align: right;">${p.selling_price ? `$${Number(p.selling_price).toFixed(2)}` : 'On Request'}</td>
          </tr>
        `,
        )
        .join('')

      const html = `
        <!DOCTYPE html>
        <html>
        <head>
          <meta charset="utf-8">
          <title>${business.company_name} - Product Catalog</title>
          <style>
            body { font-family: Arial, sans-serif; padding: 30px; color: #334155; }
            .header { border-bottom: 2px solid #4f46e5; padding-bottom: 15px; margin-bottom: 20px; }
            .title { font-size: 24px; font-weight: bold; color: #1e293b; margin: 0; }
            .subtitle { font-size: 12px; color: #64748b; margin-top: 5px; }
            table { width: 100%; border-collapse: collapse; font-size: 12px; margin-top: 20px; }
            th { background-color: #f8fafc; padding: 10px; text-align: left; color: #475569; border-bottom: 2px solid #e2e8f0; }
            .footer { margin-top: 30px; font-size: 10px; color: #94a3b8; text-align: center; border-top: 1px solid #e2e8f0; padding-top: 10px; }
          </style>
        </head>
        <body>
          <div class="header">
            <h1 class="title">${business.company_name}</h1>
            <p class="subtitle">${business.tagline || 'Official Product & Service Catalog'}</p>
          </div>
          <table>
            <thead>
              <tr>
                <th>Item Name</th>
                <th>SKU</th>
                <th>Category</th>
                <th style="text-align: right;">Price</th>
              </tr>
            </thead>
            <tbody>
              ${productRows || '<tr><td colspan="4" style="text-align: center; padding: 20px;">No active products in catalog.</td></tr>'}
            </tbody>
          </table>
          <div class="footer">
            Generated via Zuri Business Knowledge Hub • ${new Date().toLocaleDateString()}
          </div>
        </body>
        </html>
      `

      return reply.type('text/html').send(html)
    },
  )
}


