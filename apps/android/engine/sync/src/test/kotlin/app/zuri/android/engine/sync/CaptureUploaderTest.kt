package app.zuri.android.engine.sync

import app.zuri.android.data.remote.CloudApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CaptureUploaderTest {
    private val item = CloudApi.DeviceItem(
        clientId = "c1", source = "whatsapp", chatKey = "Mwila", chatKeyKind = "title", isGroup = false,
        senderKey = null, senderName = "Mwila", fromMe = false, text = "Hello", placeholderKind = null, sentAt = 1L, fingerprint = null,
    )

    @Test fun anItemWithinTheLimitsIsSentAsItIs() = assertEquals(item, CaptureUploader.fitToServer(item))

    @Test fun anItemThatCanNeverBePlacedIsLeftOut() {
        assertNull(CaptureUploader.fitToServer(item.copy(chatKey = "  ")))
        assertNull(CaptureUploader.fitToServer(item.copy(sentAt = 0)))
    }

    @Test fun longValuesAreCutToTheServersLimits() {
        val long = "x".repeat(30_000)
        val cut = CaptureUploader.fitToServer(item.copy(chatKey = long, senderName = long, text = long))!!
        assertEquals(255, cut.chatKey.length)
        assertEquals(255, cut.senderName?.length)
        assertEquals(20_000, cut.text?.length)
    }
}
