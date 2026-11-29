package app.zuri.android.feature.documents

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Gavel
import androidx.compose.material.icons.rounded.Receipt
import androidx.compose.material.icons.rounded.RequestQuote
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.zuri.android.core.ui.theme.Zuri
import app.zuri.android.domain.documents.DocGroup
import app.zuri.android.domain.documents.DocStatus
import app.zuri.android.domain.documents.DocType
import app.zuri.android.domain.documents.Document
import app.zuri.android.domain.documents.DocumentMath
import app.zuri.android.domain.documents.LineItem
import java.text.NumberFormat
import java.util.Locale
import kotlinx.coroutines.launch

/** "K 1,250.00": documents always show two decimals, as they print. */
fun docMoney(cents: Long, currency: String = "ZMW"): String {
    val f = NumberFormat.getNumberInstance(Locale.US).apply { minimumFractionDigits = 2; maximumFractionDigits = 2 }
    val sym = when (currency.uppercase()) { "ZMW", "ZMK" -> "K "; "USD" -> "$"; else -> currency.uppercase() + " " }
    return (if (cents < 0) "−" else "") + sym + f.format(kotlin.math.abs(cents) / 100.0)
}

fun docMoneyShort(cents: Long, currency: String = "ZMW"): String {
    val v = cents / 100.0
    val sym = when (currency.uppercase()) { "ZMW", "ZMK" -> "K "; "USD" -> "$"; else -> currency.uppercase() + " " }
    return sym + when { v >= 1_000_000 -> "%.1fM".format(v / 1e6); v >= 10_000 -> "%.1fk".format(v / 1e3); else -> NumberFormat.getNumberInstance(Locale.US).apply { maximumFractionDigits = 0 }.format(v) }
}

fun qty(q: Double): String = if (q % 1.0 == 0.0) q.toLong().toString() else "%.2f".format(q).trimEnd('0').trimEnd('.')

fun shortDay(iso: String?): String? {
    if (iso.isNullOrBlank()) return null
    val fmt = java.time.format.DateTimeFormatter.ofPattern("d MMM yyyy", Locale.getDefault())
    return runCatching { java.time.LocalDate.parse(iso.take(10)).format(fmt) }.getOrNull() ?: iso.take(10)
}

@Composable
internal fun typeColor(t: DocType): Color {
    val u = Zuri.universe
    return when (t.group) { DocGroup.QUOTES -> u.ion; DocGroup.INVOICES -> u.star; DocGroup.RECEIPTS -> u.aurora; DocGroup.AGREEMENTS -> u.nebula; DocGroup.OTHER -> u.inkSoft }
}

internal fun typeIcon(t: DocType): ImageVector = when (t.group) {
    DocGroup.QUOTES -> Icons.Rounded.RequestQuote; DocGroup.INVOICES -> Icons.AutoMirrored.Rounded.ReceiptLong
    DocGroup.RECEIPTS -> Icons.Rounded.Receipt; DocGroup.AGREEMENTS -> Icons.Rounded.Gavel; DocGroup.OTHER -> Icons.Rounded.Description
}

@Composable
internal fun statusColor(s: DocStatus): Color {
    val u = Zuri.universe
    return when (s) {
        DocStatus.DRAFT -> u.inkMuted; DocStatus.GENERATED, DocStatus.DOWNLOADED -> u.ion; DocStatus.SENT -> u.nebula; DocStatus.VIEWED -> u.star
        DocStatus.ACCEPTED, DocStatus.PAID -> u.aurora; DocStatus.REJECTED, DocStatus.EXPIRED -> u.ember; DocStatus.ARCHIVED -> u.inkMuted
    }
}

/**
 * The document as paper: always a white sheet (it's what the client sees), drawn from the same
 * figures the server computes. Drag it and it tilts in 3D, then springs back.
 */
@Composable
internal fun PaperPreview(doc: Document, modifier: Modifier = Modifier, items: List<LineItem> = doc.items) {
    val tiltX = remember { Animatable(0f) }
    val tiltY = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val totals = DocumentMath.compute(items)
    val ink = Color(0xFF111827)
    val soft = Color(0xFF6B7280)
    val accent = typeColor(doc.type)
    Box(
        modifier
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragEnd = { scope.launch { tiltX.animateTo(0f, spring(0.45f)) }; scope.launch { tiltY.animateTo(0f, spring(0.45f)) } },
                    onDragCancel = { scope.launch { tiltX.snapTo(0f) }; scope.launch { tiltY.snapTo(0f) } },
                ) { _, d ->
                    scope.launch { tiltY.snapTo((tiltY.value + d.x / 12f).coerceIn(-18f, 18f)) }
                    scope.launch { tiltX.snapTo((tiltX.value - d.y / 12f).coerceIn(-14f, 14f)) }
                }
            }
            .graphicsLayer { rotationX = tiltX.value; rotationY = tiltY.value; cameraDistance = 18 * density }
            .shadow(24.dp, RoundedCornerShape(14.dp), ambientColor = accent, spotColor = accent)
            .background(Color.White, RoundedCornerShape(14.dp))
            .padding(18.dp),
    ) {
        Column {
            Box(Modifier.fillMaxWidth().height(5.dp).background(Brush.horizontalGradient(listOf(accent, accent.copy(alpha = 0.3f))), RoundedCornerShape(3.dp)))
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    Text(doc.type.label.uppercase(), color = ink, fontWeight = FontWeight.Black, fontSize = 18.sp, letterSpacing = 1.sp)
                    doc.number?.let { Text(it, color = soft, fontFamily = FontFamily.Monospace, fontSize = 12.sp) }
                }
                Column(horizontalAlignment = Alignment.End) {
                    shortDay(doc.createdAt)?.let { Text(it, color = soft, fontSize = 11.sp) }
                    (doc.dueDate ?: doc.validUntil)?.let { Text((if (doc.dueDate != null) "Due " else "Valid until ") + shortDay(it), color = soft, fontSize = 11.sp) }
                }
            }
            Spacer(Modifier.height(12.dp))
            Text("BILL TO", color = soft, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
            Text(doc.clientName ?: "—", color = ink, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            doc.manualContact?.company?.let { Text(it, color = soft, fontSize = 12.sp) }
            if (doc.title.isNotBlank()) Text(doc.title, color = ink, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
            if (items.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                Row { Text("ITEM", Modifier.weight(1f), color = soft, fontSize = 10.sp, fontWeight = FontWeight.Bold); Text("QTY", Modifier.width(40.dp), color = soft, fontSize = 10.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.End); Text("AMOUNT", Modifier.width(96.dp), color = soft, fontSize = 10.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.End) }
                HorizontalDivider(color = Color(0xFFE5E7EB), modifier = Modifier.padding(vertical = 4.dp))
                items.forEachIndexed { i, it ->
                    Row(Modifier.padding(vertical = 3.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text(it.description.ifBlank { "—" }, color = ink, fontSize = 12.sp)
                            Text(docMoney(it.unitPriceCents, doc.currency) + (it.discountPct?.takeIf { d -> d > 0 }?.let { d -> " · −${qty(d)}%" } ?: "") + (it.taxPct?.takeIf { t -> t > 0 }?.let { t -> " · tax ${qty(t)}%" } ?: ""), color = soft, fontSize = 10.sp)
                        }
                        Text(qty(it.quantity), Modifier.width(40.dp), color = ink, fontSize = 12.sp, textAlign = TextAlign.End)
                        Text(docMoney(totals.lines.getOrElse(i) { 0 }, doc.currency), Modifier.width(96.dp), color = ink, fontSize = 12.sp, textAlign = TextAlign.End)
                    }
                }
                HorizontalDivider(color = Color(0xFFE5E7EB), modifier = Modifier.padding(vertical = 6.dp))
                PaperTotal("Subtotal", totals.subtotalCents, doc.currency, soft)
                if (totals.discountCents > 0) PaperTotal("Discount", -totals.discountCents, doc.currency, soft)
                if (totals.taxCents > 0) PaperTotal("Tax", totals.taxCents, doc.currency, soft)
                Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("TOTAL", color = ink, fontWeight = FontWeight.Black, fontSize = 13.sp, modifier = Modifier.weight(1f))
                    Text(docMoney(totals.totalCents, doc.currency), color = accent.copy(alpha = 1f).let { if (it.luminance() > 0.6f) ink else it }, fontWeight = FontWeight.Black, fontSize = 18.sp)
                }
            }
            doc.sections.take(3).forEach { s ->
                Text(s.heading, color = ink, fontWeight = FontWeight.Bold, fontSize = 12.sp, modifier = Modifier.padding(top = 10.dp))
                Text(s.body, color = soft, fontSize = 11.sp, maxLines = 4)
            }
            doc.notes?.let { Text(it, color = soft, fontSize = 11.sp, modifier = Modifier.padding(top = 10.dp), maxLines = 3) }
        }
    }
}

@Composable
private fun PaperTotal(label: String, cents: Long, currency: String, color: Color) {
    Row(Modifier.fillMaxWidth()) {
        Text(label, color = color, fontSize = 12.sp, modifier = Modifier.weight(1f))
        Text(docMoney(cents, currency), color = color, fontSize = 12.sp)
    }
}

private fun Color.luminance(): Float = 0.2126f * red + 0.7152f * green + 0.0722f * blue

/** Loading / not connected / failed, then the content. */
@Composable
internal fun <T> DocsState(ui: DocsUi<T>, onRetry: () -> Unit, content: @Composable (T) -> Unit) {
    when (ui) {
        DocsUi.Loading -> Box(Modifier.fillMaxWidth().padding(top = 60.dp), contentAlignment = Alignment.Center) { app.zuri.android.core.ui.universe.LoadingOrb(androidx.compose.ui.res.stringResource(R.string.docs_loading)) }
        DocsUi.NotConnected -> app.zuri.android.core.ui.components.EmptyState(Icons.Rounded.Description, androidx.compose.ui.res.stringResource(R.string.docs_connect_t), androidx.compose.ui.res.stringResource(R.string.docs_connect_b))
        is DocsUi.Failed -> Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            app.zuri.android.core.ui.components.EmptyState(Icons.Rounded.Description, androidx.compose.ui.res.stringResource(R.string.docs_failed_t), ui.message)
            androidx.compose.material3.TextButton(onClick = onRetry) { Text(androidx.compose.ui.res.stringResource(R.string.docs_retry)) }
        }
        is DocsUi.Ready -> content(ui.value)
    }
}

@Composable
internal fun Pill(text: String, color: Color) = app.zuri.android.core.ui.universe.UChip(text, color)

@Composable
internal fun SectionTitle(text: String) {
    Text(text.uppercase(), style = MaterialTheme.typography.labelMedium, color = Zuri.universe.inkMuted, letterSpacing = 1.4.sp,
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 6.dp))
}
