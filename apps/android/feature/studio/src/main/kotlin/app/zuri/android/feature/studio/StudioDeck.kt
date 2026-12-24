package app.zuri.android.feature.studio

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.LocalShipping
import androidx.compose.material.icons.rounded.PersonSearch
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.zuri.android.core.ui.theme.Zuri
import app.zuri.android.core.ui.town.glass
import app.zuri.android.core.ui.town.tiltClickable
import kotlinx.coroutines.launch

/** Where each item opens; the shell supplies navigation. */
data class StudioNav(
    val contact: (String) -> Unit, val deal: (String) -> Unit, val project: (String) -> Unit,
    val product: (String) -> Unit, val supplier: (String) -> Unit,
    /** Opens Import, preset to a kind ("customers", "products"…) or everything (null). */
    val import: (String?) -> Unit = {},
)

private data class Page(val section: StudioSection?, val icon: ImageVector, val label: Int)

/**
 * Business Studio as one deck (M10 redesign): a sticky tab strip over pages you swipe between, so the
 * whole business is one gesture apart instead of a stack of screens. The overview's planets and
 * sections jump to their page; every row opens its own detail screen. [workspace] (business
 * workspaces) adds a last page with that workspace's brand and rules.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun StudioDeckRoute(nav: StudioNav, onBack: (() -> Unit)? = null, start: StudioSection? = null, workspace: (@Composable () -> Unit)? = null, onWalkIn: (() -> Unit)? = null) {
    val u = Zuri.town
    val pages = buildList {
        add(Page(null, Icons.Rounded.Dashboard, R.string.studio_overview))
        add(Page(null, Icons.Rounded.Insights, R.string.studio_insights))
        add(Page(StudioSection.CUSTOMERS, Icons.Rounded.Groups, R.string.studio_customers))
        add(Page(StudioSection.LEADS, Icons.Rounded.PersonSearch, R.string.studio_leads))
        add(Page(StudioSection.DEALS, Icons.AutoMirrored.Rounded.TrendingUp, R.string.studio_deals))
        add(Page(StudioSection.PROJECTS, Icons.Rounded.TaskAlt, R.string.studio_projects))
        add(Page(StudioSection.CATALOG, Icons.Rounded.Inventory2, R.string.studio_catalog))
        add(Page(StudioSection.SUPPLIERS, Icons.Rounded.LocalShipping, R.string.studio_suppliers))
        if (workspace != null) add(Page(null, Icons.Rounded.Storefront, R.string.studio_workspace_tab))
    }
    val pager = rememberPagerState(initialPage = pages.indexOfFirst { it.section == start && start != null }.coerceAtLeast(0)) { pages.size }
    val scope = rememberCoroutineScope()
    val strip = rememberLazyListState()
    LaunchedEffect(pager.currentPage) { strip.animateScrollToItem((pager.currentPage - 1).coerceAtLeast(0)) }
    fun go(s: StudioSection) { pages.indexOfFirst { it.section == s }.takeIf { it >= 0 }?.let { scope.launch { pager.animateScrollToPage(it) } } }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 12.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            if (onBack != null) IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.studio_back), tint = u.ink) }
            else androidx.compose.foundation.layout.Spacer(Modifier.width(12.dp))
            Text(stringResource(R.string.studio_title), style = MaterialTheme.typography.headlineSmall, color = u.ink, modifier = Modifier.weight(1f))
            if (onWalkIn != null) {
                Row(
                    Modifier.background(androidx.compose.ui.graphics.Brush.horizontalGradient(app.zuri.android.core.ui.theme.LaunchGradient), RoundedCornerShape(14.dp))
                        .tiltClickable(onClick = onWalkIn).padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.Storefront, null, tint = Color.White, modifier = Modifier.size(16.dp))
                    androidx.compose.foundation.layout.Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.studio_walk_in), style = MaterialTheme.typography.labelLarge, color = Color.White)
                }
                androidx.compose.foundation.layout.Spacer(Modifier.width(8.dp))
            }
            val kind = when (pages.getOrNull(pager.currentPage)?.section) {
                StudioSection.CUSTOMERS, StudioSection.LEADS -> "customers"; StudioSection.CATALOG -> "products"; StudioSection.SUPPLIERS -> "suppliers"
                StudioSection.DEALS -> "deals"; StudioSection.PROJECTS -> "projects"; null -> null
            }
            Row(Modifier.glass(RoundedCornerShape(14.dp)).tiltClickable { nav.import(kind) }.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(androidx.compose.material.icons.Icons.Rounded.FileOpen, null, tint = u.brook, modifier = Modifier.size(16.dp))
                androidx.compose.foundation.layout.Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.studio_import), style = MaterialTheme.typography.labelLarge, color = u.ink)
            }
        }
        LazyRow(
            state = strip, modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            itemsIndexed(pages) { i, p ->
                val on = pager.currentPage == i
                val tint by animateColorAsState(if (on) Color.White else u.inkSoft, label = "tab")
                Row(
                    Modifier
                        .then(if (on) Modifier.background(androidx.compose.ui.graphics.Brush.horizontalGradient(app.zuri.android.core.ui.theme.LaunchGradient), RoundedCornerShape(16.dp)) else Modifier.glass(RoundedCornerShape(16.dp)))
                        .tiltClickable { scope.launch { pager.animateScrollToPage(i) } }
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(p.icon, null, tint = tint, modifier = Modifier.size(18.dp))
                    androidx.compose.foundation.layout.Spacer(Modifier.width(6.dp))
                    Text(stringResource(p.label), style = MaterialTheme.typography.labelLarge, color = tint)
                }
            }
        }
        HorizontalPager(pager, Modifier.fillMaxWidth().weight(1f), beyondViewportPageCount = 1, key = { it }) { i ->
            val p = pages[i]
            CompositionLocalProvider(LocalStudioEmbedded provides true) {
                Box(Modifier.fillMaxSize()) {
                    when (p.section) {
                        null -> if (p.label == R.string.studio_workspace_tab) Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) { workspace?.invoke() }
                            else if (p.label == R.string.studio_insights) InsightsRoute(onOpenContact = nav.contact)
                            else StudioHubRoute(onOpen = ::go, onBack = null, embedded = true, onOpenRecord = { r ->
                                when (r.kind) {
                                    "contacts" -> nav.contact(r.id); "products" -> nav.product(r.id); "suppliers" -> nav.supplier(r.id); "projects" -> nav.project(r.id)
                                    else -> Unit
                                }
                            })
                        StudioSection.CUSTOMERS -> CustomersRoute(onBack = {}, onOpen = nav.contact)
                        StudioSection.LEADS -> LeadsRoute(onBack = {}, onOpen = nav.contact)
                        StudioSection.DEALS -> DealsRoute(onBack = {}, onOpen = nav.deal)
                        StudioSection.PROJECTS -> ProjectsRoute(onBack = {}, onOpen = nav.project)
                        StudioSection.CATALOG -> CatalogRoute(onBack = {}, onOpen = nav.product)
                        StudioSection.SUPPLIERS -> SuppliersRoute(onBack = {}, onOpen = nav.supplier)
                    }
                }
            }
        }
    }
}
