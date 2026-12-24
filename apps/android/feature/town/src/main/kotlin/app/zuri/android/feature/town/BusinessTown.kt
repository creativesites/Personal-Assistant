package app.zuri.android.feature.town

import app.zuri.android.core.common.ZuriLog
import app.zuri.android.domain.business.BusinessStudio
import app.zuri.android.domain.business.DealStage
import app.zuri.android.domain.business.Loaded
import app.zuri.android.domain.business.ProjectStatus
import app.zuri.android.domain.documents.DocStatus
import app.zuri.android.domain.documents.Documents
import java.util.Locale
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/**
 * The figures on Business Bay's buildings: counts and totals only, no names. A part that couldn't be
 * read is left out, so its building says nothing rather than showing a made-up zero.
 */
class BusinessTown @Inject constructor(private val studio: BusinessStudio, private val documents: Documents) {

    suspend fun json(): String = coroutineScope {
        val pulse = async { load("pulse") { studio.pulse() } }
        val customers = async { load("customers") { studio.customers() } }
        val leads = async { load("leads") { studio.leads() } }
        val deals = async { load("deals") { studio.deals() } }
        val projects = async { load("projects") { studio.projects() } }
        val suppliers = async { load("suppliers") { studio.suppliers() } }
        val bundles = async { load("bundles") { studio.bundles() } }
        val docs = async { load("documents") { documents.list() } }
        val all = listOf(pulse, customers, leads, deals, projects, suppliers, bundles, docs).map { it.await() }
        buildJsonObject {
            put("connected", all.none { it is Loaded.NotConnected })
            customers.await().value()?.let { list ->
                putJsonObject("customers") {
                    put("count", list.size); put("atRisk", list.count { it.atRisk }); put("owed", money(list.sumOf { it.outstandingCents }))
                }
            }
            leads.await().value()?.let { list ->
                putJsonObject("leads") { put("count", list.size); put("needsReply", list.count { it.needsReply }) }
            }
            deals.await().value()?.let { list ->
                val open = list.filter { it.stage != DealStage.WON && it.stage != DealStage.LOST }
                putJsonObject("deals") { put("open", open.size); put("value", money(open.sumOf { it.valueCents ?: 0 })) }
            }
            projects.await().value()?.let { list ->
                val active = list.filter { it.status == ProjectStatus.ACTIVE }
                putJsonObject("projects") { put("active", active.size); put("overdue", active.sumOf { it.overdueTasks }) }
            }
            pulse.await().value()?.let { p ->
                putJsonObject("catalog") { put("count", p.products); put("low", p.lowStock); put("out", p.outOfStock) }
                putJsonObject("money") {
                    put("collected", money(p.cashCollectedCents)); put("owed", money(p.outstandingCents))
                    put("collectedCents", p.cashCollectedCents); put("owedCents", p.outstandingCents)
                }
            }
            suppliers.await().value()?.let { list -> putJsonObject("suppliers") { put("count", list.size) } }
            docs.await().value()?.let { list ->
                putJsonObject("documents") {
                    put("unpaid", list.count { it.status in UNPAID && it.type.wire == "invoice" })
                    put("drafts", list.count { it.status == DocStatus.DRAFT })
                }
            }
            bundles.await().value()?.let { put("suggestions", it.size) }
        }.toString()
    }

    private suspend fun <T> load(what: String, block: suspend () -> Loaded<T>): Loaded<T> = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        ZuriLog.w("Town", "business_${what}_failed", "error" to e.javaClass.simpleName)
        Loaded.Failed(e.javaClass.simpleName)
    }

    private fun <T> Loaded<T>.value(): T? = (this as? Loaded.Ok)?.value

    internal companion object {
        val UNPAID = setOf(DocStatus.SENT, DocStatus.VIEWED, DocStatus.DOWNLOADED, DocStatus.ACCEPTED)

        /** K850, K8.4k, K1.2m: short enough for a sign. */
        fun money(cents: Long): String {
            val k = cents / 100.0
            fun short(v: Double, unit: String) = "K" + String.format(Locale.US, "%.1f", v).removeSuffix(".0") + unit
            return when {
                k >= 1_000_000 -> short(k / 1_000_000, "m")
                k >= 1_000 -> short(k / 1_000, "k")
                else -> "K" + k.toLong()
            }
        }
    }
}
