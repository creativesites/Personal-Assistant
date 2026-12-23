package app.zuri.android.engine.sync

import app.zuri.android.domain.business.OrderStage
import com.google.common.truth.Truth.assertThat
import kotlinx.serialization.json.Json
import org.junit.Test

class PurchaseOrderParseTest {
    @Test fun purchaseOrders() {
        val o = parsePurchaseOrders(
            Json.parseToJsonElement(
                """{"documents":[{"id":"d1","documentNumber":"PO-3","supplierId":"s1","status":"sent","totalCents":125000,"currency":"ZMW",
                "structuredData":{"items":[{"description":"Sugar 1kg","quantity":10}]},"createdAt":"2026-01-02T10:00:00Z"},
                {"id":"d2","documentNumber":"PO-4","status":"accepted","totalCents":0}]}""",
            ),
        )
        assertThat(o[0].stage).isEqualTo(OrderStage.ORDERED)
        assertThat(o[0].lines).containsExactly("10 × Sugar 1kg")
        assertThat(o[0].totalCents).isEqualTo(125_000)
        assertThat(o[1].stage).isEqualTo(OrderStage.RECEIVED)
    }
}
