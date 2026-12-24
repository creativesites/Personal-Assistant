package app.zuri.android.shell

import app.zuri.android.core.ui.town.Dock
import app.zuri.android.core.ui.town.DockItem
import app.zuri.android.core.ui.town.dockClearance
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
import androidx.compose.runtime.collectAsState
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
import app.zuri.android.feature.settings.WhatsAppBanner
import app.zuri.android.feature.settings.WhatsAppRoute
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
@Serializable data object MemoryHubDest
@Serializable data class MemoryPersonDest(val id: String, val name: String? = null)
@Serializable data object StudioDest
@Serializable data object DocumentsDest
@Serializable data object WorkspacesDest
@Serializable data class WorkspaceDest(val id: String)
@Serializable data class StudioHubDest(val start: String? = null)
@Serializable data class ContactDest(val id: String)
@Serializable data object DocsHubDest
@Serializable data object CompaniesDest
@Serializable data class ImportDest(val kind: String? = null)
@Serializable data class DocDest(val id: String, val send: Boolean = false)
@Serializable data class DocEditDest(val id: String? = null, val type: String? = null, val contactId: String? = null, val contactName: String? = null, val dealId: String? = null)
@Serializable data class DocPdfDest(val id: String)
@Serializable data class DealDest(val id: String)
@Serializable data class ProductDest(val id: String)
@Serializable data class SupplierDest(val id: String)
@Serializable data class ProjectDest(val id: String)
@Serializable data object ContextLedgerDest
@Serializable data object CloudDest
@Serializable data object WhatsAppDest
@Serializable data object NetworkDest
@Serializable data object NudgesDest
@Serializable data object NoticesDest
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
    onOpenTown: () -> Unit = {},
    onWalkStudio: () -> Unit = {},
    onWalkLife: () -> Unit = {},
    onWalkGrove: () -> Unit = {},
) {
    val nav = rememberNavController()
    // Home-screen shortcuts (M14): only reached once unlocked, since the shell exists only then.
    val launch by app.zuri.android.system.LaunchTarget.pending.collectAsState()
    androidx.compose.runtime.LaunchedEffect(launch) {
        when (launch) {
            "documents" -> nav.navigate(DocEditDest(type = "invoice"))
            "documents-home" -> nav.navigate(DocsHubDest)
            "chats" -> nav.navigate(InboxDest) {
                popUpTo(TodayDest) { saveState = true }
                launchSingleTop = true
                restoreState = true
            }
            "nudges" -> nav.navigate(NudgesDest) { launchSingleTop = true }
            "memory" -> nav.navigate(MemoryHubDest)
            "studio" -> nav.navigate(StudioHubDest())
            "customers", "leads", "deals", "projects", "catalog", "suppliers" -> nav.navigate(StudioHubDest(launch?.uppercase()))
            "ask" -> nav.navigate(AskDest) { launchSingleTop = true }
            "goals" -> nav.navigate(GoalsDest)
            "calendar" -> nav.navigate(TrajectoryDest)
            "timeline" -> nav.navigate(TimelineDest)
            "notes" -> nav.navigate(NotesDest)
            "people" -> nav.navigate(PeopleDest) { launchSingleTop = true }
            "notices" -> nav.navigate(NoticesDest)
        }
        app.zuri.android.system.LaunchTarget.pending.value = null
    }
    // A chat asked for from the town.
    val chat by app.zuri.android.system.LaunchTarget.chat.collectAsState()
    androidx.compose.runtime.LaunchedEffect(chat) {
        chat?.let { nav.navigate(ConversationDest(it)) { launchSingleTop = true } }
        app.zuri.android.system.LaunchTarget.chat.value = null
    }
    var switcherOpen by rememberSaveable { mutableStateOf(false) }

    NavHost(nav, startDestination = TodayDest) {
        composable<TodayDest> {
            RootFrame(nav, state, { switcherOpen = true }) {
                TodayRoute(
                    onOpenPrivacy = { nav.navigate(PrivacyDest) }, onOpenSources = { nav.navigate(SourcesDest) }, onOpenMemory = { nav.navigate(MemoryDest) },
                    onOpenConversation = { nav.navigate(ConversationDest(it.value)) },
                    onOpenTown = onOpenTown,
                )
            }
        }
        composable<InboxDest> {
            RootFrame(nav, state, { switcherOpen = true }) {
                InboxRoute(onOpenConversation = { nav.navigate(ConversationDest(it.value)) }, onOpenSources = { nav.navigate(SourcesDest) })
            }
        }
        composable<ConversationDest> { Detail { ConversationRoute(onBack = { nav.popBackStack() }) } }
        composable<PeopleDest> { RootFrame(nav, state, { switcherOpen = true }) { app.zuri.android.feature.people.OrbitsRoute(onOpenConversation = { nav.navigate(ConversationDest(it.value)) }, onOpenNetwork = { nav.navigate(NetworkDest) }, onOpenNudges = { nav.navigate(NudgesDest) }) } }
        composable<AskDest> { RootFrame(nav, state, { switcherOpen = true }) { AskRoute(onOpenSource = { nav.navigate(ConversationDest(it.value)) }) } }
        composable<MoreDest> {
            RootFrame(nav, state, { switcherOpen = true }) {
                MoreTab(onSettings = { nav.navigate(SettingsDest) }, onPrivacy = { nav.navigate(PrivacyDest) }, onSecurity = { nav.navigate(SecurityDest) }, onModels = { nav.navigate(ModelsDest) }, onMemory = { nav.navigate(MemoryHubDest) },
                    onCalendar = { nav.navigate(TrajectoryDest) }, onGoals = { nav.navigate(GoalsDest) }, onTimeline = { nav.navigate(TimelineDest) }, onNotes = { nav.navigate(NotesDest) },
                    onStudio = { nav.navigate(StudioHubDest()) }, onWhatsApp = { nav.navigate(WhatsAppDest) }, onNotices = { nav.navigate(NoticesDest) }, onNudges = { nav.navigate(NudgesDest) }, onDocuments = { nav.navigate(DocsHubDest) }, onCompanies = { nav.navigate(CompaniesDest) })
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
                    onOpenWhatsApp = { nav.navigate(WhatsAppDest) },
                    onOpenNotices = { nav.navigate(NoticesDest) },
                )
            }
        }
        composable<StudioDest> {
            RootFrame(nav, state, { switcherOpen = true }) {
                // Business workspace: the whole Studio as one deck; this workspace's brand and rules are its last page.
                app.zuri.android.feature.studio.StudioDeckRoute(
                    nav = studioNav(nav), onWalkIn = onWalkStudio,
                    workspace = {
                        StudioRoute(
                            onOpenWorkspace = { nav.navigate(WorkspaceDest(it.value)) }, onOpenMemory = { nav.navigate(MemoryDest) },
                            onOpenModels = { nav.navigate(ModelsDest) }, onOpenPrivacy = { nav.navigate(PrivacyDest) }, onOpenSources = { nav.navigate(SourcesDest) },
                            embedded = true,
                        )
                    },
                )
            }
        }
        composable<StudioHubDest> { entry ->
            Detail {
                app.zuri.android.feature.studio.StudioDeckRoute(
                    nav = studioNav(nav), onBack = { nav.popBackStack() }, onWalkIn = onWalkStudio,
                    start = entry.toRoute<StudioHubDest>().start?.let { s -> app.zuri.android.feature.studio.StudioSection.entries.firstOrNull { it.name == s } },
                )
            }
        }
        composable<ContactDest> {
            Detail {
                app.zuri.android.feature.studio.ContactDetailRoute(
                    onBack = { nav.popBackStack() }, onOpenChat = { nav.navigate(ConversationDest(it)) }, onOpenDeal = { nav.navigate(DealDest(it)) },
                    onNewDoc = { type, cid, name, deal -> nav.navigate(DocEditDest(type = type, contactId = cid, contactName = name, dealId = deal)) }, onOpenDoc = { nav.navigate(DocDest(it)) },
                )
            }
        }
        composable<DealDest> {
            Detail {
                app.zuri.android.feature.studio.DealDetailRoute(
                    onBack = { nav.popBackStack() }, onOpenContact = { nav.navigate(ContactDest(it)) }, onOpenProject = { nav.navigate(StudioHubDest("PROJECTS")) },
                    onNewDoc = { type, cid, name, deal -> nav.navigate(DocEditDest(type = type, contactId = cid, contactName = name, dealId = deal)) },
                )
            }
        }
        composable<ProductDest> { Detail { app.zuri.android.feature.studio.ProductDetailRoute(onBack = { nav.popBackStack() }) } }
        composable<SupplierDest> { Detail { app.zuri.android.feature.studio.SupplierDetailRoute(onBack = { nav.popBackStack() }) } }
        composable<ProjectDest> { Detail { app.zuri.android.feature.studio.ProjectRoute(onBack = { nav.popBackStack() }) } }
        composable<DocumentsDest> {
            RootFrame(nav, state, { switcherOpen = true }) {
                app.zuri.android.feature.documents.DocumentsHomeRoute(onOpen = { nav.navigate(DocDest(it)) }, onNew = { nav.navigate(DocEditDest(type = it.wire)) }, onCompanies = { nav.navigate(CompaniesDest) })
            }
        }
        composable<DocsHubDest> { Detail { app.zuri.android.feature.documents.DocumentsHomeRoute(onOpen = { nav.navigate(DocDest(it)) }, onNew = { nav.navigate(DocEditDest(type = it.wire)) }, onBack = { nav.popBackStack() }, onCompanies = { nav.navigate(CompaniesDest) }) } }
        composable<DocDest> {
            Detail {
                app.zuri.android.feature.documents.DocumentRoute(
                    onBack = { nav.popBackStack() }, onOpenDoc = { nav.navigate(DocDest(it)) }, onEdit = { nav.navigate(DocEditDest(id = it)) }, onPdf = { nav.navigate(DocPdfDest(it)) },
                    onOpenContact = { nav.navigate(ContactDest(it)) },
                )
            }
        }
        composable<DocEditDest> {
            Detail {
                app.zuri.android.feature.documents.EditorRoute(onBack = { nav.popBackStack() }, onSaved = { id, send -> nav.popBackStack(); nav.navigate(DocDest(id, send)) })
            }
        }
        composable<ImportDest> { Detail { app.zuri.android.feature.studio.ImportRoute(onBack = { nav.popBackStack() }) } }
        composable<CompaniesDest> { Detail { app.zuri.android.feature.documents.CompaniesRoute(onBack = { nav.popBackStack() }) } }
        composable<DocPdfDest> { Detail { app.zuri.android.feature.documents.PdfRoute(onBack = { nav.popBackStack() }) } }
        composable<WorkspacesDest> { Detail { WorkspacesRoute(onBack = { nav.popBackStack() }, onOpen = { nav.navigate(WorkspaceDest(it.value)) }) } }
        composable<WorkspaceDest> { entry -> Detail { WorkspaceSettingsRoute(id = entry.toRoute<WorkspaceDest>().id, onBack = { nav.popBackStack() }) } }
        composable<TrajectoryDest> { Detail { app.zuri.android.feature.life.TrajectoryRoute(onBack = { nav.popBackStack() }, onOpenConversation = { nav.navigate(ConversationDest(it.value)) }) } }
        composable<GoalsDest> { Detail { app.zuri.android.feature.life.GoalsRoute(onBack = { nav.popBackStack() }, onWalkIn = onWalkLife) } }
        composable<TimelineDest> { Detail { app.zuri.android.feature.life.TimelineRoute(onBack = { nav.popBackStack() }) } }
        composable<NotesDest> { Detail { app.zuri.android.feature.life.NotesRoute(onBack = { nav.popBackStack() }) } }
        composable<AiSettingsDest> { Detail { app.zuri.android.feature.settings.AiSettingsRoute(onBack = { nav.popBackStack() }) } }
        composable<NetworkDest> { Detail { app.zuri.android.feature.people.NetworkRoute(onBack = { nav.popBackStack() }, onOpenConversation = { nav.navigate(ConversationDest(it.value)) }) } }
        composable<NudgesDest> { Detail { app.zuri.android.feature.people.NudgesRoute(onBack = { nav.popBackStack() }, onOpenContact = { nav.navigate(ContactDest(it)) }) } }
        composable<NoticesDest> { Detail { app.zuri.android.feature.settings.NoticesRoute(onBack = { nav.popBackStack() }) } }
        composable<CloudDest> { Detail { CloudRoute(onBack = { nav.popBackStack() }) } }
        composable<WhatsAppDest> { Detail { WhatsAppRoute(onBack = { nav.popBackStack() }, onSignIn = { nav.navigate(CloudDest) }) } }
        composable<ContextLedgerDest> { Detail { ContextLedgerRoute(onBack = { nav.popBackStack() }) } }
        composable<SecurityDest> { Detail { SecurityRoute(onBack = { nav.popBackStack() }) } }
        composable<PrivacyDest> { Detail { PrivacyCenterRoute(onBack = { nav.popBackStack() }, onOpenLedger = { nav.navigate(LedgerDest) }, onOpenContextLedger = { nav.navigate(ContextLedgerDest) }) } }
        composable<ModelsDest> { Detail { ModelsRoute(onBack = { nav.popBackStack() }, onOpenLedger = { nav.navigate(LedgerDest) }) } }
        composable<MemoryHubDest> {
            Detail {
                app.zuri.android.feature.memory.MemoryHubRoute(
                    onBack = { nav.popBackStack() }, onOpenChat = { nav.navigate(ConversationDest(it)) },
                    onOpenPerson = { id, name -> nav.navigate(MemoryPersonDest(id, name)) }, onOpenLocal = { nav.navigate(MemoryDest) },
                    onWalkIn = onWalkGrove,
                )
            }
        }
        composable<MemoryPersonDest> { Detail { app.zuri.android.feature.memory.PersonMemoryRoute(onBack = { nav.popBackStack() }, onOpenChat = { nav.navigate(ConversationDest(it)) }) } }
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
            // Shown only when a link that used to work has dropped.
            WhatsAppBanner(onOpen = { nav.navigate(WhatsAppDest) })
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

private fun studioNav(nav: androidx.navigation.NavController) = app.zuri.android.feature.studio.StudioNav(
    contact = { nav.navigate(ContactDest(it)) }, deal = { nav.navigate(DealDest(it)) }, project = { nav.navigate(ProjectDest(it)) },
    product = { nav.navigate(ProductDest(it)) }, supplier = { nav.navigate(SupplierDest(it)) },
    import = { nav.navigate(ImportDest(it)) },
)
