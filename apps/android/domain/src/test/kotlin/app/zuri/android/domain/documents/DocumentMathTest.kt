package app.zuri.android.domain.documents

import com.google.common.truth.Truth.assertThat
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.double
import org.junit.Test

/**
 * Parity with the server's computeTotals: document_totals_golden.json was produced by running a
 * verbatim copy of services/api/src/routes/documents.ts computeTotals in Node over 400 random line
 * sets (fractional quantities, discounts and taxes up to 50%) plus half-cent edges.
 */
class DocumentMathTest {
    private val cases = Json.parseToJsonElement(javaClass.classLoader!!.getResource("document_totals_golden.json")!!.readText()).jsonArray

    @Test fun everyGoldenCaseMatchesTheServerToTheCent() {
        assertThat(cases.size).isAtLeast(400)
        cases.forEach { c ->
            val o = c.jsonObject
            val items = o["items"]!!.jsonArray.map { it.jsonObject.toItem() }
            val t = DocumentMath.compute(items)
            assertThat(t.lines).isEqualTo(o["lines"]!!.jsonArray.map { it.jsonPrimitive.long })
            assertThat(t.subtotalCents).isEqualTo(o["subtotal"]!!.jsonPrimitive.long)
            assertThat(t.discountCents).isEqualTo(o["discount"]!!.jsonPrimitive.long)
            assertThat(t.taxCents).isEqualTo(o["tax"]!!.jsonPrimitive.long)
            assertThat(t.totalCents).isEqualTo(o["total"]!!.jsonPrimitive.long)
        }
    }

    @Test fun halvesRoundUpLikeJavaScript() {
        assertThat(DocumentMath.jsRound(0.5)).isEqualTo(1)
        assertThat(DocumentMath.jsRound(2.5)).isEqualTo(3) // Kotlin's roundToLong would give 2
        assertThat(DocumentMath.compute(listOf(LineItem("x", 0.5, 1))).totalCents).isEqualTo(1)
    }

    @Test fun conversionsFollowTheServer() {
        assertThat(DocType.QUOTATION.convertsTo).isEqualTo(DocType.INVOICE)
        assertThat(DocType.INVOICE.convertsTo).isEqualTo(DocType.RECEIPT)
        assertThat(DocType.RECEIPT.convertsTo).isNull()
    }

    private fun JsonObject.toItem() = LineItem(
        "x", this["quantity"]!!.jsonPrimitive.double, this["unitPriceCents"]!!.jsonPrimitive.long,
        this["discountPct"]?.jsonPrimitive?.double, this["taxPct"]?.jsonPrimitive?.double,
    )
}
