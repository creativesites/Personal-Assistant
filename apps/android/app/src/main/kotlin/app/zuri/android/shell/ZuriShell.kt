package app.zuri.android.shell

import app.zuri.android.core.ui.universe.Dock
import app.zuri.android.core.ui.universe.DockItem
import app.zuri.android.core.ui.universe.dockClearance
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Today
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import app.zuri.android.AppState
import app.zuri.android.R
import app.zuri.android.core.ui.components.RootTopBar
import app.zuri.android.domain.workspace.WorkspaceAccent
import app.zuri.android.domain.workspace.WorkspaceId
import app.zuri.android.feature.models.ModelsRoute
import app.zuri.android.feature.memory.MemoryRoute
import app.zuri.android.feature.ask.AskRoute
import app.zuri.android.feature.settings.LedgerRoute
import app.zuri.android.feature.settings.PrivacyCenterRoute
import app.zuri.android.feature.settings.SecurityRoute
import app.zuri.android.feature.settings.SettingsRoute
import app.zuri.android.feature.settings.StudioRoute
import app.zuri.android.feature.settings.DocumentsRoute
import app.zuri.android.feature.settings.WorkspacesRoute
import app.zuri.android.feature.settings.WorkspaceSettingsRoute
import app.zuri.android.feature.settings.ContextLedgerRoute
import app.zuri.android.feature.settings.CloudRoute
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Layers
import app.zuri.android.feature.inbox.ConversationRoute
import app.zuri.android.feature.inbox.InboxRoute
import app.zuri.android.feature.sources.SourcesRoute
import app.zuri.android.feature.today.TodayRoute
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlin.reflect.KClass
import androidx.navigation.toRoute
import kotlinx.serialization.Serializable

@Serializable data object TodayDest
@Serializable data object InboxDest
@Serializable data object PeopleDest
@Serializable data object AskDest
@Serializable data object MoreDest
@Serializable data object SettingsDest
@Serializable data object SecurityDest
@Serializable data object PrivacyDest
@Serializable data object SourcesDest
@Serializable data class ConversationDest(val id: String)
@Serializable data object ModelsDest
@Serializable data object LedgerDest
@Serializable data object MemoryDest
@Serializable data object StudioDest
@Serializable data object DocumentsDest
@Serializable data object WorkspacesDest
@Serializable data class WorkspaceDest(val id: String)
@Serializable data object StudioHubDest
@Serializable data object CustomersDest
@Serializable data object LeadsDest
@Serializable data object DealsDest
@Serializable data object ProjectsDest
@Serializable data class ProjectDest(val id: String)
@Serializable data object CatalogDest
@Serializable data object SuppliersDest
@Serializable data object ContextLedgerDest
@Serializable data object CloudDest
@Serializable data object NetworkDest
@Serializable data object AiSettingsDest
@Serializable data object TrajectoryDest
@Serializable data object GoalsDest
@Serializable data object TimelineDest
@Serializable data object NotesDest

private data class Tab(val route: Any, val type: KClass<*>, val icon: ImageVector, val label: Int)

/** Business workspaces swap People/More for Studio/Documents (DESIGN_REVIEW §3). */
private val businessTabs = listOf(
    Tab(TodayDest, TodayDest::class, Icons.Rounded.Today, R.string.nav_today),
    Tab(InboxDest, InboxDest::class, Icons.Rounded.Forum, R.string.nav_inbox),
    Tab(StudioDest, StudioDest::class, Icons.Rounded.Storefront, R.string.nav_studio),
    Tab(AskDest, AskDest::class, Icons.Rounded.AutoAwesome, R.string.nav_ask),
    Tab(DocumentsDest, DocumentsDest::class, Icons.Rounded.Description, R.string.nav_documents),
)

private val tabs = listOf(
    Tab(TodayDest, TodayDest::class, Icons.Rounded.Today, R.string.nav_today),
    Tab(InboxDest, InboxDest::class, Icons.Rounded.Forum, R.string.nav_inbox),
    Tab(PeopleDest, PeopleDest::class, Icons.Rounded.Hub, R.string.nav_people),
    Tab(AskDest, AskDest::class, Icons.Rounded.AutoAwesome, R.string.nav_ask),
    Tab(MoreDest, MoreDest::class, Icons.Rounded.Apps, R.string.nav_more),
)

/**
 * The app shell (ARCHITECTURE.md §2). Root tabs share the context-tinted top bar and an adaptive
 * navigation suite (bottom bar on phones, rail on larger windows); detail screens are full screen.
 * In a business workspace the bar shows Studio and Documents instead of People and More (M5).
 */
@Composable
fun ZuriShell(
    state: AppState.Ready,
    versionName: String,
    onSwitchWorkspace: (WorkspaceId) -> Unit,
    onCreateBusiness: (String, WorkspaceAccent) -> Unit,
    onHybrid: (Set<WorkspaceId>) -> Unit = {},
) {
    val nav = rememberNavController()
    var switcherOpen by rememberSaveable { mutableStateOf(false) }

    NavHost(nav, startDestination = TodayDest) {
        composable<TodayDest> {
            RootFrame(nav, state, { switcherOpen = true }) {
                TodayRoute(
                    onOpenPrivacy = { nav.navigate(PrivacyDest) }, onOpenSources = { nav.navigate(SourcesDest) }, onOpenMemory = { nav.navigate(MemoryDest) },
                    onOpenConversation = { nav.navigate(ConversationDest(it.value)) },
                )
            }
        }
        composable<InboxDest> {
            RootFrame(nav, state, { switcherOpen = true }) {
                InboxRoute(onOpenConversation = { nav.navigate(ConversationDest(it.value)) }, onOpenSources = { nav.navigate(SourcesDest) })
            }
        }
        composable<ConversationDest> { Detail { ConversationRoute(onBack = { nav.popBackStack() }) } }
        composable<PeopleDest> { RootFrame(nav, state, { switcherOpen = true }) { app.zuri.android.feature.people.OrbitsRoute(onOpenConversation = { nav.navigate(ConversationDest(it.value)) }, onOpenNetwork = { nav.navigate(NetworkDest) }) } }
        composable<AskDest> { RootFrame(nav, state, { switcherOpen = true }) { AskRoute(onOpenSource = { nav.navigate(ConversationDest(it.value)) }) } }
        composable<MoreDest> {
            RootFrame(nav, state, { switcherOpen = true }) {
                MoreTab(onSettings = { nav.navigate(SettingsDest) }, onPrivacy = { nav.navigate(PrivacyDest) }, onSecurity = { nav.navigate(SecurityDest) }, onModels = { nav.navigate(ModelsDest) }, onMemory = { nav.navigate(MemoryDest) },
                    onCalendar = { nav.navigate(TrajectoryDest) }, onGoals = { nav.navigate(GoalsDest) }, onTimeline = { nav.navigate(TimelineDest) }, onNotes = { nav.navigate(NotesDest) },
                    onStudio = { nav.navigate(StudioHubDest) })
            }
        }
        composable<SettingsDest> {
            Detail {
                SettingsRoute(
                    versionName = versionName, onBack = { nav.popBackStack() },
                    onOpenSecurity = { nav.navigate(SecurityDest) }, onOpenPrivacy = { nav.navigate(PrivacyDest) },
                    onOpenSources = { nav.navigate(SourcesDest) },
                    onOpenWorkspaces = { nav.navigate(WorkspacesDest) },
                    onOpenCloud = { nav.navigate(CloudDest) },
                    onOpenAi = { nav.navigate(AiSettingsDest) },
                )
            }
        }
        composable<StudioDest> {
            RootFrame(nav, state, { switcherOpen = true }) {
                // Business workspace: the cloud Studio first, then this workspace's own settings below.
                app.zuri.android.feature.studio.StudioHubRoute(
                    onOpen = { nav.navigateStudio(it) },
                    footer = {
                        StudioRoute(
                            onOpenWorkspace = { nav.navigate(WorkspaceDest(it.value)) }, onOpenMemory = { nav.navigate(MemoryDest) },
                            onOpenModels = { nav.navigate(ModelsDest) }, onOpenPrivacy = { nav.navigate(PrivacyDest) }, onOpenSources = { nav.navigate(SourcesDest) },
                            embedded = true,
                        )
                    },
                )
            }
        }
        composable<StudioHubDest> { Detail { app.zuri.android.feature.studio.StudioHubRoute(onOpen = { nav.navigateStudio(it) }, onBack = { nav.popBackStack() }) } }
        composable<CustomersDest> { Detail { app.zuri.android.feature.studio.CustomersRoute(onBack = { nav.popBackStack() }) } }
        composable<LeadsDest> { Detail { app.zuri.android.feature.studio.LeadsRoute(onBack = { nav.popBackStack() }) } }
        composable<DealsDest> { Detail { app.zuri.android.feature.studio.DealsRoute(onBack = { nav.popBackStack() }) } }
        composable<ProjectsDest> { Detail { app.zuri.android.feature.studio.ProjectsRoute(onBack = { nav.popBackStack() }, onOpen = { nav.navigate(ProjectDest(it)) }) } }
        composable<ProjectDest> { Detail { app.zuri.android.feature.studio.ProjectRoute(onBack = { nav.popBackStack() }) } }
        composable<CatalogDest> { Detail { app.zuri.android.feature.studio.CatalogRoute(onBack = { nav.popBackStack() }) } }
        composable<SuppliersDest> { Detail { app.zuri.android.feature.studio.SuppliersRoute(onBack = { nav.popBackStack() }) } }
        composable<DocumentsDest> { RootFrame(nav, state, { switcherOpen = true }) { DocumentsRoute(onOpenWorkspace = { nav.navigate(WorkspaceDest(it.value)) }) } }
        composable<WorkspacesDest> { Detail { WorkspacesRoute(onBack = { nav.popBackStack() }, onOpen = { nav.navigate(WorkspaceDest(it.value)) }) } }
        composable<WorkspaceDest> { entry -> Detail { WorkspaceSettingsRoute(id = entry.toRoute<WorkspaceDest>().id, onBack = { nav.popBackStack() }) } }
        composable<TrajectoryDest> { Detail { app.zuri.android.feature.life.TrajectoryRoute(onBack = { nav.popBackStack() }, onOpenConversation = { nav.navigate(ConversationDest(it.value)) }) } }
        composable<GoalsDest> { Detail { app.zuri.android.feature.life.GoalsRoute(onBack = { nav.popBackStack() }) } }
        composable<TimelineDest> { Detail { app.zuri.android.feature.life.TimelineRoute(onBack = { nav.popBackStack() }) } }
        composable<NotesDest> { Detail { app.zuri.android.feature.life.NotesRoute(onBack = { nav.popBackStack() }) } }
        composable<AiSettingsDest> { Detail { app.zuri.android.feature.settings.AiSettingsRoute(onBack = { nav.popBackStack() }) } }
        composable<NetworkDest> { Detail { app.zuri.android.feature.people.NetworkRoute(onBack = { nav.popBackStack() }, onOpenConversation = { nav.navigate(ConversationDest(it.value)) }) } }
        composable<CloudDest> { Detail { CloudRoute(onBack = { nav.popBackStack() }) } }
        composable<ContextLedgerDest> { Detail { ContextLedgerRoute(onBack = { nav.popBackStack() }) } }
        composable<SecurityDest> { Detail { SecurityRoute(onBack = { nav.popBackStack() }) } }
        composable<PrivacyDest> { Detail { PrivacyCenterRoute(onBack = { nav.popBackStack() }, onOpenLedger = { nav.navigate(LedgerDest) }, onOpenContextLedger = { nav.navigate(ContextLedgerDest) }) } }
        composable<ModelsDest> { Detail { ModelsRoute(onBack = { nav.popBackStack() }, onOpenLedger = { nav.navigate(LedgerDest) }) } }
        composable<MemoryDest> { Detail { MemoryRoute(onBack = { nav.popBackStack() }, onOpenSource = { nav.navigate(ConversationDest(it.value)) }) } }
        composable<LedgerDest> { Detail { LedgerRoute(onBack = { nav.popBackStack() }) } }
        composable<SourcesDest> { Detail { SourcesRoute(onBack = { nav.popBackStack() }) } }
    }

    if (switcherOpen) {
        ContextSwitcherSheet(
            workspaces = state.workspaces, active = state.active.id,
            onSelect = onSwitchWorkspace, onCreate = onCreateBusiness, onDismiss = { switcherOpen = false },
            hybrid = state.hybrid, hybridMembers = state.hybridMembers.map { it.id }.toSet(), onHybrid = onHybrid,
        )
    }
}

@Composable
private fun Detail(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize().navigationBarsPadding()) { content() }
}

@Composable
private fun RootFrame(nav: NavHostController, state: AppState.Ready, onOpenSwitcher: () -> Unit, content: @Composable () -> Unit) {
    val entry by nav.currentBackStackEntryAsState()
    val capture: CaptureIndicatorViewModel = hiltViewModel()
    val captureState by capture.state.collectAsStateWithLifecycle()
    val shown = if (!state.hybrid && state.active.kind == app.zuri.android.domain.workspace.WorkspaceKind.BUSINESS) businessTabs else tabs
    val selected = shown.indexOfFirst { entry?.destination?.hasRoute(it.type) == true }
    // Universe shell (MOBILE_UNIVERSE_DESIGN.md): the sky shows through; the floating dock replaces the bottom bar.
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            RootTopBar(
                contextLabel = state.label,
                contextIcon = if (state.hybrid) Icons.Rounded.Layers else iconFor(state.active),
                captureState = captureState,
                onContextClick = onOpenSwitcher,
                onCaptureClick = { nav.navigate(SourcesDest) },
                actions = {
                    IconButton(onClick = { nav.navigate(SettingsDest) }) { Icon(Icons.Rounded.Settings, stringResource(R.string.settings)) }
                },
            )
            Box(Modifier.weight(1f).padding(bottom = dockClearance() - 12.dp)) { content() }
        }
        Dock(
            items = shown.mapIndexed { i, t -> DockItem(stringResource(t.label), t.icon, core = i == 2) },
            selected = selected,
            onSelect = { i ->
                nav.navigate(shown[i].route) {
                    popUpTo(TodayDest) { saveState = true }
                    launchSingleTop = true
                    restoreState = true
                }
            },
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }
}

private fun androidx.navigation.NavController.navigateStudio(section: app.zuri.android.feature.studio.StudioSection) = navigate(
    when (section) {
        app.zuri.android.feature.studio.StudioSection.CUSTOMERS -> CustomersDest
        app.zuri.android.feature.studio.StudioSection.LEADS -> LeadsDest
        app.zuri.android.feature.studio.StudioSection.DEALS -> DealsDest
        app.zuri.android.feature.studio.StudioSection.PROJECTS -> ProjectsDest
        app.zuri.android.feature.studio.StudioSection.CATALOG -> CatalogDest
        app.zuri.android.feature.studio.StudioSection.SUPPLIERS -> SuppliersDest
    },
)
