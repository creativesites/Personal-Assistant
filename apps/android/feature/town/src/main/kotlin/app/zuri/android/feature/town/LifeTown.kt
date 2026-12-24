package app.zuri.android.feature.town

import app.zuri.android.core.common.Clock
import app.zuri.android.core.common.ZuriLog
import app.zuri.android.domain.business.Loaded
import app.zuri.android.domain.cloud.Relations
import app.zuri.android.domain.context.ActiveContextProvider
import app.zuri.android.domain.memory.MemoryHub
import app.zuri.android.domain.people.GoalStatus
import app.zuri.android.domain.people.Goals
import app.zuri.android.domain.people.HealthTrend
import app.zuri.android.domain.people.LifeTimeline
import app.zuri.android.domain.people.Notes
import app.zuri.android.domain.people.Relationships
import app.zuri.android.domain.people.Trajectory
import app.zuri.android.domain.workspace.WorkspaceId
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

/**
 * The figures on Life Hills and Memory Grove: counts and percentages only, never titles, names or
 * words. A part that couldn't be read is left out, so its building says nothing.
 */
class LifeTown @Inject constructor(
    private val context: ActiveContextProvider,
    private val goals: Goals,
    private val trajectory: Trajectory,
    private val timeline: LifeTimeline,
    private val notes: Notes,
    private val relationships: Relationships,
    private val memory: MemoryHub,
    private val relations: Relations,
    private val clock: Clock,
) {
    suspend fun figures(): JsonObject = coroutineScope {
        val ids: List<WorkspaceId> = withTimeoutOrNull(WAIT) { context.active.filterNotNull().first() }?.ids?.toList().orEmpty()
        val now = clock.nowMillis()
        val parts = listOf(
            async {
                part("goals") {
                    val all = goals.observe(ids).first()
                    val active = all.filter { it.status == GoalStatus.ACTIVE }
                    buildJsonObject {
                        put("active", active.size)
                        put("achieved", all.count { it.status == GoalStatus.ACHIEVED })
                        putJsonArray("progress") { active.take(5).forEach { add(kotlinx.serialization.json.JsonPrimitive(it.progress)) } }
                    }
                }
            },
            async { part("calendar") { val week = trajectory.observe(ids, now, now + 7 * DAY).first().size; buildJsonObject { put("week", week) } } },
            async { part("timeline") { val recent = timeline.observe(ids, now - 30 * DAY).first().size; buildJsonObject { put("recent", recent) } } },
            async {
                part("notes") {
                    val all = notes.observe(ids).first()
                    buildJsonObject { put("count", all.size); put("pinned", all.count { it.pinned }) }
                }
            },
            async {
                part("people") {
                    val all = relationships.observe(ids).first()
                    buildJsonObject { put("count", all.size); put("quiet", all.count { it.trend == HealthTrend.DECLINING }) }
                }
            },
            async {
                part("tree") {
                    (memory.feed() as? Loaded.Ok)?.value?.let { feed -> buildJsonObject { put("count", feed.size); put("owed", feed.count { it.owed }) } }
                }
            },
            async { part("nudgehouse") { (relations.nudges() as? Loaded.Ok)?.value?.let { buildJsonObject { put("count", it.size) } } } },
            async { part("notices") { (relations.notices() as? Loaded.Ok)?.value?.let { list -> buildJsonObject { put("unread", list.count { !it.read }) } } } },
        ).awaitAll()
        JsonObject(parts.filterNotNull().toMap())
    }

    private suspend fun part(name: String, block: suspend () -> JsonObject?): Pair<String, JsonObject>? = try {
        withTimeoutOrNull(WAIT) { block() }?.let { name to it }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        ZuriLog.w("Town", "life_${name}_failed", "error" to e.javaClass.simpleName)
        null
    }

    private companion object {
        const val DAY = 86_400_000L
        const val WAIT = 20_000L
    }
}
