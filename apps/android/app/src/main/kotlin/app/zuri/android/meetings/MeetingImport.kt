package app.zuri.android.meetings

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import app.zuri.android.BuildConfig
import app.zuri.android.MainActivity
import app.zuri.android.R
import app.zuri.android.core.security.applock.AppLockController
import app.zuri.android.core.ui.theme.ZuriTheme
import app.zuri.android.core.ui.universe.GhostButton
import app.zuri.android.core.ui.universe.LaunchButton
import app.zuri.android.core.ui.universe.LoadingOrb
import app.zuri.android.core.ui.universe.SpaceBackground
import app.zuri.android.core.ui.universe.UChip
import app.zuri.android.core.ui.universe.deepCard
import app.zuri.android.core.ui.universe.glass
import app.zuri.android.core.ui.universe.tiltClickable
import app.zuri.android.core.ui.theme.Zuri
import app.zuri.android.domain.meetings.MeetingHandoff
import app.zuri.android.domain.meetings.MeetingImport
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Reads a shared meeting file, refusing anything over the format's size limit. */
internal fun readPayload(ctx: Context, uri: Uri?): String? {
    if (uri == null) return null
    return runCatching {
        ctx.contentResolver.openInputStream(uri)?.use { input ->
            val bytes = input.readNBytes((MeetingHandoff.MAX_BYTES + 1).toInt())
            if (bytes.size > MeetingHandoff.MAX_BYTES) null else String(bytes, Charsets.UTF_8)
        }
    }.getOrNull()
}

@Suppress("DEPRECATION")
private fun Intent.stream(): Uri? = if (Build.VERSION.SDK_INT >= 33) getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java) else getParcelableExtra(Intent.EXTRA_STREAM)

/**
 * "Share to Zuri" from MeetingMind: imports the meeting, says what came across, and asks about any
 * attendee Zuri couldn't place. While Zuri is locked it imports but shows no names or content.
 */
@AndroidEntryPoint
class MeetingImportActivity : ComponentActivity() {
    @Inject lateinit var handoff: MeetingHandoff
    @Inject lateinit var appLock: AppLockController

    private var result by mutableStateOf<Result<MeetingImport>?>(null)
    private val linked = mutableStateMapOf<Int, String>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val locked = appLock.locked.value
        lifecycleScope.launch {
            val json = withContext(Dispatchers.IO) { readPayload(this@MeetingImportActivity, intent.stream()) }
            result = if (json == null) Result.failure(IllegalArgumentException(getString(R.string.meeting_unreadable))) else handoff.import(json)
        }
        setContent {
            ZuriTheme(darkTheme = true) {
                SpaceBackground {
                    Box(Modifier.fillMaxSize().padding(20.dp), contentAlignment = Alignment.Center) {
                        val u = Zuri.universe
                        when (val r = result) {
                            null -> LoadingOrb(stringResource(R.string.meeting_importing))
                            else -> Column(Modifier.fillMaxWidth().deepCard(RoundedCornerShape(28.dp)).padding(20.dp)) {
                                r.fold(onSuccess = { m ->
                                    Text(stringResource(if (m.created) R.string.meeting_imported else R.string.meeting_updated), style = MaterialTheme.typography.headlineSmall, color = u.ink)
                                    if (locked) {
                                        Text(stringResource(R.string.meeting_locked), style = MaterialTheme.typography.bodyMedium, color = u.inkSoft, modifier = Modifier.padding(top = 8.dp))
                                    } else {
                                        m.title?.let { Text(it, style = MaterialTheme.typography.titleMedium, color = u.inkSoft) }
                                        FlowRow(Modifier.padding(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                            UChip(resources.getQuantityString(R.plurals.meeting_actions, m.actionItems, m.actionItems), u.ion)
                                            if (m.decisions > 0) UChip(resources.getQuantityString(R.plurals.meeting_decisions, m.decisions, m.decisions), u.nebula)
                                            if (m.recapDrafted) UChip(stringResource(R.string.meeting_recap), u.aurora)
                                        }
                                        if (m.linkedNames.isNotEmpty()) Text(stringResource(R.string.meeting_linked, m.linkedNames.joinToString(", ")), style = MaterialTheme.typography.bodyMedium, color = u.inkSoft)
                                        m.toLink.forEach { a ->
                                            Text(stringResource(R.string.meeting_who, a.name), style = MaterialTheme.typography.titleSmall, color = u.ink, modifier = Modifier.padding(top = 12.dp))
                                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 6.dp)) {
                                                a.candidates.forEach { (id, name) ->
                                                    val on = linked[a.position] == id
                                                    Text(name, color = if (on) u.aurora else u.ink, style = MaterialTheme.typography.labelLarge,
                                                        modifier = Modifier.glass(RoundedCornerShape(14.dp)).tiltClickable {
                                                            linked[a.position] = id
                                                            lifecycleScope.launch { if (!handoff.linkAttendee(m.meetingId, a.position, id)) linked.remove(a.position) }
                                                        }.padding(horizontal = 12.dp, vertical = 9.dp))
                                                }
                                            }
                                        }
                                        Text(stringResource(R.string.meeting_review), style = MaterialTheme.typography.bodySmall, color = u.inkMuted, modifier = Modifier.padding(top = 12.dp))
                                    }
                                }, onFailure = { e ->
                                    Text(stringResource(R.string.meeting_failed), style = MaterialTheme.typography.headlineSmall, color = u.ink)
                                    Text(e.message ?: "", style = MaterialTheme.typography.bodyMedium, color = u.ember, modifier = Modifier.padding(top = 6.dp))
                                })
                                Spacer(Modifier.height(16.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    GhostButton(stringResource(R.string.meeting_done), { finish() }, Modifier.weight(1f))
                                    LaunchButton(stringResource(R.string.meeting_open_zuri), {
                                        startActivity(Intent(this@MeetingImportActivity, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); finish()
                                    }, Modifier.weight(1f), height = 48.dp)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * MeetingMind's automatic handoff (an opt-in setting there). Accepted only when Android vouches for
 * the sender (Android 14+, identity shared by the sender); anything else is ignored, and the share
 * route still works. Imports in the background and posts a quiet notification.
 */
@AndroidEntryPoint
class MeetingHandoffReceiver : BroadcastReceiver() {
    @Inject lateinit var handoff: MeetingHandoff

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != MeetingHandoff.ACTION_HANDOFF || Build.VERSION.SDK_INT < 34) return
        val sender = sentFromPackage
        val allowed = setOfNotNull(MeetingHandoff.SENDER, if (BuildConfig.DEBUG) MeetingHandoff.SENDER + ".dev" else null)
        if (sender !in allowed) return
        val uri = intent.stream() ?: return
        val pending = goAsync()
        scope.launch {
            try {
                val json = readPayload(context, uri) ?: return@launch
                handoff.import(json).onSuccess { m -> notify(context, m) }
            } finally { pending.finish() }
        }
    }

    private fun notify(ctx: Context, m: MeetingImport) {
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(NotificationChannel(CHANNEL, ctx.getString(R.string.meeting_channel), NotificationManager.IMPORTANCE_LOW))
        val open = android.app.PendingIntent.getActivity(ctx, 0, Intent(ctx, MainActivity::class.java), android.app.PendingIntent.FLAG_IMMUTABLE)
        // No names or content on the lock screen: counts only.
        val text = ctx.resources.getQuantityString(R.plurals.meeting_actions, m.actionItems, m.actionItems) + " · " + ctx.getString(R.string.meeting_review_short)
        val n = android.app.Notification.Builder(ctx, CHANNEL).setSmallIcon(R.drawable.ic_zuri_monochrome)
            .setContentTitle(ctx.getString(R.string.meeting_imported)).setContentText(text).setContentIntent(open).setAutoCancel(true).build()
        runCatching { nm.notify(NOTIFICATION_ID + (m.meetingId.hashCode() and 0xff), n) }
    }

    private companion object {
        const val CHANNEL = "meetings"
        const val NOTIFICATION_ID = 4200
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }
}
