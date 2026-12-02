package app.zuri.android.feature.onboarding

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.FactCheck
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.ToggleOn
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.zuri.android.core.ui.components.CardStyle
import app.zuri.android.core.ui.components.IconChip
import app.zuri.android.core.ui.components.StatusTag
import app.zuri.android.core.ui.components.Tone
import app.zuri.android.core.ui.components.ZuriCard
import app.zuri.android.core.ui.components.ZuriListGroup
import app.zuri.android.core.ui.components.ZuriListRow
import app.zuri.android.core.ui.theme.Zuri
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import app.zuri.android.core.ui.universe.GhostButton
import app.zuri.android.core.ui.universe.LaunchButton
import app.zuri.android.core.ui.universe.LivePill
import app.zuri.android.core.ui.universe.PlanetHero
import app.zuri.android.core.ui.universe.UniverseHeader
import app.zuri.android.core.ui.universe.Wordmark
import app.zuri.android.core.ui.universe.rise

/** Onboarding G01 → G02 → G03 (SCREEN_MAP.md). Completing it is what moves the app to the shell. */
@Composable
fun OnboardingRoute(viewModel: OnboardingViewModel = hiltViewModel()) {
    var step by rememberSaveable { mutableIntStateOf(0) }
    val status by viewModel.status.collectAsStateWithLifecycle()
    BackHandler(enabled = step > 0) { step-- }
    when (step) {
        0 -> WelcomeContent(onStart = { step = 1 }, onHaveAccount = { step = 2 })
        1 -> PrivacyContent(onContinue = { step = 2 }, onBack = { step = 0 })
        else -> SetupChoiceContent(status = status, onStartLocal = viewModel::startLocally, onBack = { step = 1 })
    }
}

@Composable
private fun OnboardingPage(top: (@Composable () -> Unit)? = null, bottom: @Composable () -> Unit, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxSize().navigationBarsPadding()) {
        if (top != null) top() else Spacer(Modifier.statusBarsPadding())
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) { content() }
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) { bottom() }
    }
}

/**
 * G01 Welcome is the Ignition screen (spec §4.1): the ringed planet floating over the sky, the
 * glowing wordmark and the promise, then one launch button. The lock screen opens on the same view.
 */
@Composable
fun WelcomeContent(onStart: () -> Unit, onHaveAccount: () -> Unit) {
    val u = Zuri.universe
    OnboardingPage(
        bottom = {
            LaunchButton(
                stringResource(R.string.onb_get_started), onStart, Modifier.rise(3), height = 58.dp,
                icon = { Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, tint = Color.White, modifier = Modifier.size(20.dp)) },
            )
            GhostButton(stringResource(R.string.onb_have_account), onHaveAccount, Modifier.fillMaxWidth().rise(4))
        },
    ) {
        PlanetHero(size = 168.dp, height = 290.dp)
        Column(Modifier.fillMaxWidth().padding(horizontal = 28.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            LivePill(stringResource(R.string.onb_pill), Modifier.rise(0))
            Wordmark(Modifier.rise(1))
            Column(Modifier.rise(2), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.onb_welcome_title), style = MaterialTheme.typography.headlineSmall, color = u.ink)
                Text(stringResource(R.string.onb_welcome_body), style = MaterialTheme.typography.bodyLarge, color = u.inkSoft)
            }
        }
    }
}

@Composable
fun PrivacyContent(onContinue: () -> Unit, onBack: () -> Unit) {
    OnboardingPage(
        top = { UniverseHeader(stringResource(R.string.onb_privacy_eyebrow), stringResource(R.string.onb_privacy_title), onBack = onBack) },
        bottom = { LaunchButton(stringResource(R.string.onb_continue), onContinue, height = 56.dp) },
    ) {
        Text(stringResource(R.string.onb_privacy_sub), color = Zuri.universe.inkSoft, modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp))
        Spacer(Modifier.height(6.dp))
        val items = listOf(
            Triple(Icons.Rounded.PhoneAndroid, R.string.onb_p1_t, R.string.onb_p1_s),
            Triple(Icons.Rounded.ToggleOn, R.string.onb_p2_t, R.string.onb_p2_s),
            Triple(Icons.Rounded.CloudOff, R.string.onb_p3_t, R.string.onb_p3_s),
            Triple(Icons.Rounded.FactCheck, R.string.onb_p4_t, R.string.onb_p4_s),
        )
        ZuriListGroup(rows = items.map { (icon, t, s) ->
            @Composable { ZuriListRow(title = stringResource(t), supporting = stringResource(s), supportingMaxLines = 4, leading = { IconChip(icon) }) }
        })
        Hint(stringResource(R.string.onb_privacy_hint))
    }
}

@Composable
fun SetupChoiceContent(status: SetupStatus, onStartLocal: () -> Unit, onBack: () -> Unit) {
    val working = status == SetupStatus.Working
    OnboardingPage(top = { UniverseHeader(stringResource(R.string.onb_choice_eyebrow), stringResource(R.string.onb_choice_title), onBack = onBack) }, bottom = {}) {
        Spacer(Modifier.height(10.dp))
        ZuriCard(onClick = if (working) null else onStartLocal, modifier = Modifier.semantics { role = Role.Button }) {
            Row(verticalAlignment = Alignment.Top) {
                IconChip(Icons.Rounded.PhoneAndroid)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.onb_local_t), style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(R.string.onb_local_s), style = MaterialTheme.typography.bodyMedium, color = Zuri.colors.muted)
                    Spacer(Modifier.height(8.dp))
                    if (working) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(Modifier.height(16.dp).width(16.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.onb_starting), style = MaterialTheme.typography.bodySmall)
                        }
                    } else {
                        StatusTag(stringResource(R.string.onb_recommended), tone = Tone.Context)
                    }
                }
            }
        }
        // Setting up the phone comes first either way; signing in follows in Settings → Zuri cloud.
        ZuriCard(onClick = if (working) null else onStartLocal, modifier = Modifier.semantics { role = Role.Button }) {
            Row(verticalAlignment = Alignment.Top) {
                IconChip(Icons.Rounded.Cloud)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.onb_cloud_t), style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(R.string.onb_cloud_s), style = MaterialTheme.typography.bodyMedium, color = Zuri.colors.muted)
                }
            }
        }
        if (status == SetupStatus.Failed) {
            Text(stringResource(R.string.onb_error), color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
        }
        Hint(stringResource(R.string.onb_choice_hint), Icons.Rounded.Lock)
    }
}

@Composable
private fun Hint(text: String, icon: androidx.compose.ui.graphics.vector.ImageVector = Icons.Rounded.Info) {
    ZuriCard(style = CardStyle.Flat) {
        Row(verticalAlignment = Alignment.Top) {
            Icon(icon, null, tint = Zuri.colors.ctxInk)
            Spacer(Modifier.width(10.dp))
            Text(text, style = MaterialTheme.typography.bodyMedium, color = Zuri.colors.muted)
        }
    }
}

