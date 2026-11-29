package app.zuri.android.imports

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import app.zuri.android.core.ui.theme.ZuriTheme
import app.zuri.android.core.ui.universe.SpaceBackground
import app.zuri.android.feature.studio.ImportRoute
import dagger.hilt.android.AndroidEntryPoint

/**
 * "Import into Zuri": an AI's answer (text, or a .json/.csv file) shared from Claude, ChatGPT,
 * Gemini or DeepSeek opens straight into the import preview. Nothing is saved until the owner taps Import.
 */
@AndroidEntryPoint
class ImportShareActivity : ComponentActivity() {
    @javax.inject.Inject lateinit var chatImporter: app.zuri.android.domain.capture.ChatExportImporter

    override fun onCreate(savedInstanceState: Bundle?) {
        // Turn the share into the import screen's prefill before its view model reads the extras.
        val uri = stream()
        val fileName = uri?.let(::name)
        val text = intent.getStringExtra(Intent.EXTRA_TEXT)?.takeIf { uri == null } ?: uri?.let { u ->
            intent.putExtra("prefillName", fileName)
            if (fileName?.endsWith(".zip", true) == true || contentResolver.getType(u)?.contains("zip") == true) zipText(u) else readText(u)
        }
        intent.putExtra("prefill", text.orEmpty())
        super.onCreate(savedInstanceState)
        // A WhatsApp "Export chat": bring its history into the chat, not a business import.
        val export = text?.takeIf { app.zuri.android.domain.capture.ChatExport.looksLikeExport(it) }?.let { app.zuri.android.domain.capture.ChatExport.parse(it, fileName) }
        setContent {
            ZuriTheme(darkTheme = true) {
                SpaceBackground {
                    if (export != null) ChatExportScreen(export, chatImporter, onOpenZuri = {
                        startActivity(Intent(this@ImportShareActivity, app.zuri.android.MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); finish()
                    }, onDone = { finish() })
                    else ImportRoute(onBack = { finish() })
                }
            }
        }
    }

    private fun readText(u: Uri): String? = runCatching { contentResolver.openInputStream(u)?.use { it.readBytes() }?.takeIf { it.size < 20_000_000 }?.toString(Charsets.UTF_8) }.getOrNull()

    /** WhatsApp exports with media come as a zip: the chat is the one .txt inside. */
    private fun zipText(u: Uri): String? = runCatching {
        contentResolver.openInputStream(u)?.use { input ->
            java.util.zip.ZipInputStream(input).use { z ->
                generateSequence { z.nextEntry }.firstOrNull { it.name.endsWith(".txt", true) && !it.name.contains("..") }?.let { z.readBytes().toString(Charsets.UTF_8) }
            }
        }
    }.getOrNull()

    @Suppress("DEPRECATION")
    private fun stream(): Uri? = if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java) else intent.getParcelableExtra(Intent.EXTRA_STREAM)

    private fun name(uri: Uri): String? = runCatching {
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
    }.getOrNull()
}
