package app.zuri.android.system

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.widget.RemoteViews
import app.zuri.android.MainActivity
import app.zuri.android.R
import app.zuri.android.domain.inbox.ConversationInsights
import app.zuri.android.domain.memory.MemoryFilter
import app.zuri.android.domain.memory.MemoryKind
import app.zuri.android.domain.memory.MemoryRepository
import app.zuri.android.domain.people.Missions
import app.zuri.android.domain.workspace.WorkspaceRepository
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * The Today orrery on the home screen (M14): the 24-hour ring with "now" as a comet and today's
 * timed things as moons, beside how many people are waiting on you and your open missions.
 * Counts and times only: no names or message text on the home screen.
 */
class TodayWidget : AppWidgetProvider() {
    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Deps { fun widgetWorkspaces(): WorkspaceRepository; fun widgetInsights(): ConversationInsights; fun widgetMissions(): Missions; fun widgetMemory(): MemoryRepository }

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val pending = goAsync()
        scope.launch {
            try { render(context, manager, ids) } finally { pending.finish() }
        }
    }

    companion object {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

        /** Refreshes every Zuri widget (called when the owner leaves the app). */
        fun refresh(context: Context) {
            val m = AppWidgetManager.getInstance(context)
            val ids = m.getAppWidgetIds(ComponentName(context, TodayWidget::class.java))
            if (ids.isNotEmpty()) scope.launch { runCatching { render(context, m, ids) } }
        }

        private suspend fun render(context: Context, manager: AppWidgetManager, ids: IntArray) {
            val deps = EntryPointAccessors.fromApplication(context, Deps::class.java)
            val ws = runCatching { deps.widgetWorkspaces().observeAll().first() }.getOrDefault(emptyList()).map { it.id }
            val waiting = runCatching { deps.widgetInsights().observeWaiting(ws.toSet()).first().size }.getOrDefault(0)
            val missions = runCatching { deps.widgetMissions().observeOpen(ws).first().size }.getOrDefault(0)
            val now = System.currentTimeMillis()
            val events = runCatching {
                deps.widgetMemory().observe(ws.toSet(), MemoryFilter(kinds = setOf(MemoryKind.EVENT, MemoryKind.MY_PROMISE, MemoryKind.REQUEST_TO_ME))).first()
                    .mapNotNull { it.dueAtMillis }.filter { it in now..(now + 24L * 3600_000) }.sorted()
            }.getOrDefault(emptyList())
            val hour = LocalDateTime.now().hour
            val title = context.getString(when (hour) { in 5..11 -> R.string.widget_morning; in 12..16 -> R.string.widget_afternoon; else -> R.string.widget_evening })
            val bmp = orrery(now, events)
            val open = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            ids.forEach { id ->
                val v = RemoteViews(context.packageName, R.layout.widget_today)
                v.setImageViewBitmap(R.id.widget_orrery, bmp)
                v.setTextViewText(R.id.widget_title, title)
                if (waiting == 0 && missions == 0) {
                    v.setTextViewText(R.id.widget_line1, context.getString(R.string.widget_clear)); v.setTextViewText(R.id.widget_line2, "")
                } else {
                    v.setTextViewText(R.id.widget_line1, context.getString(R.string.widget_waiting, waiting))
                    v.setTextViewText(R.id.widget_line2, context.getString(R.string.widget_missions, missions))
                }
                v.setTextViewText(R.id.widget_line3, events.firstOrNull()?.let { context.getString(R.string.widget_next, DateTimeFormatter.ofPattern("HH:mm").format(java.time.Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()))) } ?: "")
                v.setOnClickPendingIntent(R.id.widget_root, open)
                manager.updateAppWidget(id, v)
            }
        }

        /** The ring tilted in 3D, now at the front, the next 24 hours running round to the right. */
        private fun orrery(now: Long, moons: List<Long>): Bitmap {
            val w = 420; val h = 260
            val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val c = Canvas(b)
            val cx = w / 2f; val cy = h / 2f; val r = w * 0.42f; val k = 0.32f
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
            fun at(th: Double) = (cx + r * cos(th).toFloat()) to (cy + r * sin(th).toFloat() * k)
            fun th(t: Long) = PI / 2 - (t - now).toDouble() / (24 * 3600_000.0) * 2 * PI
            fun ring(back: Boolean) {
                for (i in 0 until 96) {
                    val a0 = i / 96.0 * 2 * PI; val a1 = (i + 1) / 96.0 * 2 * PI; val d = sin((a0 + a1) / 2)
                    if (back != d < 0) continue
                    val hr = ((LocalDateTime.now().hour + ((PI / 2 - (a0 + a1) / 2) / (2 * PI)) * 24) % 24 + 24) % 24
                    p.color = when { hr < 5 || hr >= 21 -> 0xFF6A5BFF.toInt(); hr < 8 -> 0xFFFF8A5B.toInt(); hr < 17 -> 0xFFFFC857.toInt(); else -> 0xFFE0569B.toInt() }
                    p.alpha = if (back) 70 else (130 + 125 * d).toInt().coerceIn(0, 255)
                    p.strokeWidth = if (back) 3f else (4 + 6 * d).toFloat()
                    val (x0, y0) = at(a0); val (x1, y1) = at(a1); c.drawLine(x0, y0, x1, y1, p)
                }
            }
            ring(back = true)
            val sun = Paint(Paint.ANTI_ALIAS_FLAG)
            sun.shader = RadialGradient(cx - 10, cy - 10, 46f, intArrayOf(0xFFFFE1A8.toInt(), 0xFFFF9E4A.toInt(), 0xFFB5361E.toInt()), null, Shader.TileMode.CLAMP)
            c.drawCircle(cx, cy, 40f, sun)
            ring(back = false)
            val moon = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFC857.toInt() }
            moons.forEach { t -> val (x, y) = at(th(t)); c.drawCircle(x, y, 9f, moon) }
            val (nx, ny) = at(PI / 2)
            val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = RadialGradient(nx, ny, 30f, intArrayOf(0xCC7FE8FF.toInt(), 0x007FE8FF), null, Shader.TileMode.CLAMP) }
            c.drawCircle(nx, ny, 30f, glow)
            c.drawCircle(nx, ny, 9f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt() })
            return b
        }
    }
}
