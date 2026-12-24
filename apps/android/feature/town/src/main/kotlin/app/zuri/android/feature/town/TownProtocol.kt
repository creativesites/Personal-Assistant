package app.zuri.android.feature.town

/**
 * The messages between the town's process and the app's. Each is a Messenger `what` with a small
 * Bundle. The bridge service is not exported, so only Zuri can be at either end.
 */
object TownProtocol {
    /** Intent action of the app's bridge service. With no such service (the preview build) the town plays its sample. */
    const val ACTION_BRIDGE = "app.zuri.android.town.BRIDGE"

    // Town to app.
    const val SHOWN = 1
    const val HIDDEN = 2
    const val DRAFTS = 3
    const val SEND = 4
    const val LATER = 5
    const val OPEN_CHAT = 6
    /** [ID] is one of [PLACES]: another part of the app, reached from a place in town. */
    const val OPEN_PLACE = 7
    val PLACES = setOf("chats", "studio", "memory", "nudges", "customers", "leads", "deals", "projects", "catalog", "suppliers", "documents",
        "goals", "calendar", "timeline", "notes", "people", "notices", "ask")
    /** The figures shown on the islands' buildings. */
    const val BUSINESS = 8

    /** Activity extra: which island to start on: [START_STUDIO], [START_LIFE] or [START_GROVE]. */
    const val EXTRA_START = "start"
    const val START_STUDIO = "studio"
    const val START_LIFE = "life"
    const val START_GROVE = "grove"

    // App to town.
    const val SNAPSHOT = 101
    const val DRAFTS_READY = 102
    const val SEND_DONE = 103
    const val LOCKED = 104
    const val SCREEN = 105
    const val BUSINESS_READY = 106

    const val ID = "id"
    const val TEXT = "text"
    const val JSON = "json"
    const val OK = "ok"
    const val MESSAGE = "message"
    const val SECURE = "secure"
}
