# Business Studio × Documents: one linked workspace (phone first)

The owner's request (2026-11-29):
- **Contact management while making a document:** add a client easily, and keep the addressee separate from the person the document is sent to.
- **An easy Send button** once a document is created.
- **Import anything into Business Studio** from a file the owner's everyday AI produces, with downloadable, shareable samples. The same feature should later work in other areas.
- **Business details:** set up the owner's companies (details, logo) and pick one when making an invoice, or create a new one on the spot.
- **Polish and link** Business Studio and Documents so the phone is better than the web dashboard.

The phone UI belongs to the Android session. The server pieces and their status are listed below.

## 1. Who it's for, and who gets it

**On the phone**
- **Bill to:** a picker at the top of the editor.
  - It searches contacts and recent addressees (`GET /api/documents/addressees`). It also offers "+ New client" (name, company, email, phone, address).
  - Saving fills `billTo`. "Save as a client" also creates or links a contact.
- **Linked to:** the contact whose timeline the document sits on. It defaults to the Bill-to contact when there is one. It can change (for example, billed to a company but linked to your contact there).
- **Send to:** chosen on the send sheet, not in the editor (see 2).

**Server**
- ✅ `structuredData.billTo {name, company?, email?, phone?, address?, contactId?}` drives the PDF's addressee. All 8 templates now show an address line.
- ✅ `POST /api/documents/:id/send {toContactId? | toPhone?}`. A `toPhone` must be in international format.
- 🔜 `GET /api/documents/addressees?q=`: recent distinct Bill-to and manual addressees, plus matching contacts, for the picker.
- 🔜 Fix: creating a contact from a phone number used the old `@c.us` address, so it never matched the real WhatsApp chat. It will now reuse the existing contact for that number, and otherwise store `@s.whatsapp.net`.

## 2. Send, always one tap away

**On the phone**
- After create or save, the document opens on a preview with a sticky action bar: **Send · Share PDF · Edit · More**.
- **The Send sheet:**
  - Recipient: the linked contact by default. "Someone else" lets you pick a contact or type a number.
  - Caption: prefilled and editable.
  - Option: send as WhatsApp from Zuri (server) or share the PDF with any app.
- **After sending:** the status becomes "Sent", the document's timeline gains a "Sent to X" entry, and a "Remind me if not paid in N days" chip appears.
- **The document list** shows a Send chip on drafts and generated documents, plus a status pill.

## 3. Business profiles: your companies

The server has been ready since Brand Profiles Phase 1.
- `GET/POST /api/business-profiles`, `PATCH/DELETE /api/business-profiles/:id` and `POST /api/business-profiles/:id/set-default`.
- `POST /api/business-profiles/:id/assets` uploads a logo or signature (multipart).
- Each profile numbers its own documents (INV-1, INV-2, …). Pin one with `businessProfileId` on create or patch.

**On the phone**
- **Settings or Studio → "Your businesses":** a list with logos and a default star. The editor shows the company, address, bank or mobile money details, tax number, and logo upload.
- **In the document editor:** a "From" chip showing the current company and logo. Tap it to switch, or "+ New business" to create one inline without leaving the invoice.

## 4. Import from your AI

The idea: ask ChatGPT, Gemini or Claude to "make me a Zuri import file of my products", then open that file in Zuri.

**Server** 🔜 (built next)
- `GET /api/import/kinds` lists each kind with:
  - a JSON schema;
  - a **sample file** (JSON and CSV);
  - a ready-to-paste **"prompt for your AI"** that makes the AI output the exact format.
- **Kinds at launch:** `products`, `services`, `customers` (contacts), `suppliers`, `business_profile` and `documents` (quotes and invoices with line items).
- **Formats:**
  - JSON: `{ "zuri_import": "<kind>", "version": 1, "items": [...] }`. This is the one AI tools get right most reliably.
  - CSV with a header row.
  - **Lenient parsing:** code fences, a leading explanation or trailing text from the AI are stripped. Field names match loosely ("Price", "unit_price", "price_zmw" all map to price).
- `POST /api/import/:kind/preview` takes the file text and returns each row as create, update (matched by name, SKU or phone) or error, with reasons. Nothing is written.
- `POST /api/import/:kind/commit` takes the preview's `token` and writes the rows. It returns counts. Every import is logged, and one import can be undone with `POST /api/import/:id/undo`.

**On the phone**
- **Studio → Import:**
  1. Pick a kind.
  2. Get the sample with **Download**, **Share**, or **Copy the AI prompt**.
  3. Pick a file, paste text, or share a file from another app into Zuri. That needs an intent filter for `application/json`, `text/csv` and `text/plain`.
  4. Preview the rows: green for new, blue for update, red for an error.
  5. Import, then undo if needed.
- **Reuse elsewhere:** the same component and API serve memory (facts and tasks), contacts and calendar later. Only the kind list grows.

## 5. Linking Studio and Documents

- **From a product or service:** "Quote this", which opens a new quotation with the item prefilled.
- **From a customer** (Studio → Customers): their documents, outstanding balance, and "New invoice for them". Bill to and Linked to are both set.
- **In the document editor**, line items are picked from the catalog with search. Prices, tax and units are filled. "Add as new product" saves a typed item to the catalog.
- **Documents:** a paid invoice updates the customer's lifetime value (already computed server-side from paid invoices). Converting quotation → invoice → receipt is one tap (`POST /api/documents/:id/convert`, already exists).
- **Business Feed** cards, such as "Payment posted" or "Quote not answered in 7 days", open the document.

## Build order

1. **Server, now:**
   - the addressee endpoint;
   - the contact-create fix;
   - the import framework with samples and AI prompts.
2. **Phone:**
   - the Bill to and Linked to pickers;
   - the preview and send bar, and the Send sheet;
   - the "From" business chip, with inline create.
3. **Phone:** the Import flow, starting with products, customers and business profile.
4. **Phone:** the Studio ↔ Documents links (Quote this, customer documents, catalog line items).
