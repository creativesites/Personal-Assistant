package app.zuri.android.feature.studio

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import app.zuri.android.core.ui.theme.ZuriTheme
import app.zuri.android.core.ui.town.TownBackground
import app.zuri.android.domain.business.OrderStage
import app.zuri.android.domain.business.PurchaseOrder
import app.zuri.android.domain.business.SupplierItem
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class PurchaseOrderScreenshotTest {
    @get:Rule val compose = createComposeRule()

    private val orders = listOf(
        PurchaseOrder("d2", "PO-4", "s1", OrderStage.DRAFT, 42_000, "ZMW", listOf("6 × Cooking oil 2L"), "2026-01-03T10:00:00Z"),
        PurchaseOrder("d1", "PO-3", "s1", OrderStage.ORDERED, 125_000, "ZMW", listOf("10 × Sugar 1kg", "4 × Flour 5kg"), "2026-01-02T10:00:00Z"),
    )

    @Test fun ordersLight() {
        compose.setContent { ZuriTheme(darkTheme = false) { TownBackground { Column { PurchaseOrders(orders, false, null, {}, {}) } } } }
        compose.onRoot().captureRoboImage("src/test/screenshots/purchase_orders_light.png")
    }

    @Test fun orderFormDark() {
        compose.setContent {
            ZuriTheme(darkTheme = true) { TownBackground { OrderForm(listOf(SupplierItem("p1", "Sugar 1kg", 2_500, 3)), emptyList(), false, null) { _, _ -> } } }
        }
        compose.onRoot().captureRoboImage("src/test/screenshots/purchase_order_form_dark.png")
    }
}
