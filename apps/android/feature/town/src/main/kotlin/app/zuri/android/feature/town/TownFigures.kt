package app.zuri.android.feature.town

import javax.inject.Inject
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

/** Every number on every island, in one message: Business Bay, Life Hills and Memory Grove. */
class TownFigures @Inject constructor(private val business: BusinessTown, private val life: LifeTown) {
    suspend fun json(): String = coroutineScope {
        val bay = async { Json.parseToJsonElement(business.json()).jsonObject }
        val rest = async { life.figures() }
        JsonObject(bay.await() + rest.await()).toString()
    }
}
