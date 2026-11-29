package app.zuri.android.feature.documents

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.zuri.android.core.ui.components.DetailTopBar
import app.zuri.android.core.ui.theme.Zuri
import app.zuri.android.core.ui.universe.LoadingOrb
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The real PDF, exactly as the client receives it (rendered by the server from the web's templates),
 * drawn page by page with Android's PdfRenderer. Pinch to zoom; share hands the file to any app.
 */
@Composable
fun PdfRoute(onBack: () -> Unit, vm: PdfViewModel = hiltViewModel()) {
    val path by vm.path.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.load() }
    val ctx = LocalContext.current
    Column(Modifier.fillMaxSize()) {
        Box {
            DetailTopBar(stringResource(R.string.docs_pdf), onBack)
            path?.getOrNull()?.let { p ->
                IconButton(onClick = {
                    val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".media", File(p))
                    ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("application/pdf").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), null))
                }, modifier = Modifier.align(Alignment.CenterEnd).padding(end = 8.dp)) { Icon(Icons.Rounded.Share, stringResource(R.string.docs_share_pdf), tint = Zuri.universe.ink) }
            }
        }
        when (val r = path) {
            null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { LoadingOrb(stringResource(R.string.docs_preparing_pdf)) }
            else -> r.fold(
                onSuccess = { Pages(it) },
                onFailure = { Text(it.message ?: "", color = Zuri.universe.ember, modifier = Modifier.padding(20.dp)) },
            )
        }
    }
}

@Composable
private fun Pages(path: String) {
    val width = LocalContext.current.resources.displayMetrics.widthPixels
    val pages by produceState<List<Bitmap>?>(null, path) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                ParcelFileDescriptor.open(File(path), ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
                    PdfRenderer(fd).use { r ->
                        (0 until r.pageCount).map { i ->
                            r.openPage(i).use { page ->
                                val w = (width * 1.6f).toInt()
                                val h = (w.toFloat() * page.height / page.width).toInt()
                                Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { b ->
                                    b.eraseColor(android.graphics.Color.WHITE)
                                    page.render(b, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                }
                            }
                        }
                    }
                }
            }.getOrDefault(emptyList())
        }
    }
    var scale by remember { mutableFloatStateOf(1f) }
    val zoom = rememberTransformableState { z, _, _ -> scale = (scale * z).coerceIn(1f, 3.5f) }
    val list = pages
    if (list == null) { Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { LoadingOrb(null) }; return }
    LazyColumn(Modifier.fillMaxSize().transformable(zoom).graphicsLayer { scaleX = scale; scaleY = scale }) {
        items(list) { b ->
            Image(
                b.asImageBitmap(), null, contentScale = ContentScale.FillWidth,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp).shadow(16.dp, RoundedCornerShape(6.dp)).background(Color.White),
            )
        }
    }
}
