package app.zuri.android.arch

import com.lemonappdev.konsist.api.Konsist
import com.lemonappdev.konsist.api.verify.assertFalse
import org.junit.Test

/**
 * Architecture rules from ARCHITECTURE.md §3.1 and SECURITY_AND_PRIVACY.md §4, checked on every build.
 * Konsist reads the source tree, so these hold regardless of how dependencies are wired.
 */
class ArchitectureRulesTest {
    private val production = Konsist.scopeFromProduction()

    @Test fun featuresDoNotReachIntoTheDataLayer() {
        production.files.filter { it.path.contains("/feature/") }
            .assertFalse { file ->
                file.imports.any {
                    it.name.startsWith("app.zuri.android.data.") || it.name.startsWith("app.zuri.android.core.security.") ||
                        it.name.startsWith("app.zuri.android.engine.") || it.name.startsWith("app.zuri.android.coreai.")
                }
            }
    }

    /** Only the ingest engine may touch notifications; nothing else reads another app's content. */
    @Test fun onlyTheIngestEngineReadsNotifications() {
        production.files.filter { !it.path.contains("/engine/ingest/") }
            .assertFalse { file -> file.imports.any { it.name.startsWith("android.service.notification.") } }
    }

    @Test fun domainIsPlatformFree() {
        production.files.filter { it.path.contains("/domain/src/") }
            .assertFalse { file -> file.imports.any { it.name.startsWith("android.") || it.name.startsWith("androidx.") } }
    }

    /** Only the future remote modules (data/remote, core-ai/remote) may talk to the network. */
    @Test fun noModuleOpensNetworkConnections() {
        val allowed = listOf("/data/remote/", "/core-ai/remote/")
        val forbidden = listOf("okhttp3.", "java.net.HttpURLConnection", "java.net.URL", "retrofit2.", "io.ktor.client")
        production.files.filter { f -> allowed.none { f.path.contains(it) } }
            .assertFalse { file -> file.imports.any { imp -> forbidden.any { imp.name.startsWith(it) } } }
    }

    /**
     * Remote AI is gated (D-13): any function in a remote module that could send content must
     * demand a GateToken, which only PrivacyGate can issue. Model downloads carry no content
     * and are the one documented exception.
     */
    @Test fun remoteAiCallsRequireAGateToken() {
        production.files.filter { it.path.contains("/core-ai/remote/") }
            .flatMap { it.functions() }
            .filter { f -> f.hasPublicOrDefaultModifier && f.name !in setOf("download", "downloader", "defaultClient") }
            .assertFalse { f -> f.parameters.none { it.type.name == "GateToken" } }
    }

    /** All logging goes through the redacting ZuriLog. */
    @Test fun androidLogIsOnlyUsedByZuriLog() {
        production.files.filter { !it.path.endsWith("/ZuriLog.kt") }
            .assertFalse { file -> file.imports.any { it.name == "android.util.Log" } }
    }

    /**
     * Zuri Town's GDScript is packed into the APK and sees chat snippets. Konsist only reads Kotlin,
     * so the scripts are checked here: no networking, no shelling out, no reflection into Java.
     */
    @Test fun townScriptsStayOnThePhone() {
        val root = generateSequence(java.io.File("").absoluteFile) { it.parentFile }
            .first { java.io.File(it, "settings.gradle.kts").exists() }
        val scripts = java.io.File(root, "feature/town/src/main/godot").walk().filter { it.extension == "gd" }.toList()
        check(scripts.isNotEmpty()) { "Town scripts not found" }
        val forbidden = Regex(
            "HTTPRequest|HTTPClient|StreamPeer(TCP|TLS)|TCPServer|UDPServer|PacketPeer|WebSocket|WebRTC|ENet|MultiplayerPeer|" +
                "JavaClassWrapper|JavaScriptBridge|OS\\.(execute|shell_open|create_process)|\\bIP\\.",
        )
        val offenders = scripts.filter { forbidden.containsMatchIn(it.readText()) }.map { it.name }
        check(offenders.isEmpty()) { "Town scripts must not reach off the phone: $offenders" }
    }
}
