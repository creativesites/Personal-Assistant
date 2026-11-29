package app.zuri.android.feature.studio

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import app.zuri.android.core.ui.theme.ZuriTheme
import app.zuri.android.core.ui.universe.SpaceBackground
import app.zuri.android.domain.business.ActionBundle
import app.zuri.android.domain.business.Budget
import app.zuri.android.domain.business.BusinessPulse
import app.zuri.android.domain.business.Customer
import app.zuri.android.domain.business.CustomerTier
import app.zuri.android.domain.business.Deal
import app.zuri.android.domain.business.DealStage
import app.zuri.android.domain.business.Milestone
import app.zuri.android.domain.business.NoticedEvent
import app.zuri.android.domain.business.Product
import app.zuri.android.domain.business.ProjectDetail
import app.zuri.android.domain.business.ProjectStatus
import app.zuri.android.domain.business.ProjectSummary
import app.zuri.android.domain.business.ProjectTask
import app.zuri.android.domain.business.StockAlert
import app.zuri.android.domain.business.TimeEntry
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Business Studio in both skies. All names and figures are invented. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class StudioScreenshotTest {
    @get:Rule val compose = createComposeRule()

    private fun shot(name: String, dark: Boolean, content: @androidx.compose.runtime.Composable () -> Unit) {
        compose.setContent { ZuriTheme(darkTheme = dark) { SpaceBackground { content() } } }
        compose.onRoot().captureRoboImage("src/test/screenshots/$name.png")
    }

    private val hub = Hub(
        BusinessPulse(1_845_000, 420_000, 3_120_000, 31.5, 42, 3, 1, 6,
            listOf(StockAlert("p1", "Brake pads", 2, 5), StockAlert("p2", "Engine oil 5L", 0, 8)), emptyList()),
        listOf(ActionBundle("b1", "Chilufya Banda", "Order for 10 school uniforms, size 8", listOf(
            app.zuri.android.domain.business.BundleAction("create_deal", listOf("c1", "p9", "School uniform", "10")),
            app.zuri.android.domain.business.BundleAction("reserve_stock", listOf("p9", "School uniform", "10"), listOf(0)),
            app.zuri.android.domain.business.BundleAction("generate_document", listOf("quotation", "c1", "10 uniforms"), listOf(1)),
        ), 0.86, "2026-11-29T08:00:00Z")),
        listOf(
            NoticedEvent("e1", "payment_posted", 0.95, listOf("Paid INV-104 in full"), "Mwila Phiri", "2026-11-29T07:00:00Z", false),
            NoticedEvent("e2", "unmet_demand_alert", 0.88, listOf("Three people asked for solar lamps this week"), null, "2026-11-28T15:00:00Z", false),
        ),
    )

    private val deals = listOf(
        Deal("d1", "c1", "Chilufya Banda", "School uniforms term 1", DealStage.PROPOSAL, 1_250_000, "ZMW", 60, "2026-12-10", null),
        Deal("d2", "c2", "Kabwe Motors", "Fleet servicing", DealStage.NEGOTIATION, 4_800_000, "ZMW", 75, "2026-12-03", null),
        Deal("d3", "c3", "Mwila Phiri", "Shop signage", DealStage.DISCOVERY, 350_000, "ZMW", 30, null, null),
        Deal("d4", "c4", "Lusaka Bakers", "Logo refresh", DealStage.WON, 900_000, "ZMW", 100, null, null),
    )

    private val project = ProjectDetail(
        ProjectSummary("pr1", "Kabwe Motors fleet service", "Kabwe Motors", ProjectStatus.ACTIVE, "2026-12-15", 5, 2, 1, 1, 5_000_000, "ZMW"),
        listOf(
            ProjectTask("t1", "Collect vehicle list", true, "done", null, null),
            ProjectTask("t2", "Order filters", true, "done", null, null),
            ProjectTask("t3", "Service vans 1–4", false, "in_progress", "2026-12-02", "high"),
            ProjectTask("t4", "Send invoice", false, "todo", "2026-12-16", null),
        ),
        listOf(Milestone("m1", "First four vans done", "2026-12-05", false, 2_000_000, "ZMW", true, false)),
        listOf(TimeEntry("te1", "2026-11-28T08:00:00Z", "2026-11-28T11:30:00Z", 210, null)),
        Budget(5_000_000, "ZMW", 2_000_000, 1_500_000, 600_000, 210),
    )

    private val products = listOf(
        Product("p1", "Brake pads", "Parts", "product", "active", 45_000, "ZMW", 2, 2, 5, 10, true, 28.0),
        Product("p2", "Engine oil 5L", "Fluids", "product", "active", 62_000, "ZMW", 14, 14, 8, null, true, 22.0),
        Product("p3", "Full service", "Services", "service", "active", 150_000, "ZMW", null, null, null, null, false, null),
    )

    @Test fun hubDark() = shot("studio_hub_dark", true) { StudioHubContent(Ui.Ready(hub), {}, null) }
    @Test fun hubLight() = shot("studio_hub_light", false) { StudioHubContent(Ui.Ready(hub), {}, null) }
    @Test fun dealsDark() = shot("studio_deals_dark", true) { DealsContent(Ui.Ready(deals), {}, {}, onMove = { _, _ -> }) }
    @Test fun projectDark() = shot("studio_project_dark", true) { ProjectContent(Ui.Ready(project), false, {}, {}, { _, _ -> }, {}, {}, {}) }
    @Test fun projectLight() = shot("studio_project_light", false) { ProjectContent(Ui.Ready(project), false, {}, {}, { _, _ -> }, {}, {}, {}) }
    @Test fun catalogDark() = shot("studio_catalog_dark", true) { CatalogContent(Ui.Ready(products), false, {}, {}, onMove = { _, _, _, _, _ -> }) }
    @Test fun customersLight() = shot("studio_customers_light", false) {
        CustomersContent(Ui.Ready(listOf(
            Customer("c2", "Kabwe Motors", "Kabwe Motors Ltd", 9_800_000, 400_000, 7, listOf("Full service"), "2026-11-20", CustomerTier.GOLD, false, 82),
            Customer("c1", "Chilufya Banda", null, 2_100_000, 0, 3, emptyList(), "2026-10-02", CustomerTier.SILVER, true, 54),
        )), {}, {})
    }
    @Test fun leadsDark() = shot("studio_leads_dark", true) {
        LeadsContent(Ui.Ready(listOf(
            app.zuri.android.domain.business.Lead("l1", "Natasha Mwale", "Mwale Events", "proposal", 82, "lead", null, "Send the revised quote", true, 70),
            app.zuri.android.domain.business.Lead("l2", "Bwalya Tembo", null, "contacted", 48, "lead", null, null, false, 55),
        ), cachedAt = 1_764_400_000_000), {}, {}, onMove = { _, _ -> })
    }
    @Test fun notConnected() = shot("studio_not_connected_dark", true) { StudioHubContent(Ui.NotConnected, {}, null) }
}
