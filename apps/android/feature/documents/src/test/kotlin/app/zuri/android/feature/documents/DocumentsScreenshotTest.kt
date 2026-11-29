package app.zuri.android.feature.documents

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import app.zuri.android.core.ui.theme.ZuriTheme
import app.zuri.android.core.ui.universe.SpaceBackground
import app.zuri.android.domain.documents.DocStatus
import app.zuri.android.domain.documents.DocType
import app.zuri.android.domain.documents.Document
import app.zuri.android.domain.documents.DocumentMath
import app.zuri.android.domain.documents.LineItem
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Documents in both skies. Every client, number and figure is invented. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class DocumentsScreenshotTest {
    @get:Rule val compose = createComposeRule()

    private fun doc(id: String, type: DocType, status: DocStatus, client: String, items: List<LineItem>, number: String, due: String? = null, paidAt: String? = null): Document {
        val t = DocumentMath.compute(items)
        return Document(id, type, number, "", status, 1, "ZMW", t.subtotalCents, t.discountCents, t.taxCents, t.totalCents, items, emptyList(),
            "Thank you for your business.", null, null, due, "c-$id", client, null, hasPdf = true, shareToken = "tok", aiGenerated = false, aiSummary = null, templateId = null, businessProfileId = null, sourceDocumentId = null,
            createdAt = "2026-11-20T08:00:00Z", sentAt = null, viewedAt = null, paidAt = paidAt)
    }

    private val uniforms = listOf(LineItem("School uniform, size 8", 10.0, 25_000, taxPct = 16.0), LineItem("Name embroidery", 10.0, 3_500, discountPct = 10.0, taxPct = 16.0))
    private val docs = listOf(
        doc("1", DocType.QUOTATION, DocStatus.VIEWED, "Chilufya Banda", uniforms, "QUO-0042"),
        doc("2", DocType.INVOICE, DocStatus.SENT, "Kabwe Motors", listOf(LineItem("Fleet service, 4 vans", 4.0, 120_000)), "INV-0107", due = "2026-11-25"),
        doc("3", DocType.INVOICE, DocStatus.PAID, "Lusaka Bakers", listOf(LineItem("Logo refresh", 1.0, 900_000)), "INV-0105", paidAt = java.time.LocalDate.now().toString()),
        doc("4", DocType.PROPOSAL, DocStatus.DRAFT, "Mwale Events", emptyList(), "PRO-0003"),
    )

    private fun shot(name: String, dark: Boolean, content: @androidx.compose.runtime.Composable () -> Unit) {
        compose.setContent { ZuriTheme(darkTheme = dark) { SpaceBackground { content() } } }
        compose.onRoot().captureRoboImage("src/test/screenshots/$name.png")
    }

    @Test fun homeDark() = shot("docs_home_dark", true) { DocumentsHomeContent(DocsUi.Ready(docs), {}, {}, {}, null, {}) }
    @Test fun homeLight() = shot("docs_home_light", false) { DocumentsHomeContent(DocsUi.Ready(docs), {}, {}, {}, null, {}) }
    @Test fun paperDark() = shot("docs_paper_dark", true) { PaperPreview(docs[0], Modifier.fillMaxWidth().padding(20.dp)) }
}
