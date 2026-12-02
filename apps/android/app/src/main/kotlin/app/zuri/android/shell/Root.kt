package app.zuri.android.shell

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material3.Icon
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import app.zuri.android.core.ui.theme.Inter
import app.zuri.android.core.ui.theme.SpaceGrotesk
import app.zuri.android.core.ui.universe.LaunchButton
import app.zuri.android.core.ui.universe.LivePill
import app.zuri.android.core.ui.universe.PlanetHero
import app.zuri.android.core.ui.universe.rise
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.zuri.android.AppState
import app.zuri.android.R
import app.zuri.android.core.ui.components.IconChip
import app.zuri.android.core.ui.components.SecureContent
import app.zuri.android.core.ui.components.Tone
import app.zuri.android.core.ui.theme.Zuri
import app.zuri.android.domain.workspace.WorkspaceAccent
import app.zuri.android.domain.workspace.WorkspaceId
import app.zuri.android.feature.onboarding.OnboardingRoute

@Composable
fun ZuriRoot(
    state: AppState,
    versionName: String,
    onUnlockRequested: () -> Unit,
    onSwitchWorkspace: (WorkspaceId) -> Unit,
    onCreateBusiness: (String, WorkspaceAccent) -> Unit,
    onHybrid: (Set<WorkspaceId>) -> Unit = {},
) {
    // Every screen sits in the sky (spec §10.1); surfaces above it are glass.
    app.zuri.android.core.ui.universe.SpaceBackground(Modifier.fillMaxSize()) {
        when (state) {
            AppState.Loading -> Unit // the splash screen stays up
            AppState.Onboarding -> OnboardingRoute()
            AppState.Locked -> LockScreen(onUnlockRequested)
            AppState.CannotOpenData -> CannotOpenDataScreen()
            is AppState.Ready -> SecureContent(enabled = state.blockScreenshots) {
                ZuriShell(state, versionName, onSwitchWorkspace, onCreateBusiness, onHybrid)
            }
        }
    }
}

/**
 * The lock screen is the Ignition screen (spec §4.1): the ringed planet floating over the sky, the
 * glowing wordmark and one launch button. The system unlock prompt opens on arrival; the button
 * brings it back if it was dismissed.
 */
@Composable
fun LockScreen(onUnlock: () -> Unit) {
    LaunchedEffect(Unit) { onUnlock() }
    val u = Zuri.universe
    val locked = stringResource(R.string.lock_title)
    BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding()) {
        val heroHeight = (maxHeight * 0.46f).coerceIn(220.dp, 380.dp)
        // The outer ring spans ~2× the planet, so the width caps it too.
        val planet = minOf(heroHeight * 0.56f, maxWidth * 0.46f)
        // Fills the screen so the button sits at the bottom, and scrolls when the screen is short.
        val screen = maxHeight
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = screen)) {
            PlanetHero(size = planet, height = heroHeight)
            Column(Modifier.fillMaxWidth().padding(horizontal = 28.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                LivePill(stringResource(R.string.lock_pill), Modifier.rise(0), color = u.aurora)
                Column(Modifier.rise(1)) {
                    Text(
                        "Zuri",
                        Modifier.semantics { heading(); contentDescription = locked },
                        style = TextStyle(
                            fontFamily = SpaceGrotesk, fontWeight = FontWeight.Bold, fontSize = 66.sp, lineHeight = 70.sp, letterSpacing = (-3).sp,
                            color = u.ink, shadow = Shadow(u.nebula.copy(alpha = if (u.night) 0.75f else 0.35f), blurRadius = 48f),
                        ),
                    )
                    Text(stringResource(R.string.lock_tagline), color = u.inkSoft, fontFamily = Inter, fontSize = 16.sp, lineHeight = 23.sp, modifier = Modifier.padding(top = 6.dp))
                }
            }
            Spacer(Modifier.weight(1f).heightIn(min = 28.dp))
            Column(Modifier.fillMaxWidth().padding(horizontal = 28.dp).padding(bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                LaunchButton(
                    stringResource(R.string.lock_unlock), onUnlock, Modifier.rise(2), height = 58.dp,
                    icon = { Icon(Icons.Rounded.Fingerprint, null, tint = Color.White, modifier = Modifier.size(22.dp)) },
                )
                Text(
                    stringResource(R.string.lock_body), Modifier.fillMaxWidth().rise(3),
                    color = u.inkMuted, fontFamily = Inter, fontSize = 12.sp, textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
fun CannotOpenDataScreen() {
    Column(
        Modifier.fillMaxSize().safeDrawingPadding().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        IconChip(Icons.Rounded.ErrorOutline, tone = Tone.Bad, size = 56.dp)
        Spacer(Modifier.height(16.dp))
        Text(stringResource(R.string.fatal_title), style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text(stringResource(R.string.fatal_body), color = Zuri.colors.muted, textAlign = TextAlign.Center)
    }
}
