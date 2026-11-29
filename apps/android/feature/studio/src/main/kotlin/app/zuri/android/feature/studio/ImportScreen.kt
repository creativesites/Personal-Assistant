package app.zuri.android.feature.studio

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.zuri.android.core.ui.components.DetailTopBar
import app.zuri.android.core.ui.theme.Zuri
import app.zuri.android.core.ui.universe.LaunchButton
import app.zuri.android.core.ui.universe.UChip
import app.zuri.android.core.ui.universe.deepCard
import app.zuri.android.core.ui.universe.glass
import app.zuri.android.core.ui.universe.tiltClickable
import app.zuri.android.domain.business.BusinessStudio
import app.zuri.android.domain.business.DealStage
import app.zuri.android.domain.business.Loaded
import app.zuri.android.domain.imports.ImportFormat
import app.zuri.android.domain.imports.ImportKind
import app.zuri.android.domain.imports.Parsed
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.File
import javax.inject.Inject
import kotlin.math.roundToLong
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

data class ImportRun(val done: Int, val total: Int, val failed: List<String>, val finished: Boolean)

@HiltViewModel
class ImportViewModel @Inject constructor(saved: SavedStateHandle, private val studio: BusinessStudio) : ViewModel() {
    /** null = "everything in one file". */
    val kind = MutableStateFlow(saved.get<String>("kind")?.let { ImportKind.of(it) })
    val parsed = MutableStateFlow<Parsed?>(null)
    val run = MutableStateFlow<ImportRun?>(null)

    fun read(text: String) { parsed.value = ImportFormat.parse(text, kind.value); run.value = null }

    /** Creates every row through the same endpoints as the app's own forms, one at a time. */
    fun import() = viewModelScope.launch {
        val p = parsed.value ?: return@launch
        val total = p.total
        val failed = mutableListOf<String>()
        var done = 0
        run.value = ImportRun(0, total, emptyList(), false)
        // People for deals: match by name before adding someone new.
        val people = HashMap<String, String>()
        if (p.rows.containsKey(ImportKind.DEALS)) {
            (studio.customers() as? Loaded.Ok)?.value?.forEach { people[it.name.lowercase()] = it.id }
            (studio.leads() as? Loaded.Ok)?.value?.forEach { people.putIfAbsent(it.name.lowercase(), it.id) }
        }
        for ((k, rows) in p.rows) for (r in rows) {
            val label = r["name"] ?: r["company"] ?: r["title"] ?: "row"
            val ok = runCatching {
                when (k) {
                    ImportKind.CUSTOMERS -> studio.addClient(r["name"]!!, r["phone"], r["email"], r["company"]) != null
                    ImportKind.PRODUCTS -> studio.createProduct(
                        r["name"]!!, ImportFormat.number(r["price"])?.let { (it * 100).roundToLong() }, "ZMW", r["type"]?.lowercase()?.startsWith("serv") == true,
                        ImportFormat.number(r["stock"])?.toInt(), ImportFormat.number(r["reorder_at"])?.toInt(),
                        r["category"], ImportFormat.number(r["cost"])?.let { (it * 100).roundToLong() }, r["sku"],
                    )
                    ImportKind.SUPPLIERS -> studio.createSupplier(r["company"]!!, r["phone"], r["contact"], r["email"], r["payment_terms"])
                    ImportKind.DEALS -> {
                        val who = r["customer"]!!.trim()
                        val id = people[who.lowercase()] ?: studio.addClient(who, null, null, null)?.also { people[who.lowercase()] = it }
                        id != null && studio.createDeal(id, r["title"]!!, ImportFormat.number(r["value"])?.let { (it * 100).roundToLong() },
                            DealStage.entries.firstOrNull { s -> r["stage"]?.lowercase()?.let { it == s.wire || it == s.name.lowercase() } == true } ?: DealStage.DISCOVERY)
                    }
                    ImportKind.PROJECTS -> studio.createProject(r["title"]!!, null, r["due_date"]?.takeIf { Regex("\\d{4}-\\d{2}-\\d{2}").matches(it) })
                }
            }.getOrDefault(false)
            done++
            if (!ok) failed += "${k.label}: $label"
            run.value = ImportRun(done, total, failed.toList(), false)
        }
        run.value = ImportRun(done, total, failed.toList(), true)
    }
}

/** Writes a sample into the shareable cache folder and opens the share sheet. */
private fun shareSample(ctx: Context, name: String, mime: String, body: String) {
    val dir = File(ctx.cacheDir, "docs").apply { mkdirs() }
    val f = File(dir, name).apply { writeText(body) }
    val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".media", f)
    ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, uri).putExtra(Intent.EXTRA_SUBJECT, name)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), null))
}

/**
 * Import into Business Studio: pick what you're bringing in, grab the sample or the AI prompt,
 * then open the file your AI made (or paste it). Everything is checked and shown before it's saved.
 */
@Composable
fun ImportRoute(onBack: () -> Unit, vm: ImportViewModel = hiltViewModel()) {
    val kind by vm.kind.collectAsStateWithLifecycle()
    val parsed by vm.parsed.collectAsStateWithLifecycle()
    val run by vm.run.collectAsStateWithLifecycle()
    val u = Zuri.universe
    val ctx = LocalContext.current
    val clip = LocalClipboardManager.current
    var paste by remember { mutableStateOf("") }
    var copied by remember { mutableStateOf(false) }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        uri ?: return@rememberLauncherForActivityResult
        ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() }?.takeIf { it.size < 5_000_000 }?.let { vm.read(String(it, Charsets.UTF_8)) }
    }
    Column(Modifier.fillMaxSize()) {
        DetailTopBar(stringResource(R.string.imp_title), onBack, subtitle = stringResource(R.string.imp_subtitle))
        Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState())) {
            Text(stringResource(R.string.imp_what), style = MaterialTheme.typography.labelLarge, color = u.inkMuted, modifier = Modifier.padding(start = 20.dp, top = 8.dp))
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(kind == null, { vm.kind.value = null; vm.parsed.value = null }, { Text(stringResource(R.string.imp_everything)) })
                ImportKind.entries.forEach { k -> FilterChip(kind == k, { vm.kind.value = k; vm.parsed.value = null }, { Text(k.label) }) }
            }

            // Step 1: get the format.
            Step("1", stringResource(R.string.imp_step1))
            kind?.let { k ->
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).glass(RoundedCornerShape(20.dp)).padding(12.dp)) {
                    k.fields.forEach { f ->
                        Row(Modifier.padding(vertical = 2.dp)) {
                            Text(f.name, style = MaterialTheme.typography.labelLarge, color = if (f.required) u.ion else u.ink, modifier = Modifier.width(110.dp))
                            Text(f.description, style = MaterialTheme.typography.bodySmall, color = u.inkSoft, modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill(Icons.Rounded.AutoAwesome, stringResource(if (copied) R.string.imp_prompt_copied else R.string.imp_copy_prompt), true) { clip.setText(AnnotatedString(ImportFormat.aiPrompt(kind))); copied = true }
                Pill(Icons.Rounded.Share, stringResource(R.string.imp_sample_json)) {
                    shareSample(ctx, "zuri-${kind?.key ?: "business"}-sample.json", "application/json", kind?.let { ImportFormat.sampleJson(it) } ?: ImportFormat.sampleAll())
                }
                kind?.let { k -> Pill(Icons.Rounded.Description, stringResource(R.string.imp_sample_csv)) { shareSample(ctx, "zuri-${k.key}-sample.csv", "text/csv", ImportFormat.sampleCsv(k)) } }
            }
            Text(stringResource(R.string.imp_prompt_hint), style = MaterialTheme.typography.bodySmall, color = u.inkSoft, modifier = Modifier.padding(horizontal = 20.dp))

            // Step 2: bring it in.
            Step("2", stringResource(R.string.imp_step2))
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill(Icons.Rounded.FileOpen, stringResource(R.string.imp_open_file), true) { open.launch(arrayOf("application/json", "text/csv", "text/comma-separated-values", "text/plain", "application/octet-stream")) }
            }
            OutlinedTextField(paste, { paste = it }, Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(140.dp), placeholder = { Text(stringResource(R.string.imp_paste)) }, shape = RoundedCornerShape(16.dp))
            if (paste.isNotBlank()) Text(stringResource(R.string.imp_check), color = u.ion, style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp).tiltClickable { vm.read(paste) })

            // Step 3: check and import.
            parsed?.let { p ->
                Step("3", stringResource(R.string.imp_step3))
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).deepCard(RoundedCornerShape(24.dp)).padding(14.dp)) {
                    if (p.total == 0) Text(stringResource(R.string.imp_nothing), color = u.ember)
                    p.rows.forEach { (k, rows) ->
                        Row(verticalAlignment = Alignment.CenterVertically) { UChip("${rows.size}", u.ion); Spacer(Modifier.width(8.dp)); Text(k.label, style = MaterialTheme.typography.titleSmall, color = u.ink) }
                        rows.take(4).forEach { r -> Text("• " + (r["name"] ?: r["company"] ?: r["title"] ?: "") + (r["price"]?.let { " · K$it" } ?: r["value"]?.let { " · K$it" } ?: "") + (r["customer"]?.let { " · $it" } ?: ""), style = MaterialTheme.typography.bodySmall, color = u.inkSoft) }
                        if (rows.size > 4) Text(stringResource(R.string.imp_and_more, rows.size - 4), style = MaterialTheme.typography.labelSmall, color = u.inkMuted)
                        Spacer(Modifier.height(6.dp))
                    }
                    p.problems.take(6).forEach { Text("⚠ $it", style = MaterialTheme.typography.bodySmall, color = u.star) }
                    val r = run
                    when {
                        r == null -> LaunchButton(stringResource(R.string.imp_go, p.total), { vm.import() }, Modifier.fillMaxWidth().padding(top = 10.dp), enabled = p.total > 0, height = 50.dp)
                        !r.finished -> { LinearProgressIndicator({ r.done / r.total.coerceAtLeast(1).toFloat() }, Modifier.fillMaxWidth().padding(top = 12.dp)); Text(stringResource(R.string.imp_progress, r.done, r.total), color = u.inkSoft, modifier = Modifier.padding(top = 6.dp)) }
                        else -> {
                            Text(stringResource(R.string.imp_done, r.total - r.failed.size), style = MaterialTheme.typography.titleMedium, color = u.aurora, modifier = Modifier.padding(top = 10.dp))
                            r.failed.take(8).forEach { Text("✕ $it", style = MaterialTheme.typography.bodySmall, color = u.ember) }
                        }
                    }
                }
            }
            Spacer(Modifier.height(32.dp))
        }
    }
}

@Composable
private fun Step(n: String, title: String) {
    val u = Zuri.universe
    Row(Modifier.padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        UChip(n, u.ion); Spacer(Modifier.width(8.dp)); Text(title, style = MaterialTheme.typography.titleMedium, color = u.ink)
    }
}

@Composable
private fun Pill(icon: ImageVector, label: String, primary: Boolean = false, onClick: () -> Unit) {
    val u = Zuri.universe
    Row(
        (if (primary) Modifier.deepCard(RoundedCornerShape(16.dp)) else Modifier.glass(RoundedCornerShape(16.dp))).tiltClickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) { Icon(icon, null, tint = u.ion, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text(label, style = MaterialTheme.typography.labelLarge, color = u.ink) }
}
