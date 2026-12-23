package app.zuri.android.feature.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.text.format.DateUtils
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewModelScope
import app.zuri.android.core.ui.components.DetailTopBar
import app.zuri.android.core.ui.components.SectionHeader
import app.zuri.android.core.ui.components.StatusTag
import app.zuri.android.core.ui.components.Tone
import app.zuri.android.core.ui.components.ZuriCard
import app.zuri.android.core.ui.theme.Zuri
import app.zuri.android.core.ui.town.GhostButton
import app.zuri.android.core.ui.town.LaunchButton
import app.zuri.android.core.ui.town.LoadingOrb
import app.zuri.android.core.ui.town.deepCard
import app.zuri.android.core.ui.town.drawHouse
import app.zuri.android.core.ui.town.drawPip
import app.zuri.android.core.ui.town.glass
import app.zuri.android.core.ui.town.loop
import app.zuri.android.domain.cloud.CloudAccount
import app.zuri.android.domain.cloud.CloudAccountState
import app.zuri.android.domain.cloud.LinkState
import app.zuri.android.domain.cloud.WhatsAppLink
import app.zuri.android.domain.cloud.WhatsAppResult
import app.zuri.android.domain.cloud.WhatsAppStatus
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

@HiltViewModel
class WhatsAppViewModel @Inject constructor(private val link: WhatsAppLink, account: CloudAccount) : ViewModel() {
    data class Ui(val busy: Boolean = false, val problem: WhatsAppResult? = null)

    val account: StateFlow<CloudAccountState> = account.state
    val status: StateFlow<WhatsAppStatus?> = link.status
    val ui = MutableStateFlow(Ui())
    private val kick = Channel<Unit>(Channel.CONFLATED)

    /** Keeps the state fresh while a screen is showing: quickly during pairing, gently otherwise. */
    suspend fun watch(slow: Boolean = false) {
        while (true) {
            val r = link.refresh()
            // An action's own error stays until the next action; a good refresh only clears load errors.
            if (link.status.value == null) ui.update { it.copy(problem = r.takeIf { r != WhatsAppResult.Done }) }
            val wait = when (link.status.value?.state) {
                LinkState.CONNECTING, LinkState.CODE -> 3_000L
                LinkState.RECONNECTING -> 12_000L
                else -> if (slow) 60_000L else 20_000L
            }
            withTimeoutOrNull(wait) { kick.receive() }
        }
    }

    fun requestCode(number: String) = act { link.requestCode(number) }
    fun reconnect() = act { link.reconnect() }
    fun disconnect() = act { link.disconnect() }
    fun retry() { ui.value = Ui(); kick.trySend(Unit) }

    private fun act(step: suspend () -> WhatsAppResult) {
        if (ui.value.busy) return
        ui.value = Ui(busy = true)
        viewModelScope.launch {
            val r = step()
            ui.value = Ui(problem = r.takeIf { it != WhatsAppResult.Done })
            kick.trySend(Unit)
        }
    }
}

@Composable
private fun Watch(viewModel: WhatsAppViewModel, slow: Boolean) {
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(owner, viewModel) { owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) { viewModel.watch(slow) } }
}

/** Settings → WhatsApp: link with a pairing code, see the state, reconnect. */
@Composable
fun WhatsAppRoute(onBack: () -> Unit, onSignIn: () -> Unit, viewModel: WhatsAppViewModel = hiltViewModel()) {
    Watch(viewModel, slow = false)
    val account by viewModel.account.collectAsStateWithLifecycle()
    val status by viewModel.status.collectAsStateWithLifecycle()
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(status?.state) { while (status?.state == LinkState.CODE) { now = System.currentTimeMillis(); delay(1_000) } }
    WhatsAppContent(
        signedIn = account is CloudAccountState.Connected, status = status, ui = ui, now = now,
        onBack = onBack, onSignIn = onSignIn, onRequestCode = viewModel::requestCode, onReconnect = viewModel::reconnect,
        onDisconnect = viewModel::disconnect, onRetry = viewModel::retry,
        onCopy = { code -> context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("WhatsApp code", code.replace("-", ""))) },
        onOpenWhatsApp = { openWhatsApp(context) },
    )
}

private fun openWhatsApp(context: Context) {
    val intent = listOf("com.whatsapp", "com.whatsapp.w4b").firstNotNullOfOrNull { context.packageManager.getLaunchIntentForPackage(it) } ?: return
    runCatching { context.startActivity(intent) }
}

/** A strip shown on the main tabs when a link that used to work has dropped. */
@Composable
fun WhatsAppBanner(onOpen: () -> Unit, viewModel: WhatsAppViewModel = hiltViewModel()) {
    Watch(viewModel, slow = true)
    val status by viewModel.status.collectAsStateWithLifecycle()
    status?.takeIf { it.dropped }?.let { WhatsAppBannerContent(it, onOpen) }
}

@Composable
fun WhatsAppBannerContent(status: WhatsAppStatus, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val u = Zuri.town
    val reconnecting = status.state == LinkState.RECONNECTING
    Row(
        modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp).glass(RoundedCornerShape(18.dp))
            .clickable(role = Role.Button, onClick = onOpen).heightIn(min = 48.dp).padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Canvas(Modifier.size(10.dp)) { drawCircle(if (reconnecting) Color(0xFFFFB224) else Color(0xFFE85D45)) }
        Spacer(Modifier.width(10.dp))
        Text(
            stringResource(if (reconnecting) R.string.wa_banner_reconnecting else R.string.wa_banner_dropped),
            style = MaterialTheme.typography.bodyMedium, color = u.ink, modifier = Modifier.weight(1f),
        )
        Text(stringResource(R.string.wa_banner_fix), style = MaterialTheme.typography.labelLarge, color = u.primary)
    }
}

@Composable
fun WhatsAppContent(
    signedIn: Boolean, status: WhatsAppStatus?, ui: WhatsAppViewModel.Ui, now: Long,
    onBack: () -> Unit = {}, onSignIn: () -> Unit = {}, onRequestCode: (String) -> Unit = {}, onReconnect: () -> Unit = {},
    onDisconnect: () -> Unit = {}, onRetry: () -> Unit = {}, onCopy: (String) -> Unit = {}, onOpenWhatsApp: () -> Unit = {},
) {
    var linking by rememberSaveable { mutableStateOf(false) }
    var confirmDisconnect by rememberSaveable { mutableStateOf(false) }
    // A code arriving (or the link coming up) closes the number form.
    LaunchedEffect(status?.state) { if (status?.state == LinkState.CODE || status?.state == LinkState.CONNECTED) linking = false }
    Column(Modifier.fillMaxSize()) {
        DetailTopBar(stringResource(R.string.wa_title), onBack, subtitle = stringResource(R.string.wa_eyebrow))
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 32.dp)) {
            when {
                !signedIn -> {
                    PostRoad(LinkState.OFF)
                    Headline(stringResource(R.string.wa_signin_t), stringResource(R.string.wa_signin_b))
                    Pad { LaunchButton(stringResource(R.string.wa_signin_action), onSignIn) }
                }
                status == null -> if (ui.problem == null) Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { LoadingOrb(stringResource(R.string.wa_checking)) } else {
                    PostRoad(LinkState.ERROR)
                    Problem(ui.problem)
                    Pad { GhostButton(stringResource(R.string.wa_try_again), onRetry, Modifier.fillMaxWidth()) }
                }
                else -> {
                    PostRoad(status.state)
                    val (title, body) = headline(status)
                    Headline(title, body)
                    ui.problem?.let { Problem(it) }
                    val replaces = status.everLinked && status.state != LinkState.LOGGED_OUT && status.state != LinkState.SCAN
                    when {
                        linking -> {
                            NumberForm(replaces, ui.busy, onRequestCode)
                            Pad { TextButton(onClick = { linking = false }) { Text(stringResource(R.string.wa_cancel)) } }
                        }
                        status.state == LinkState.CONNECTED -> {
                            Pad { GhostButton(stringResource(R.string.wa_disconnect), { confirmDisconnect = true }, Modifier.fillMaxWidth()) }
                            Pad { TextButton(onClick = { linking = true }) { Text(stringResource(R.string.wa_other_number)) } }
                        }
                        status.state == LinkState.CODE && status.code != null -> CodeCard(status.code!!, status.codeExpiresAtMillis, now, onCopy, onOpenWhatsApp) { linking = true }
                        status.state == LinkState.CONNECTING -> {
                            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { LoadingOrb(stringResource(R.string.wa_connecting)) }
                            Pad { TextButton(onClick = { linking = true }) { Text(stringResource(R.string.wa_start_again)) } }
                        }
                        status.everLinked && status.state != LinkState.LOGGED_OUT && status.state != LinkState.SCAN -> {
                            Pad { LaunchButton(stringResource(R.string.wa_reconnect), onReconnect, loading = ui.busy) }
                            Pad { TextButton(onClick = { linking = true }) { Text(stringResource(R.string.wa_link_again)) } }
                        }
                        else -> NumberForm(false, ui.busy, onRequestCode)
                    }
                }
            }
            SectionHeader(stringResource(R.string.wa_about_t))
            Text(stringResource(R.string.wa_about_b), style = MaterialTheme.typography.bodySmall, color = Zuri.town.inkSoft, modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp))
        }
    }
    if (confirmDisconnect) AlertDialog(
        onDismissRequest = { confirmDisconnect = false },
        title = { Text(stringResource(R.string.wa_disconnect_t)) },
        text = { Text(stringResource(R.string.wa_disconnect_b)) },
        confirmButton = { TextButton(onClick = { confirmDisconnect = false; onDisconnect() }) { Text(stringResource(R.string.wa_disconnect)) } },
        dismissButton = { TextButton(onClick = { confirmDisconnect = false }) { Text(stringResource(R.string.wa_cancel)) } },
    )
}

@Composable
private fun headline(s: WhatsAppStatus): Pair<String, String> {
    val number = s.phone?.let { "+$it" }.orEmpty()
    val last = s.lastConnectedAtMillis?.let { stringResource(R.string.wa_last_connected, DateUtils.getRelativeTimeSpanString(it).toString()) }.orEmpty()
    return when (s.state) {
        LinkState.CONNECTED -> stringResource(R.string.wa_connected_t) to if (number.isEmpty()) stringResource(R.string.wa_connected_b) else stringResource(R.string.wa_connected_number_b, number)
        LinkState.CODE -> stringResource(R.string.wa_code_t) to stringResource(R.string.wa_code_b)
        LinkState.CONNECTING -> stringResource(R.string.wa_connecting_t) to stringResource(R.string.wa_connecting_b)
        LinkState.RECONNECTING -> stringResource(R.string.wa_reconnecting_t) to stringResource(R.string.wa_reconnecting_b, last).trim()
        LinkState.LOGGED_OUT -> stringResource(R.string.wa_loggedout_t) to stringResource(R.string.wa_loggedout_b)
        LinkState.SCAN -> stringResource(R.string.wa_scan_t) to stringResource(R.string.wa_scan_b)
        LinkState.ERROR -> stringResource(R.string.wa_error_t) to stringResource(R.string.wa_dropped_b, last).trim()
        LinkState.OFF -> if (s.everLinked) stringResource(R.string.wa_off_t) to stringResource(R.string.wa_dropped_b, last).trim()
        else stringResource(R.string.wa_new_t) to stringResource(R.string.wa_new_b)
    }
}

@Composable
private fun Pad(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp), contentAlignment = Alignment.Center) { content() }
}

@Composable
private fun Headline(title: String, body: String) {
    val u = Zuri.town
    Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(title, style = MaterialTheme.typography.headlineMedium, color = u.ink, textAlign = TextAlign.Center)
        Text(body, style = MaterialTheme.typography.bodyMedium, color = u.inkSoft, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 4.dp))
    }
}

@Composable
private fun Problem(problem: WhatsAppResult) {
    val text = when (problem) {
        WhatsAppResult.Done -> return
        WhatsAppResult.NotSignedIn -> stringResource(R.string.wa_problem_signin)
        WhatsAppResult.ServerOutOfDate -> stringResource(R.string.wa_problem_old_server)
        is WhatsAppResult.Failed -> problem.message ?: stringResource(R.string.wa_problem_offline)
    }
    ZuriCard {
        StatusTag(stringResource(R.string.wa_problem_t), tone = Tone.Warn)
        Spacer(Modifier.height(6.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = Zuri.town.ink)
    }
}

/** True for a full international number: 9 to 15 digits, not starting with the local 0. */
internal fun validNumber(digits: String) = digits.length in 9..15 && !digits.startsWith("0")

@Composable
private fun NumberForm(replaces: Boolean, busy: Boolean, onRequestCode: (String) -> Unit) {
    var number by rememberSaveable { mutableStateOf("") }
    var confirm by rememberSaveable { mutableStateOf(false) }
    val digits = number.filter { it.isDigit() }
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp)) {
        OutlinedTextField(
            value = number, onValueChange = { number = it.take(24) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.wa_number)) }, placeholder = { Text(stringResource(R.string.wa_number_example)) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), shape = RoundedCornerShape(18.dp),
            isError = digits.startsWith("0"),
            supportingText = { Text(stringResource(if (digits.startsWith("0")) R.string.wa_number_zero else R.string.wa_number_hint)) },
        )
        Spacer(Modifier.height(8.dp))
        LaunchButton(stringResource(R.string.wa_get_code), { if (replaces) confirm = true else onRequestCode(digits) }, enabled = validNumber(digits), loading = busy)
    }
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text(stringResource(R.string.wa_replace_t)) },
        text = { Text(stringResource(R.string.wa_replace_b)) },
        confirmButton = { TextButton(onClick = { confirm = false; onRequestCode(digits) }) { Text(stringResource(R.string.wa_replace_ok)) } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text(stringResource(R.string.wa_cancel)) } },
    )
}

@Composable
private fun CodeCard(code: String, expiresAt: Long?, now: Long, onCopy: (String) -> Unit, onOpenWhatsApp: () -> Unit, onNewCode: () -> Unit) {
    val u = Zuri.town
    var copied by remember(code) { mutableStateOf(false) }
    val left = expiresAt?.let { ((it - now) / 1000).coerceAtLeast(0) }
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).deepCard(RoundedCornerShape(28.dp)).padding(18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val spoken = stringResource(R.string.wa_code_spoken, code.filter { it.isLetterOrDigit() }.toList().joinToString(" "))
        Row(Modifier.semantics(mergeDescendants = true) { contentDescription = spoken }, horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
            code.forEach { c ->
                if (c == '-') Text("–", style = MaterialTheme.typography.headlineMedium, color = u.inkMuted)
                else Box(Modifier.size(width = 31.dp, height = 46.dp).glass(RoundedCornerShape(10.dp)), contentAlignment = Alignment.Center) {
                    Text(c.toString(), style = MaterialTheme.typography.headlineMedium, color = u.ink)
                }
            }
        }
        if (left != null) Text(
            if (left > 0) stringResource(R.string.wa_code_expires, DateUtils.formatElapsedTime(left)) else stringResource(R.string.wa_code_expired),
            style = MaterialTheme.typography.labelLarge, color = if (left > 30) u.inkMuted else u.coral, modifier = Modifier.padding(top = 12.dp),
        )
        Spacer(Modifier.height(14.dp))
        LaunchButton(stringResource(if (copied) R.string.wa_copied else R.string.wa_copy), { onCopy(code); copied = true })
        Spacer(Modifier.height(10.dp))
        GhostButton(stringResource(R.string.wa_open_whatsapp), onOpenWhatsApp, Modifier.fillMaxWidth())
        TextButton(onClick = onNewCode) { Text(stringResource(R.string.wa_new_code)) }
    }
    SectionHeader(stringResource(R.string.wa_steps_t))
    listOf(R.string.wa_step_1, R.string.wa_step_2, R.string.wa_step_3, R.string.wa_step_4).forEachIndexed { i, step ->
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 5.dp)) {
            Text("${i + 1}", style = MaterialTheme.typography.titleMedium, color = u.primary, modifier = Modifier.width(24.dp))
            Text(stringResource(step), style = MaterialTheme.typography.bodyMedium, color = u.ink)
        }
    }
}

/**
 * The post road between your phone's house and the post office. Pip carries letters along it when
 * the link is up; a gap in the road means they're not getting through.
 */
@Composable
private fun PostRoad(state: LinkState) {
    val u = Zuri.town
    val flight by loop(2600, rest = 0.5f, label = "postFlight")
    val flap by loop(280, pingPong = true, rest = 0.6f, label = "postFlap")
    val up = state == LinkState.CONNECTED
    val trying = state == LinkState.CONNECTING || state == LinkState.RECONNECTING || state == LinkState.CODE
    Canvas(Modifier.fillMaxWidth().height(150.dp)) {
        val ground = size.height - 26.dp.toPx()
        val left = size.width * 0.2f
        val right = size.width * 0.8f
        drawRoundRect(
            if (u.night) Color(0xFF1C4A33) else Color(0xFFBCE3A2), Offset(16.dp.toPx(), ground - 8.dp.toPx()),
            Size(size.width - 32.dp.toPx(), 28.dp.toPx()), CornerRadius(14.dp.toPx()),
        )
        val road = Path().apply {
            moveTo(left + 30.dp.toPx(), ground - 4.dp.toPx())
            quadraticTo(size.width / 2, ground - 74.dp.toPx(), right - 30.dp.toPx(), ground - 4.dp.toPx())
        }
        val dash = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 10.dp.toPx()), if (up || trying) -flight * 14.dp.toPx() * 3 else 0f)
        drawPath(road, if (up) Color(0xFF12806A) else u.inkMuted.copy(alpha = 0.6f), style = Stroke(4.dp.toPx(), cap = StrokeCap.Round, pathEffect = dash))
        drawHouse(Offset(left, ground), 74.dp.toPx(), Color(0xFF3A6BC8), Color(0xFFDBE4F7), lit = up)
        drawHouse(Offset(right, ground), 82.dp.toPx(), Color(0xFFD95B3E), Color(0xFFF9E6AE), lit = up)

        // Pip: flying the road when up, hovering halfway while trying, waiting at home otherwise.
        val t = when { up -> flight; trying -> 0.35f + 0.08f * flap; else -> 0.08f }
        val x0 = left + 30.dp.toPx(); val x1 = right - 30.dp.toPx()
        val x = x0 + (x1 - x0) * t
        val y = ground - 4.dp.toPx() - 2 * t * (1 - t) * 70.dp.toPx() - 18.dp.toPx()
        drawPip(Offset(x, y), 11.dp.toPx(), if (up || trying) flap * 2 - 1 else 0f)
        if (up) {
            val letter = Offset(x + 6.dp.toPx(), y + 12.dp.toPx())
            drawRoundRect(Color.White, letter, Size(14.dp.toPx(), 10.dp.toPx()), CornerRadius(2.dp.toPx()))
            drawLine(Color(0xFFB93A25), letter, letter + Offset(7.dp.toPx(), 5.dp.toPx()), 1.dp.toPx())
            drawLine(Color(0xFFB93A25), letter + Offset(14.dp.toPx(), 0f), letter + Offset(7.dp.toPx(), 5.dp.toPx()), 1.dp.toPx())
        }
        if (!up && !trying && state != LinkState.OFF) {
            // The road is out: a little barrier halfway.
            val mid = Offset(size.width / 2, ground - 40.dp.toPx())
            drawRoundRect(Color(0xFFE85D45), mid - Offset(18.dp.toPx(), 7.dp.toPx()), Size(36.dp.toPx(), 9.dp.toPx()), CornerRadius(3.dp.toPx()))
            drawLine(Color(0xFF8A5A34), mid + Offset(-12.dp.toPx(), 2.dp.toPx()), mid + Offset(-12.dp.toPx(), 16.dp.toPx()), 3.dp.toPx(), StrokeCap.Round)
            drawLine(Color(0xFF8A5A34), mid + Offset(12.dp.toPx(), 2.dp.toPx()), mid + Offset(12.dp.toPx(), 16.dp.toPx()), 3.dp.toPx(), StrokeCap.Round)
        }
    }
}
