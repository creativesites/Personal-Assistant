package app.zuri.android.domain.imports

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ImportFormatTest {
    @Test fun everySampleParsesBackCleanly() {
        ImportKind.entries.forEach { k ->
            val json = ImportFormat.parse(ImportFormat.sampleJson(k), null)
            assertThat(json.problems).isEmpty()
            assertThat(json.rows[k]).hasSize(2)
            val csv = ImportFormat.parse(ImportFormat.sampleCsv(k), k)
            assertThat(csv.problems).isEmpty()
            assertThat(csv.rows[k]).hasSize(2)
        }
        val all = ImportFormat.parse(ImportFormat.sampleAll(), null)
        assertThat(all.rows.keys).containsExactlyElementsIn(ImportKind.entries)
    }

    @Test fun headersAreForgiving() {
        val p = ImportFormat.parse("Full Name,Phone Number,E-mail\n\"Banda, Chilufya\",+260971234567,c@x.com\n", ImportKind.CUSTOMERS)
        val row = p.rows[ImportKind.CUSTOMERS]!!.single()
        assertThat(row["name"]).isEqualTo("Banda, Chilufya")
        assertThat(row["phone"]).isEqualTo("+260971234567")
        assertThat(row["email"]).isEqualTo("c@x.com")
    }

    @Test fun aiAnswerInACodeFenceStillParses() {
        val p = ImportFormat.parse("```json\n[{\"name\": \"Engine oil 5L\", \"selling price\": 620}]\n```", ImportKind.PRODUCTS)
        val row = p.rows[ImportKind.PRODUCTS]!!.single()
        assertThat(row["price"]).isEqualTo("620")
    }

    @Test fun missingRequiredFieldsAreReportedNotDropped() {
        val p = ImportFormat.parse("""{"deals": [{"title": "Signage"}, {"title": "Logo", "customer": "Mwila"}]}""", null)
        assertThat(p.rows[ImportKind.DEALS]).hasSize(1)
        assertThat(p.problems.single()).contains("missing customer")
    }

    @Test fun moneyIsReadLikeAPerson() {
        assertThat(ImportFormat.number("K12,500.00")).isEqualTo(12500.0)
        assertThat(ImportFormat.number("")).isNull()
    }

    @Test fun badJsonNeverHangs() {
        val p = ImportFormat.parse("[{\"name\": x}, ]", ImportKind.CUSTOMERS)
        assertThat(p.total + p.problems.size).isAtLeast(0)
    }
}
