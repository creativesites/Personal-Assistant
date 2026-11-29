/**
 * Match a person mentioned by name (and optionally phone/email) to one of the
 * owner's contacts. Used by Teach Zuri and the MeetingMind handoff.
 */
import { db } from './db'

export const CONTACT_NAME = `COALESCE(NULLIF(co.custom_name, ''), NULLIF(co.display_name, ''), '+' || co.phone_number)`

export type ContactMatch = { contactId: string | null; candidates: Array<{ contactId: string; name: string }> }

function digits(s: string): string {
  return s.replace(/\D/g, '')
}

export async function matchContact(
  ownerId: string,
  who: { name?: string | null; phone?: string | null; email?: string | null },
): Promise<ContactMatch> {
  // A phone number or email is decisive.
  const phone = who.phone ? digits(who.phone) : ''
  if (phone.length >= 9) {
    const { rows } = await db.query<{ id: string }>(
      `SELECT co.id FROM contacts co WHERE co.user_id = $1 AND NOT co.is_group AND co.merged_into_id IS NULL
         AND right(regexp_replace(co.phone_number, '\\D', '', 'g'), 9) = right($2, 9) LIMIT 2`,
      [ownerId, phone])
    if (rows.length === 1) return { contactId: rows[0].id, candidates: [] }
  }
  if (who.email) {
    const { rows } = await db.query<{ id: string }>(
      `SELECT co.id FROM contacts co WHERE co.user_id = $1 AND NOT co.is_group AND co.merged_into_id IS NULL
         AND lower(co.email) = lower($2) LIMIT 2`,
      [ownerId, who.email.trim()])
    if (rows.length === 1) return { contactId: rows[0].id, candidates: [] }
  }
  const name = who.name?.trim()
  if (!name) return { contactId: null, candidates: [] }
  const { rows } = await db.query<{ id: string; name: string; exact: boolean }>(
    `SELECT co.id, ${CONTACT_NAME} AS name, (lower(${CONTACT_NAME}) = lower($2)) AS exact
     FROM contacts co LEFT JOIN conversations cv ON cv.contact_id = co.id
     WHERE co.user_id = $1 AND NOT co.is_group AND co.merged_into_id IS NULL
       AND (lower(${CONTACT_NAME}) = lower($2) OR ${CONTACT_NAME} ILIKE $2 || ' %' OR ${CONTACT_NAME} ILIKE '% ' || $2
            OR ${CONTACT_NAME} ILIKE $2 || '%')
     GROUP BY co.id
     ORDER BY bool_or(lower(${CONTACT_NAME}) = lower($2)) DESC, max(cv.last_message_at) DESC NULLS LAST LIMIT 5`,
    [ownerId, name])
  const exact = rows.filter((r) => r.exact)
  if (exact.length === 1) return { contactId: exact[0].id, candidates: [] }
  if (rows.length === 1) return { contactId: rows[0].id, candidates: [] }
  return { contactId: null, candidates: rows.map((r) => ({ contactId: r.id, name: r.name })) }
}

/**
 * The WhatsApp address to store for a phone number typed by hand: the
 * existing contact's address when one already has this number (so a manual
 * client and the real WhatsApp chat are the same contact), otherwise the
 * modern `<digits>@s.whatsapp.net` form. A local Zambian number (0XXXXXXXXX)
 * gets the 260 country code.
 */
export async function jidForPhone(ownerId: string, raw: string): Promise<{ jid: string; digits: string } | null> {
  let d = digits(raw)
  if (!raw.trim().startsWith('+') && d.length === 10 && d.startsWith('0')) d = `260${d.slice(1)}`
  if (d.length < 9) return null
  const { rows } = await db.query<{ whatsapp_jid: string }>(
    `SELECT co.whatsapp_jid FROM contacts co
     WHERE co.user_id = $1 AND NOT co.is_group AND co.merged_into_id IS NULL
       AND (co.whatsapp_jid = $2 || '@s.whatsapp.net'
            OR right(regexp_replace(co.phone_number, '\\D', '', 'g'), 9) = right($2, 9))
     ORDER BY (co.whatsapp_jid LIKE '%@s.whatsapp.net') DESC, co.last_message_at DESC NULLS LAST LIMIT 1`,
    [ownerId, d])
  return { jid: rows[0]?.whatsapp_jid ?? `${d}@s.whatsapp.net`, digits: d }
}
