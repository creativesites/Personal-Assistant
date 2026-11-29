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

@HiltViewModel
class ImportViewModel @Inject constructor(saved: SavedStateHandle, private val importer: app.zuri.android.domain.imports.Importer) : ViewModel() {
    /** null = "everything in one file". */
    val kind = MutableStateFlow(saved.get<String>("kind")?.let { ImportKind.of(it) })
    val parsed = MutableStateFlow<Parsed?>(null)
    val plan = MutableStateFlow<Result<app.zuri.android.domain.imports.ImportPlan>?>(null)
    val working = MutableStateFlow(false)
    val done = MutableStateFlow<Result<app.zuri.android.domain.imports.ImportDone>?>(null)
    val note = MutableStateFlow<String?>(null)
    val history = MutableStateFlow<List<app.zuri.android.domain.imports.PastImport>>(emptyList())
    private var source: String? = null

    init {
        loadHistory()
        // Shared into Zuri from an AI app ("Import into Zuri"): straight to the preview.
        saved.get<String>("prefill")?.takeIf { it.isNotBlank() }?.let { read(it, saved.get<String>("prefillName") ?: "Shared from AI") }
    }

    /** Ready for the next file: keeps the kind, clears the rest. */
    fun reset() { parsed.value = null; plan.value = null; done.value = null; note.value = null; lastText = null }
    fun loadHistory() = viewModelScope.launch { history.value = importer.history() }

    /** Checks the file on the phone, then asks the server what it would create or fill (nothing is written). */
    private var lastText: String? = null

    /** Changing the kind re-reads what's already there (a shared answer isn't lost). */
    fun setKind(k: ImportKind?) { kind.value = k; plan.value = null; done.value = null; lastText?.let { read(it, source) } ?: run { parsed.value = null } }

    fun read(text: String, name: String? = null) = viewModelScope.launch {
        lastText = text
        source = name ?: "Pasted from AI"
        val p = ImportFormat.parse(text, kind.value)
        parsed.value = p; done.value = null; plan.value = null
        if (p.total > 0) { working.value = true; plan.value = importer.preview(p, source); working.value = false }
    }

    fun commit() = viewModelScope.launch {
        val p = parsed.value ?: return@launch
        working.value = true
        done.value = importer.commit(p, source)
        working.value = false
        loadHistory()
    }

    fun undo(id: String) = viewModelScope.launch {
        working.value = true
        note.value = importer.undo(id).fold({ it }, { it.message })
        working.value = false
        if (done.value?.getOrNull()?.id == id) { done.value = null; plan.value = null; parsed.value = null }
        loadHistory()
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
    val plan by vm.plan.collectAsStateWithLifecycle()
    val working by vm.working.collectAsStateWithLifecycle()
    val done by vm.done.collectAsStateWithLifecycle()
    val note by vm.note.collectAsStateWithLifecycle()
    val history by vm.history.collectAsStateWithLifecycle()
    val u = Zuri.universe
    val ctx = LocalContext.current
    val clip = LocalClipboardManager.current
    var paste by remember { mutableStateOf("") }
    var copied by remember { mutableStateOf(false) }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        uri ?: return@rememberLauncherForActivityResult
        val name = runCatching { ctx.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null } }.getOrNull()
        ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() }?.takeIf { it.size < 5_000_000 }?.let { vm.read(String(it, Charsets.UTF_8), name) }
    }
    Column(Modifier.fillMaxSize()) {
        DetailTopBar(stringResource(R.string.imp_title), onBack, subtitle = stringResource(R.string.imp_subtitle))
        Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState())) {
            Text(stringResource(R.string.imp_what), style = MaterialTheme.typography.labelLarge, color = u.inkMuted, modifier = Modifier.padding(start = 20.dp, top = 8.dp))
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(kind == null, { vm.setKind(null) }, { Text(stringResource(R.string.imp_everything)) })
                ImportKind.entries.forEach { k -> FilterChip(kind == k, { vm.setKind(k) }, { Text(k.label) }) }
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
            Text(stringResource(R.string.imp_make_with), style = MaterialTheme.typography.labelLarge, color = u.inkMuted, modifier = Modifier.padding(start = 20.dp, top = 6.dp))
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AI_APPS.forEach { app -> Pill(Icons.Rounded.AutoAwesome, app.name, true) { val p = ImportFormat.aiPrompt(kind); clip.setText(AnnotatedString(p)); openAi(ctx, app, p) } }
            }
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill(Icons.Rounded.ContentCopy, stringResource(if (copied) R.string.imp_prompt_copied else R.string.imp_copy_prompt)) { clip.setText(AnnotatedString(ImportFormat.aiPrompt(kind))); copied = true }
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
                    plan?.let { r ->
                        r.onSuccess { pl ->
                            Text(stringResource(R.string.imp_plan), style = MaterialTheme.typography.labelLarge, color = u.inkMuted, modifier = Modifier.padding(top = 8.dp))
                            p.rows.keys.forEach { k ->
                                val c = pl.count(k, "create"); val upd = pl.count(k, "update"); val e = pl.count(k, "error")
                                Text("${k.label}: " + listOfNotNull(c.takeIf { it > 0 }?.let { "$it new" }, upd.takeIf { it > 0 }?.let { "$it fill gaps in existing" }, e.takeIf { it > 0 }?.let { "$it can't import" }).joinToString(" · "),
                                    style = MaterialTheme.typography.bodySmall, color = u.ink)
                            }
                            pl.errors.take(6).forEach { e -> Text("✕ ${e.kind.label} row ${e.index + 1}: ${e.reason ?: ""}", style = MaterialTheme.typography.bodySmall, color = u.ember) }
                            Text(stringResource(R.string.imp_safe), style = MaterialTheme.typography.labelSmall, color = u.inkMuted, modifier = Modifier.padding(top = 4.dp))
                        }.onFailure { Text(it.message ?: "", color = u.ember, modifier = Modifier.padding(top = 6.dp)) }
                    }
                    when {
                        working -> LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 12.dp))
                        done != null -> done!!.fold(onSuccess = { d ->
                            Text(stringResource(R.string.imp_done2, d.created, d.updated), style = MaterialTheme.typography.titleMedium, color = u.aurora, modifier = Modifier.padding(top = 10.dp))
                            d.errors.take(6).forEach { Text("✕ $it", style = MaterialTheme.typography.bodySmall, color = u.ember) }
                            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                                Text(stringResource(R.string.imp_another), color = u.ion, style = MaterialTheme.typography.labelLarge, modifier = Modifier.tiltClickable { paste = ""; vm.reset() })
                                Text(stringResource(R.string.imp_undo), color = u.ember, style = MaterialTheme.typography.labelLarge, modifier = Modifier.tiltClickable { vm.undo(d.id) })
                            }
                        }, onFailure = { Text(it.message ?: "", color = u.ember, modifier = Modifier.padding(top = 10.dp)) })
                        else -> LaunchButton(stringResource(R.string.imp_go, plan?.getOrNull()?.willWrite ?: p.total), { vm.commit() }, Modifier.fillMaxWidth().padding(top = 10.dp),
                            enabled = p.total > 0 && plan?.getOrNull()?.willWrite != 0, height = 50.dp)
                    }
                }
            }
            note?.let { Text(it, color = u.inkSoft, modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp)) }
            if (history.isNotEmpty()) {
                Text(stringResource(R.string.imp_history), style = MaterialTheme.typography.labelLarge, color = u.inkMuted, modifier = Modifier.padding(start = 20.dp, top = 18.dp))
                history.take(10).forEach { h ->
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 3.dp).glass(RoundedCornerShape(16.dp)).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(h.source ?: "Import", style = MaterialTheme.typography.bodyMedium, color = u.ink)
                            Text(listOfNotNull(h.createdAt?.take(16)?.replace('T', ' '), h.summary.ifBlank { null }).joinToString(" · "), style = MaterialTheme.typography.labelSmall, color = u.inkMuted)
                        }
                        if (h.undone) UChip(stringResource(R.string.imp_undone), u.inkMuted)
                        else Text(stringResource(R.string.imp_undo_short), color = u.ember, style = MaterialTheme.typography.labelLarge, modifier = Modifier.tiltClickable { vm.undo(h.id) }.padding(6.dp))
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

private data class AiApp(val name: String, val pkg: String, val web: (String) -> String)

/** The AIs people use every day; each opens a new chat with the prompt where the app allows it. */
private val AI_APPS = listOf(
    AiApp("Claude", "com.anthropic.claude") { "https://claude.ai/new?q=" + Uri.encode(it) },
    AiApp("ChatGPT", "com.openai.chatgpt") { "https://chatgpt.com/?q=" + Uri.encode(it) },
    AiApp("Gemini", "com.google.android.apps.bard") { "https://gemini.google.com/app" },
    AiApp("DeepSeek", "com.deepseek.chat") { "https://chat.deepseek.com/" },
)

/**
 * Hands the prompt to the AI app as a share (a new chat with the text in it), or opens its website
 * with the prompt where supported. The prompt is on the clipboard too, for apps that ignore shares.
 */
private fun openAi(ctx: Context, app: AiApp, prompt: String) {
    val share = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, prompt).setPackage(app.pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    val opened = runCatching { ctx.startActivity(share) }.isSuccess
    if (!opened) runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(app.web(prompt))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    android.widget.Toast.makeText(ctx, "Prompt copied too: paste it if ${app.name} opens empty", android.widget.Toast.LENGTH_LONG).show()
}
