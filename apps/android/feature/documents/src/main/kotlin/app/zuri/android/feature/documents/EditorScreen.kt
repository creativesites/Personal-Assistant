package app.zuri.android.feature.documents

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.zuri.android.core.ui.components.DetailTopBar
import app.zuri.android.core.ui.theme.Zuri
import app.zuri.android.core.ui.universe.LaunchButton
import app.zuri.android.core.ui.universe.LoadingOrb
import app.zuri.android.core.ui.universe.deepCard
import app.zuri.android.core.ui.universe.glass
import app.zuri.android.core.ui.universe.tiltClickable
import app.zuri.android.domain.documents.DocType
import app.zuri.android.domain.documents.DocumentMath
import app.zuri.android.domain.documents.LineItem
import app.zuri.android.domain.documents.ManualContact
import app.zuri.android.domain.documents.Section
import java.time.LocalDate

/** New document or a draft's edit (M11). Totals update as you type, by the same rules as the server. */
@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun EditorRoute(onBack: () -> Unit, onSaved: (String, Boolean) -> Unit, vm: EditorViewModel = hiltViewModel()) {
    val s by vm.state.collectAsStateWithLifecycle()
    val saved by vm.saved.collectAsStateWithLifecycle()
    LaunchedEffect(saved) { saved?.let { (id, send) -> onSaved(id, send) } }
    var newClient by remember { mutableStateOf(false) }
    var newCompany by remember { mutableStateOf(false) }
    val u = Zuri.universe
    var picking by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var catalogFor by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        DetailTopBar(stringResource(if (s.existingId == null) R.string.docs_new_t else R.string.docs_edit_t, s.type.label), onBack)
        if (s.loading) { LoadingOrb(stringResource(R.string.docs_loading)); return@Column }
        Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState())) {
            if (s.existingId == null) {
                SectionTitle(stringResource(R.string.docs_kind))
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    DocType.entries.forEach { t -> FilterChip(s.type == t, { vm.update { st -> st.copy(type = t, items = if (t.priced && st.items.isEmpty()) listOf(LineItem("", 1.0, 0, taxPct = st.defaultTax)) else st.items) } }, { Text(t.label) }) }
                }
            }

            // From: which of your companies this goes out as (logo, bank details, numbering).
            SectionTitle(stringResource(R.string.co_pick))
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                s.profiles.forEach { p -> FilterChip(s.profileId == p.id, { vm.update { it.copy(profileId = p.id, currency = p.currency ?: it.currency) } }, { Text(p.companyName ?: p.name) }) }
                FilterChip(false, { newCompany = true }, { Text(stringResource(R.string.co_add_inline)) })
            }

            SectionTitle(stringResource(R.string.docs_for))
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).glass(RoundedCornerShape(20.dp)).padding(12.dp)) {
                when {
                    s.contactId != null -> Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(s.contactName ?: s.people.firstOrNull { it.first == s.contactId }?.second ?: "—", style = MaterialTheme.typography.titleMedium, color = u.ink, modifier = Modifier.weight(1f))
                        Text(stringResource(R.string.docs_change), color = u.ion, modifier = Modifier.tiltClickable { vm.update { it.copy(contactId = null, contactName = null) }; picking = true })
                    }
                    s.manual != null -> {
                        val m = s.manual!!
                        Field(m.name, stringResource(R.string.docs_f_name)) { v -> vm.update { it.copy(manual = m.copy(name = v)) } }
                        Field(m.company.orEmpty(), stringResource(R.string.docs_f_company)) { v -> vm.update { it.copy(manual = m.copy(company = v)) } }
                        Field(m.phone.orEmpty(), stringResource(R.string.docs_f_phone)) { v -> vm.update { it.copy(manual = m.copy(phone = v)) } }
                        Field(m.email.orEmpty(), stringResource(R.string.docs_f_email)) { v -> vm.update { it.copy(manual = m.copy(email = v)) } }
                        Text(stringResource(R.string.docs_pick_person), color = u.ion, modifier = Modifier.tiltClickable { vm.update { it.copy(manual = null) }; picking = true }.padding(top = 6.dp))
                    }
                    else -> {
                        OutlinedTextField(query, { query = it; picking = true }, Modifier.fillMaxWidth(), placeholder = { Text(stringResource(R.string.docs_search_people)) }, singleLine = true, shape = RoundedCornerShape(14.dp))
                        s.people.filter { query.isBlank() || it.second.contains(query, true) }.take(6).forEach { p ->
                            Text(p.second, color = u.ink, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.fillMaxWidth().tiltClickable { vm.update { it.copy(contactId = p.first, contactName = p.second) }; query = "" }.padding(vertical = 10.dp))
                        }
                        Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            Text(stringResource(R.string.docs_new_client), color = u.aurora, style = MaterialTheme.typography.labelLarge, modifier = Modifier.tiltClickable { newClient = true }.padding(vertical = 6.dp))
                            Text(stringResource(R.string.docs_enter_manually), color = u.ion, style = MaterialTheme.typography.labelLarge, modifier = Modifier.tiltClickable { vm.update { it.copy(manual = ManualContact(query)) } }.padding(vertical = 6.dp))
                        }
                    }
                }
            }

            // Bill to: who the document is addressed to, when that isn't the person it's sent to.
            SectionTitle(stringResource(R.string.docs_bill_to))
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).glass(RoundedCornerShape(20.dp)).padding(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.docs_same_as_client), style = MaterialTheme.typography.titleSmall, color = u.ink)
                        Text(stringResource(R.string.docs_bill_to_s), style = MaterialTheme.typography.labelSmall, color = u.inkMuted)
                    }
                    androidx.compose.material3.Switch(s.billTo == null, { same -> vm.update { it.copy(billTo = if (same) null else app.zuri.android.domain.documents.BillTo("")) } })
                }
                s.billTo?.let { b ->
                    Field(b.name, stringResource(R.string.docs_f_name)) { v -> vm.update { it.copy(billTo = b.copy(name = v)) } }
                    Field(b.company.orEmpty(), stringResource(R.string.docs_f_company)) { v -> vm.update { it.copy(billTo = b.copy(company = v)) } }
                    Field(b.address.orEmpty(), stringResource(R.string.docs_f_address)) { v -> vm.update { it.copy(billTo = b.copy(address = v)) } }
                    Field(b.phone.orEmpty(), stringResource(R.string.docs_f_phone)) { v -> vm.update { it.copy(billTo = b.copy(phone = v)) } }
                    Field(b.email.orEmpty(), stringResource(R.string.docs_f_email)) { v -> vm.update { it.copy(billTo = b.copy(email = v)) } }
                    if (b.company.isNullOrBlank() && b.address.isNullOrBlank()) {
                        // Past addressees and contacts matching what's typed: one tap fills every field.
                        LaunchedEffect(b.name) { vm.searchAddressees(b.name) }
                        val found by vm.addressees.collectAsStateWithLifecycle()
                        if (found.isNotEmpty()) Text(stringResource(R.string.docs_or_pick), style = MaterialTheme.typography.labelSmall, color = u.inkMuted, modifier = Modifier.padding(top = 4.dp))
                        found.take(5).forEach { a ->
                            Column(Modifier.fillMaxWidth().padding(top = 4.dp).glass(RoundedCornerShape(14.dp)).tiltClickable { vm.update { it.copy(billTo = a) } }.padding(10.dp)) {
                                Text(a.name, style = MaterialTheme.typography.bodyMedium, color = u.ink)
                                listOfNotNull(a.company, a.address?.lines()?.firstOrNull(), a.phone).joinToString(" · ").takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = u.inkMuted) }
                            }
                        }
                    }
                }
            }

            SectionTitle(stringResource(R.string.docs_title_label))
            Field(s.title, stringResource(R.string.docs_f_title), Modifier.padding(horizontal = 16.dp)) { v -> vm.update { it.copy(title = v) } }

            if (s.type.priced) {
                SectionTitle(stringResource(R.string.docs_lines))
                val totals = DocumentMath.compute(s.items)
                s.items.forEachIndexed { i, item ->
                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).deepCard(RoundedCornerShape(20.dp)).padding(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Field(item.description, stringResource(R.string.docs_f_item), Modifier.weight(1f)) { v -> vm.update { it.copy(items = it.items.set(i, item.copy(description = v))) } }
                            IconButton(onClick = { vm.update { it.copy(items = it.items.filterIndexed { j, _ -> j != i }) } }) { Icon(Icons.Rounded.Close, stringResource(R.string.docs_remove), tint = u.inkMuted) }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Num(qty(item.quantity), stringResource(R.string.docs_f_qty), Modifier.weight(0.8f)) { v -> v.toDoubleOrNull()?.takeIf { it > 0 }?.let { q -> vm.update { it.copy(items = it.items.set(i, item.copy(quantity = q))) } } }
                            Num(if (item.unitPriceCents == 0L) "" else (item.unitPriceCents / 100.0).let { if (it % 1.0 == 0.0) it.toLong().toString() else it.toString() }, stringResource(R.string.docs_f_price), Modifier.weight(1.2f)) { v ->
                                vm.update { it.copy(items = it.items.set(i, item.copy(unitPriceCents = v.replace(",", "").toDoubleOrNull()?.let { p -> DocumentMath.jsRound(p * 100) } ?: 0))) }
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Num(item.discountPct?.let { qty(it) }.orEmpty(), stringResource(R.string.docs_f_discount), Modifier.weight(1f)) { v -> vm.update { it.copy(items = it.items.set(i, item.copy(discountPct = v.toDoubleOrNull()?.coerceIn(0.0, 100.0)))) } }
                            Num(item.taxPct?.let { qty(it) }.orEmpty(), stringResource(R.string.docs_f_tax), Modifier.weight(1f)) { v -> vm.update { it.copy(items = it.items.set(i, item.copy(taxPct = v.toDoubleOrNull()?.coerceIn(0.0, 100.0)))) } }
                        }
                        Text(stringResource(R.string.docs_line_total, docMoney(totals.lines.getOrElse(i) { 0 }, s.currency)), style = MaterialTheme.typography.labelLarge, color = u.ion, modifier = Modifier.align(Alignment.End).padding(top = 4.dp))
                    }
                }
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Chip(Icons.Rounded.Add, stringResource(R.string.docs_add_line)) { vm.update { it.copy(items = it.items + LineItem("", 1.0, 0, taxPct = it.defaultTax)) } }
                    if (s.catalog.isNotEmpty()) Chip(Icons.Rounded.Inventory2, stringResource(R.string.docs_from_catalog)) { catalogFor = true }
                }
            } else {
                SectionTitle(stringResource(R.string.docs_sections))
                s.sections.forEachIndexed { i, sec ->
                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).deepCard(RoundedCornerShape(20.dp)).padding(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Field(sec.heading, stringResource(R.string.docs_f_heading), Modifier.weight(1f)) { v -> vm.update { it.copy(sections = it.sections.set(i, sec.copy(heading = v))) } }
                            IconButton(onClick = { vm.update { it.copy(sections = it.sections.filterIndexed { j, _ -> j != i }) } }) { Icon(Icons.Rounded.Close, null, tint = u.inkMuted) }
                        }
                        OutlinedTextField(sec.body, { v -> vm.update { it.copy(sections = it.sections.set(i, sec.copy(body = v))) } }, Modifier.fillMaxWidth().height(120.dp), label = { Text(stringResource(R.string.docs_f_body)) }, shape = RoundedCornerShape(14.dp))
                    }
                }
                Chip(Icons.Rounded.Add, stringResource(R.string.docs_add_section), Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) { vm.update { it.copy(sections = it.sections + Section("", "")) } }
            }

            SectionTitle(stringResource(if (s.type == DocType.INVOICE) R.string.docs_due else R.string.docs_valid_until))
            val dateKey = s.type == DocType.INVOICE
            Field(if (dateKey) s.dueDate else s.validUntil, stringResource(R.string.docs_f_date), Modifier.padding(horizontal = 16.dp)) { v -> vm.update { if (dateKey) it.copy(dueDate = v) else it.copy(validUntil = v) } }
            Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(7L, 14L, 30L).forEach { days ->
                    val date = LocalDate.now().plusDays(days).toString()
                    FilterChip((if (dateKey) s.dueDate else s.validUntil) == date, { vm.update { if (dateKey) it.copy(dueDate = date) else it.copy(validUntil = date) } }, { Text(stringResource(R.string.docs_in_days, days)) })
                }
            }

            SectionTitle(stringResource(R.string.docs_notes_terms))
            OutlinedTextField(s.notes, { v -> vm.update { it.copy(notes = v) } }, Modifier.fillMaxWidth().padding(horizontal = 16.dp), label = { Text(stringResource(R.string.docs_f_notes)) }, shape = RoundedCornerShape(14.dp))
            OutlinedTextField(s.terms, { v -> vm.update { it.copy(terms = v) } }, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), label = { Text(stringResource(R.string.docs_f_terms)) }, shape = RoundedCornerShape(14.dp))

            if (s.templates.isNotEmpty()) {
                SectionTitle(stringResource(R.string.docs_template))
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TemplateCard(stringResource(R.string.docs_brand_default), s.templateId == null) { vm.update { it.copy(templateId = null) } }
                    s.templates.forEach { t -> TemplateCard(t.name, s.templateId == t.id) { vm.update { it.copy(templateId = t.id) } } }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
        // Sticky: the live total and Save.
        val totals = DocumentMath.compute(s.items)
        Column(Modifier.fillMaxWidth().padding(12.dp).deepCard(RoundedCornerShape(24.dp)).padding(14.dp)) {
            if (s.type.priced) Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.docs_total), style = MaterialTheme.typography.labelMedium, color = u.inkMuted)
                    if (totals.taxCents > 0 || totals.discountCents > 0) Text(
                        listOfNotNull(totals.discountCents.takeIf { it > 0 }?.let { "−" + docMoney(it, s.currency) }, totals.taxCents.takeIf { it > 0 }?.let { "tax " + docMoney(it, s.currency) }).joinToString(" · "),
                        style = MaterialTheme.typography.labelSmall, color = u.inkSoft,
                    )
                }
                Text(docMoney(totals.totalCents, s.currency), style = MaterialTheme.typography.headlineSmall, color = u.ink)
            }
            s.problem?.let { Text(it, color = u.ember, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp)) }
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                app.zuri.android.core.ui.universe.GhostButton(stringResource(R.string.docs_save_draft), { vm.save() }, Modifier.weight(1f))
                LaunchButton(stringResource(R.string.docs_save_send), { vm.save(andSend = true) }, Modifier.weight(1.3f), enabled = s.contactId != null, loading = s.saving, height = 50.dp)
            }
        }
    }
    if (newCompany) CompanySheet(app.zuri.android.domain.documents.CompanyProfile(), null, s.saving, { newCompany = false }) { c, logo -> vm.addCompany(c, logo) { ok -> if (ok) newCompany = false } }
    if (newClient) AddClientSheet(s.addingClient, { newClient = false }) { n, ph, em, co -> vm.addClient(n, ph, em, co) { ok -> if (ok) newClient = false } }
    if (catalogFor) ModalBottomSheet(onDismissRequest = { catalogFor = false }, containerColor = u.cardBottom) {
        var q by remember { mutableStateOf("") }
        Column(Modifier.padding(horizontal = 20.dp).verticalScroll(rememberScrollState())) {
            Text(stringResource(R.string.docs_from_catalog), style = MaterialTheme.typography.titleLarge, color = u.ink)
            OutlinedTextField(q, { q = it }, Modifier.fillMaxWidth().padding(vertical = 8.dp), placeholder = { Text(stringResource(R.string.docs_search_catalog)) }, singleLine = true, shape = RoundedCornerShape(14.dp))
            s.catalog.filter { q.isBlank() || it.name.contains(q, true) }.take(30).forEach { p ->
                Row(Modifier.fillMaxWidth().tiltClickable {
                    vm.update { st ->
                        val line = LineItem(p.name, 1.0, p.priceCents ?: 0, taxPct = st.defaultTax, productId = p.id)
                        st.copy(items = st.items.filter { it.description.isNotBlank() } + line)
                    }
                    catalogFor = false
                }.padding(vertical = 12.dp)) {
                    Text(p.name, style = MaterialTheme.typography.bodyLarge, color = u.ink, modifier = Modifier.weight(1f))
                    Text(docMoney(p.priceCents ?: 0, p.currency), style = MaterialTheme.typography.bodyMedium, color = u.inkSoft)
                }
            }
            Spacer(Modifier.height(28.dp))
        }
    }
}

private fun <T> List<T>.set(i: Int, v: T): List<T> = toMutableList().also { it[i] = v }

@Composable
private fun Field(value: String, label: String, modifier: Modifier = Modifier, onChange: (String) -> Unit) {
    OutlinedTextField(value, onChange, modifier.fillMaxWidth().padding(vertical = 3.dp), label = { Text(label) }, singleLine = true, shape = RoundedCornerShape(14.dp))
}

@Composable
private fun Num(value: String, label: String, modifier: Modifier = Modifier, onChange: (String) -> Unit) {
    var text by remember { mutableStateOf(value) }
    // Resync only when the number itself changed elsewhere, so typing "12." doesn't snap back to "12".
    if ((text.replace(",", "").toDoubleOrNull() ?: Double.NaN).let { it != (value.toDoubleOrNull() ?: Double.NaN) } && !(text.isBlank() && value.isBlank()) &&
        !(text.replace(",", "").toDoubleOrNull() == null && value.toDoubleOrNull() == null)) text = value
    OutlinedTextField(text, { v -> text = v.filter { it.isDigit() || it == '.' || it == ',' }; onChange(text) }, modifier.padding(vertical = 3.dp),
        label = { Text(label) }, singleLine = true, shape = RoundedCornerShape(14.dp), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
}

@Composable
private fun Chip(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val u = Zuri.universe
    Row(modifier.glass(RoundedCornerShape(16.dp)).tiltClickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = u.ion); Spacer(Modifier.width(6.dp)); Text(label, style = MaterialTheme.typography.labelLarge, color = u.ink)
    }
}

/** A template as a tiny page: the selected one lifts and glows. */
@Composable
private fun TemplateCard(name: String, on: Boolean, onClick: () -> Unit) {
    val u = Zuri.universe
    Column(
        Modifier.width(104.dp).then(if (on) Modifier.deepCard(RoundedCornerShape(16.dp)) else Modifier.glass(RoundedCornerShape(16.dp))).tiltClickable(onClick = onClick).padding(10.dp),
    ) {
        Column(Modifier.fillMaxWidth().height(64.dp).glass(RoundedCornerShape(8.dp)).padding(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            repeat(4) { i -> androidx.compose.foundation.layout.Box(Modifier.fillMaxWidth(if (i == 0) 0.6f else 1f - i * 0.15f).height(if (i == 0) 6.dp else 3.dp).glass(RoundedCornerShape(2.dp))) }
        }
        Text(name, style = MaterialTheme.typography.labelMedium, color = if (on) u.ion else u.inkSoft, maxLines = 1, modifier = Modifier.padding(top = 6.dp))
    }
}

/** A new client, saved to your customers and picked for this document. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AddClientSheet(busy: Boolean, onDismiss: () -> Unit, onAdd: (String, String?, String?, String?) -> Unit) {
    val u = Zuri.universe
    var name by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var company by remember { mutableStateOf("") }
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = u.cardBottom) {
        Column(Modifier.padding(horizontal = 20.dp).verticalScroll(rememberScrollState())) {
            Text(stringResource(R.string.docs_new_client_t), style = MaterialTheme.typography.titleLarge, color = u.ink)
            Text(stringResource(R.string.docs_new_client_s), style = MaterialTheme.typography.bodySmall, color = u.inkSoft)
            Field(name, stringResource(R.string.docs_f_name)) { name = it }
            Field(phone, stringResource(R.string.docs_f_phone_wa)) { phone = it }
            Field(email, stringResource(R.string.docs_f_email)) { email = it }
            Field(company, stringResource(R.string.docs_f_company)) { company = it }
            LaunchButton(stringResource(R.string.docs_add_client), { onAdd(name, phone, email, company) }, Modifier.fillMaxWidth().padding(top = 12.dp), enabled = name.isNotBlank(), loading = busy, height = 48.dp)
            Spacer(Modifier.height(28.dp))
        }
    }
}
