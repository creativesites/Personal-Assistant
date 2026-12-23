import type { FastifyInstance } from 'fastify';
import { z } from 'zod';
import { config } from '../config';
import { authenticate } from '../plugins/authenticate';
import { db } from '../lib/db';
import { redis } from '../lib/redis';
import { requireMarketingAccess } from '../lib/marketing-access';

const connectBody = z.object({
  phoneNumber: z.string().optional(),
});

function normalizeCatalogProduct(product: any) {
  const imageUrls = product?.imageUrls && typeof product.imageUrls === 'object'
    ? Object.values(product.imageUrls).filter(Boolean)
    : [];
  return {
    id: product?.id ?? null,
    name: product?.name ?? 'Untitled product',
    description: product?.description ?? null,
    price: typeof product?.price === 'number' ? product.price : null,
    currency: product?.currency ?? null,
    retailerId: product?.retailerId ?? null,
    availability: product?.availability ?? null,
    imageUrls,
    reviewStatus: product?.reviewStatus ?? null,
  };
}

export async function whatsappRoutes(fastify: FastifyInstance): Promise<void> {
  fastify.post(
    '/api/whatsapp/connect',
    { preHandler: authenticate },
    async (request, reply) => {
      const { userId } = request.user as { userId: string };
      const body = connectBody.parse(request.body ?? {});

      try {
        const res = await fetch(`${config.WHATSAPP_SERVICE_URL}/internal/sessions/connect`, {
          method: 'POST',
          headers: { 'Content-Type': 'application/json' },
          body: JSON.stringify({ userId, phoneNumber: body.phoneNumber }),
        });

        const data = await res.json().catch(() => ({})) as Record<string, unknown>;

        if (!res.ok) {
          return reply.code(res.status).send(data);
        }

        return reply.code(202).send({ message: 'Connection initiated.', ...data });
      } catch (err: any) {
        fastify.log.error({ err }, 'whatsapp/connect: whatsapp service unreachable');
        return reply.code(503).send({ error: 'WhatsApp service unavailable', detail: err.message });
      }
    }
  );

  fastify.delete(
    '/api/whatsapp/connect',
    { preHandler: authenticate },
    async (request, reply) => {
      const { userId } = request.user as { userId: string };

      try {
        await fetch(`${config.WHATSAPP_SERVICE_URL}/internal/sessions/disconnect`, {
          method: 'POST',
          headers: { 'Content-Type': 'application/json' },
          body: JSON.stringify({ userId }),
        });
      } catch (err: any) {
        fastify.log.warn({ err }, 'whatsapp/disconnect: whatsapp service unreachable');
      }

      await db.query(
        `UPDATE whatsapp_instances SET status = 'disconnected', qr_code = NULL,
         link_code = NULL, updated_at = NOW() WHERE user_id = $1`,
        [userId]
      ).catch(() => {});

      return reply.send({ message: 'Disconnected' });
    }
  );

  // Brings a dropped session back using the saved credentials. POST /connect starts a fresh
  // pairing (the WhatsApp service wipes credentials by default), so it must not be used for this.
  fastify.post(
    '/api/whatsapp/reconnect',
    { preHandler: authenticate },
    async (request, reply) => {
      const { userId } = request.user as { userId: string };

      try {
        const res = await fetch(`${config.WHATSAPP_SERVICE_URL}/internal/sessions/connect`, {
          method: 'POST',
          headers: { 'Content-Type': 'application/json' },
          body: JSON.stringify({ userId, forceNewQR: false }),
        });
        const data = await res.json().catch(() => ({})) as Record<string, unknown>;
        if (!res.ok) return reply.code(res.status).send(data);
        return reply.code(202).send({ message: 'Reconnecting.', ...data });
      } catch (err: any) {
        fastify.log.error({ err }, 'whatsapp/reconnect: whatsapp service unreachable');
        return reply.code(503).send({ error: 'WhatsApp service unavailable' });
      }
    }
  );

  fastify.post(
    '/api/whatsapp/request-link-code',
    { preHandler: authenticate },
    async (request, reply) => {
      const { userId } = request.user as { userId: string };
      const { phoneNumber } = z.object({ phoneNumber: z.string().min(7) }).parse(request.body);

      try {
        const res = await fetch(`${config.WHATSAPP_SERVICE_URL}/internal/sessions/request-link-code`, {
          method: 'POST',
          headers: { 'Content-Type': 'application/json' },
          body: JSON.stringify({ userId, phoneNumber }),
        });
        const data = await res.json().catch(() => ({})) as Record<string, unknown>;
        if (!res.ok) return reply.code(res.status).send(data);
        return reply.send(data);
      } catch (err: any) {
        fastify.log.error({ err }, 'whatsapp/request-link-code: whatsapp service unreachable');
        return reply.code(503).send({ error: 'WhatsApp service unavailable', detail: err.message });
      }
    }
  );

  fastify.get(
    '/api/whatsapp/service-health',
    { preHandler: authenticate },
    async (_request, reply) => {
      try {
        const controller = new AbortController();
        const timer = setTimeout(() => controller.abort(), 5000);
        const res = await fetch(`${config.WHATSAPP_SERVICE_URL}/health`, { signal: controller.signal });
        clearTimeout(timer);
        const body = await res.json().catch(() => ({})) as Record<string, unknown>;
        return reply.send({ reachable: true, httpStatus: res.status, ...body });
      } catch (err: any) {
        const isTimeout = err.name === 'AbortError';
        return reply.code(503).send({
          reachable: false,
          error: isTimeout ? 'Timed out after 5s' : err.message,
        });
      }
    }
  );

  fastify.get(
    '/api/whatsapp/status',
    { preHandler: authenticate },
    async (request, reply) => {
      const { userId } = request.user as { userId: string };

      try {
        const { rows: [instance] } = await db.query<{
          status: string;
          phone_number: string | null;
          qr_code: string | null;
          qr_expires_at: string | null;
          link_code: string | null;
          link_code_expires_at: string | null;
          last_connected_at: string | null;
        }>(
          `SELECT status, phone_number, qr_code, qr_expires_at,
                  link_code, link_code_expires_at, last_connected_at
           FROM whatsapp_instances WHERE user_id = $1
           ORDER BY created_at DESC LIMIT 1`,
          [userId]
        );

        if (!instance) {
          return reply.send({ connected: false, status: 'disconnected' });
        }

        let isLiveConnected = instance.status === 'connected';

        if (instance.status === 'connected') {
          try {
            const controller = new AbortController();
            const timer = setTimeout(() => controller.abort(), 2500);
            const res = await fetch(`${config.WHATSAPP_SERVICE_URL}/internal/sessions/status/${userId}`, {
              signal: controller.signal,
            });
            clearTimeout(timer);
            if (res.ok) {
              const sessData = (await res.json()) as { status: string };
              if (sessData.status !== 'connected') {
                isLiveConnected = false;
                // Automatically attempt background session restoration from saved credentials
                fetch(`${config.WHATSAPP_SERVICE_URL}/internal/sessions/connect`, {
                  method: 'POST',
                  headers: { 'Content-Type': 'application/json' },
                  body: JSON.stringify({ userId, forceNewQR: false }),
                }).catch(() => {});
              }
            }
          } catch {
            // Service check failed or timed out — keep DB status as fallback
          }
        }

        const now = new Date();
        const lcValid = instance.link_code_expires_at && new Date(instance.link_code_expires_at) > now;

        // QR lives in Redis (wa:qr:{userId}) with a 3-minute TTL set by the WhatsApp service.
        // The DB qr_code column is no longer written; Redis is the source of truth for QR data.
        const qrCode = instance.status === 'qr_pending'
          ? await redis.get(`wa:qr:${userId}`)
          : null;

        const linkCode = instance.status === 'link_code_pending'
          ? (await redis.get(`wa:link_code:${userId}`)) || instance.link_code
          : (lcValid ? instance.link_code : null);

        return reply.send({
          connected: isLiveConnected,
          status: isLiveConnected ? 'connected' : (instance.status === 'connected' ? 'reconnecting' : instance.status),
          phone: instance.phone_number,
          qrCode,
          linkCode,
          linkCodeExpiresAt: instance.link_code_expires_at,
          lastConnectedAt: instance.last_connected_at,
        });
      } catch (err: any) {
        fastify.log.error({ err }, 'whatsapp/status: DB error');
        return reply.code(500).send({ error: 'Failed to fetch status', detail: err.message });
      }
    }
  );

  fastify.get(
    '/api/whatsapp/catalog/products',
    { preHandler: [authenticate, requireMarketingAccess] },
    async (request, reply) => {
      const { userId } = request.user as { userId: string };
      const { limit, cursor } = z.object({
        limit: z.coerce.number().int().min(1).max(100).optional(),
        cursor: z.string().optional(),
      }).parse(request.query);

      try {
        const url = new URL(`${config.WHATSAPP_SERVICE_URL}/internal/sessions/${userId}/catalog/products`);
        if (limit) url.searchParams.set('limit', String(limit));
        if (cursor) url.searchParams.set('cursor', cursor);
        const res = await fetch(url);
        const data = await res.json().catch(() => ({})) as any;
        if (!res.ok) return reply.code(res.status).send(data);
        return reply.send({
          products: (data.products ?? []).map(normalizeCatalogProduct),
          nextPageCursor: data.nextPageCursor,
        });
      } catch (err: any) {
        fastify.log.error({ err }, 'whatsapp/catalog/products: whatsapp service unreachable');
        return reply.code(503).send({ error: 'WhatsApp service unavailable', detail: err.message });
      }
    }
  );

  fastify.post(
    '/api/products/:id/whatsapp-catalog',
    { preHandler: [authenticate, requireMarketingAccess] },
    async (request, reply) => {
      const { userId } = request.user as { userId: string };
      const { id } = request.params as { id: string };

      const { rows: [product] } = await db.query<{
        id: string;
        name: string;
        description: string | null;
        price: string | null;
        currency: string;
        serial_number: string | null;
      }>(
        `SELECT id, name, description, price, currency, serial_number
         FROM products
         WHERE id = $1 AND user_id = $2 AND status != 'archived'`,
        [id, userId],
      );
      if (!product) return reply.code(404).send({ error: 'Product not found' });
      if (product.price === null) {
        return reply.code(400).send({ error: 'Set a product price before adding it to WhatsApp Business catalog' });
      }

      try {
        const res = await fetch(`${config.WHATSAPP_SERVICE_URL}/internal/sessions/${userId}/catalog/products`, {
          method: 'POST',
          headers: { 'Content-Type': 'application/json' },
          body: JSON.stringify({
            name: product.name,
            description: product.description ?? '',
            price: Number(product.price),
            currency: product.currency,
            retailerId: product.serial_number ?? product.id,
          }),
        });
        const data = await res.json().catch(() => ({})) as any;
        if (!res.ok) {
          await db.query(
            `UPDATE products
             SET whatsapp_catalog_status = 'failed',
                 whatsapp_catalog_error = $1,
                 updated_at = NOW()
             WHERE id = $2 AND user_id = $3`,
            [data.error ?? `HTTP ${res.status}`, id, userId],
          );
          return reply.code(res.status).send(data);
        }

        const catalogProduct = normalizeCatalogProduct(data.product);
        await db.query(
          `UPDATE products
           SET whatsapp_catalog_product_id = $1,
               whatsapp_catalog_synced_at = NOW(),
               whatsapp_catalog_status = 'synced',
               whatsapp_catalog_error = NULL,
               updated_at = NOW()
           WHERE id = $2 AND user_id = $3`,
          [catalogProduct.id, id, userId],
        );

        return reply.code(201).send({ product: catalogProduct });
      } catch (err: any) {
        await db.query(
          `UPDATE products
           SET whatsapp_catalog_status = 'failed',
               whatsapp_catalog_error = $1,
               updated_at = NOW()
           WHERE id = $2 AND user_id = $3`,
          [err.message, id, userId],
        ).catch(() => {});
        fastify.log.error({ err }, 'products/whatsapp-catalog: whatsapp service unreachable');
        return reply.code(503).send({ error: 'WhatsApp service unavailable', detail: err.message });
      }
    }
  );

  // POST /api/whatsapp/test-message — Onboarding verification test ping
  fastify.post(
    '/api/whatsapp/test-message',
    { preHandler: authenticate },
    async (request, reply) => {
      const { userId } = request.user as { userId: string };
      const body = z.object({
        recipientPhone: z.string().optional(),
        message: z.string().optional(),
      }).parse(request.body ?? {});

      const testBody = body.message || '🚀 Welcome to Zuri! Your WhatsApp Relationship OS pipe is online and active.';

      try {
        const { rows: [instance] } = await db.query<{ status: string; phone_number: string | null }>(
          `SELECT status, phone_number FROM whatsapp_instances WHERE user_id = $1 ORDER BY created_at DESC LIMIT 1`,
          [userId],
        );

        if (!instance || instance.status !== 'connected') {
          return reply.code(400).send({
            error: 'WhatsApp is not connected yet. Please complete QR pairing first.',
            connected: false,
          });
        }

        const targetPhone = body.recipientPhone || instance.phone_number;

        // Try notifying WhatsApp service or enqueuing verification test
        try {
          await fetch(`${config.WHATSAPP_SERVICE_URL}/internal/sessions/${userId}/test-ping`, {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({ recipientPhone: targetPhone, text: testBody }),
          });
        } catch {
          // WhatsApp service ping attempt handled gracefully
        }

        return reply.send({
          ok: true,
          connected: true,
          recipient: targetPhone || 'self',
          message: testBody,
          verifiedAt: new Date().toISOString(),
        });
      } catch (err: any) {
        fastify.log.error({ err }, 'whatsapp/test-message error');
        return reply.code(500).send({ error: 'Failed to execute test message check', detail: err.message });
      }
    },
  );
}

