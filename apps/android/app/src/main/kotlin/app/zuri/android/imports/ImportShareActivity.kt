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
    override fun onCreate(savedInstanceState: Bundle?) {
        // Turn the share into the import screen's prefill before its view model reads the extras.
        val text = intent.getStringExtra(Intent.EXTRA_TEXT) ?: stream()?.let { uri ->
            intent.putExtra("prefillName", name(uri))
            runCatching { contentResolver.openInputStream(uri)?.use { it.readBytes() }?.takeIf { it.size < 5_000_000 }?.toString(Charsets.UTF_8) }.getOrNull()
        }
        intent.putExtra("prefill", text.orEmpty())
        super.onCreate(savedInstanceState)
        setContent { ZuriTheme(darkTheme = true) { SpaceBackground { ImportRoute(onBack = { finish() }) } } }
    }

    @Suppress("DEPRECATION")
    private fun stream(): Uri? = if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java) else intent.getParcelableExtra(Intent.EXTRA_STREAM)

    private fun name(uri: Uri): String? = runCatching {
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
    }.getOrNull()
}
