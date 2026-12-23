package app.zuri.android.feature.town

import android.content.Context
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

interface TownMemory {
    val day: StateFlow<TownDay>
    fun update(change: (TownDay) -> TownDay)
}

class InMemoryTownMemory(initial: TownDay = TownDay()) : TownMemory {
    private val state = MutableStateFlow(initial)
    override val day: StateFlow<TownDay> = state
    @Synchronized override fun update(change: (TownDay) -> TownDay) { state.value = change(state.value) }
}

/** Kept in the app's private preferences, which are excluded from backup and device transfer. */
@Singleton
class PrefsTownMemory @Inject constructor(@ApplicationContext context: Context) : TownMemory {
    private val prefs = context.getSharedPreferences("zuri_town", Context.MODE_PRIVATE)
    private val state = MutableStateFlow(decode(prefs.getString(KEY, null)))
    override val day: StateFlow<TownDay> = state

    @Synchronized override fun update(change: (TownDay) -> TownDay) {
        val next = change(state.value)
        if (next == state.value) return
        state.value = next
        prefs.edit().putString(KEY, encode(next)).apply()
    }

    internal companion object {
        private const val KEY = "day"

        fun encode(d: TownDay): String = buildJsonObject {
            put("date", d.date)
            put("garden", d.garden)
            putJsonArray("doors") { d.doors.forEach { addJsonObject { put("id", it.id); put("since", it.since) } } }
            putJsonObject("done") { d.done.forEach { (id, at) -> put(id, at) } }
            putJsonArray("skipped") { d.skipped.forEach { add(JsonPrimitive(it)) } }
        }.toString()

        fun decode(text: String?): TownDay {
            if (text == null) return TownDay()
            return runCatching {
                val o = Json.parseToJsonElement(text).jsonObject
                TownDay(
                    date = o.getValue("date").jsonPrimitive.content,
                    garden = o.getValue("garden").jsonPrimitive.long.toInt(),
                    doors = o.getValue("doors").jsonArray.map { e ->
                        Door(e.jsonObject.getValue("id").jsonPrimitive.content, e.jsonObject.getValue("since").jsonPrimitive.long)
                    },
                    done = o.getValue("done").jsonObject.mapValues { it.value.jsonPrimitive.long },
                    skipped = o.getValue("skipped").jsonArray.map { it.jsonPrimitive.content }.toSet(),
                )
            }.getOrDefault(TownDay())
        }
    }
}

@Module
@InstallIn(SingletonComponent::class)
internal abstract class TownModule {
    @Binds abstract fun memory(impl: PrefsTownMemory): TownMemory
}
