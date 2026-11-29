package app.zuri.android.domain.meetings

/**
 * Meetings handed over by MeetingMind (docs/MEETING_HANDOFF.md). Zuri sends the payload as-is to
 * the owner's account, which matches attendees to contacts and turns action items into suggested
 * memories; nothing is confirmed until the owner reviews it.
 */
data class MeetingAttendee(val position: Int, val name: String, val isMe: Boolean, val contactId: String?, val candidates: List<Pair<String, String>>)

data class MeetingImport(
    val meetingId: String, val created: Boolean, val title: String?, val actionItems: Int, val decisions: Int,
    val attendees: List<MeetingAttendee>, val recapDrafted: Boolean,
) {
    /** Attendees Zuri couldn't place but has guesses for: the owner picks. */
    val toLink: List<MeetingAttendee> get() = attendees.filter { !it.isMe && it.contactId == null && it.candidates.isNotEmpty() }
    val linkedNames: List<String> get() = attendees.filter { !it.isMe && it.contactId != null }.map { it.name }
}

interface MeetingHandoff {
    /** [json] is the `meetingmind.meeting.v1` payload; validated here before it leaves the phone. */
    suspend fun import(json: String): Result<MeetingImport>
    suspend fun linkAttendee(meetingId: String, position: Int, contactId: String): Boolean

    companion object {
        const val SCHEMA = "meetingmind.meeting.v1"
        const val MIME = "application/vnd.meetingmind.meeting+json"
        const val ACTION_HANDOFF = "com.craftflowtechnologies.meetingmind.action.MEETING_HANDOFF"
        const val SENDER = "com.craftflowtechnologies.meetingmind"
        /** Payloads above this are refused (the format's own limit). */
        const val MAX_BYTES = 8L * 1024 * 1024
    }
}
