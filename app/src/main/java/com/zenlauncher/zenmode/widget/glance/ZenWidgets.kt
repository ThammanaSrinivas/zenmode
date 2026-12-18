package com.zenlauncher.zenmode.widget.glance

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.updateAll
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.zenlauncher.zenmode.coreapi.week.DayPart
import com.zenlauncher.zenmode.coreapi.zenPrefs
import com.zenlauncher.zenmode.quiet.QuietSession
import com.zenlauncher.zenmode.widget.WidgetDataLoader
import com.zenlauncher.zenmode.widget.art.Backdrop
import com.zenlauncher.zenmode.widget.faces.CircleFace
import com.zenlauncher.zenmode.widget.faces.GoldFace
import com.zenlauncher.zenmode.widget.faces.QuietFace
import com.zenlauncher.zenmode.widget.faces.ScoreFace
import com.zenlauncher.zenmode.widget.faces.ScreenTimeFace
import com.zenlauncher.zenmode.widget.faces.WeekFace
import com.zenlauncher.zenmode.widget.faces.ZenoFace
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.concurrent.TimeUnit

// ── The family: seven widgets, each one face at every size ──────────

// The size each is first placed at: an n × m widget is (73n − 16) × (118m − 16) dp.
private val TWO_BY_TWO = DpSize(184.dp, 220.dp)
private val FOUR_BY_TWO = DpSize(380.dp, 220.dp)
private val FOUR_BY_ONE = DpSize(380.dp, 102.dp)

class ZenoWidget : ZenGlanceWidget(ZenoFace, TWO_BY_TWO)
class ScoreWidget : ZenGlanceWidget(ScoreFace, TWO_BY_TWO)
class WeekWidget : ZenGlanceWidget(WeekFace, FOUR_BY_TWO) {
    override val needsBloom: Boolean = true
}
class ScreenTimeWidget : ZenGlanceWidget(ScreenTimeFace, FOUR_BY_TWO)
class QuietWidget : ZenGlanceWidget(QuietFace, FOUR_BY_ONE)
class GoldWidget : ZenGlanceWidget(GoldFace, TWO_BY_TWO)
class CircleWidget : ZenGlanceWidget(CircleFace, FOUR_BY_TWO)

/**
 * Every family receiver: the first widget of a kind placed, or the last one removed, starts or
 * stops the refresh work and alarms, which run only while some widget is on a home screen.
 */
abstract class ZenWidgetReceiver : GlanceAppWidgetReceiver() {
    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        ZenWidgets.schedule(context)
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        ZenWidgets.schedule(context)
    }
}

class ZenoWidgetReceiver : ZenWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = ZenoWidget()
}
class ScoreWidgetReceiver : ZenWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = ScoreWidget()
}
class WeekWidgetReceiver : ZenWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = WeekWidget()
}
class ScreenTimeWidgetReceiver : ZenWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = ScreenTimeWidget()
}
class QuietWidgetReceiver : ZenWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = QuietWidget()
}
class GoldWidgetReceiver : ZenWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = GoldWidget()
}
class CircleWidgetReceiver : ZenWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = CircleWidget()
}

/**
 * Keeping the widgets current. They change with the day, the week and the person, so they are
 * redrawn:
 *
 *  · whenever the app refreshes the day (Home resuming, [refresh]);
 *  · every 15 minutes by WorkManager, with the system's 30-minute update as the net;
 *  · at each part of the day (05:00, 11:00, 17:00, 21:30) and just after midnight, so Zeno's
 *    light follows the day and a new day or week never shows yesterday's numbers. These are
 *    inexact alarms: no exact-alarm permission is asked for;
 *  · at the end of a Quiet session, so the countdown gives way to "Done";
 *  · after a reboot, a time change or an update, which also re-arm the alarms.
 */
object ZenWidgets {

    private val widgets: List<GlanceAppWidget>
        get() = WidgetFamily.all.map { it.widget }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _tick = MutableStateFlow(0L)

    /** Live widgets recompose when this moves. */
    val tick: StateFlow<Long> = _tick

    private const val WORK_NAME = "zen_widgets_refresh"
    private const val REFRESH_MINUTES = 15L
    private const val KEY_LAST_REFRESH = "widgets_last_refresh"
    private const val KEY_PREVIEWS_VERSION = "widgets_previews_version"
    /** Bump when the faces change enough that the picker's previews should be redrawn within one version. */
    private const val PREVIEWS_REVISION = 2
    /** Home resumes far more often than a widget needs redrawing. */
    private val RESUME_THROTTLE_MILLIS = TimeUnit.MINUTES.toMillis(2)

    /** New data: drop the shared snapshot and wake every live widget. */
    fun bump() {
        WidgetDataLoader.invalidate()
        _tick.value = SystemClock.elapsedRealtimeNanos()
    }

    /**
     * Redraws every placed widget now. Glance caches state stores process-wide with the context
     * it is handed, so it only ever gets the application's, whoever calls.
     */
    suspend fun updateAll(context: Context) {
        val app = context.applicationContext
        bump()
        if (!hasAny(app)) return
        widgets.forEach { runCatching { it.updateAll(app) } }
    }

    /** From the app: redraw soon, at most once every couple of minutes. */
    fun refresh(context: Context, force: Boolean = false) {
        val app = context.applicationContext
        val prefs = app.zenPrefs()
        val now = System.currentTimeMillis()
        if (!force && now - prefs.getLong(KEY_LAST_REFRESH, 0L) < RESUME_THROTTLE_MILLIS) return
        prefs.edit { putLong(KEY_LAST_REFRESH, now) }
        scope.launch { updateAll(app) }
    }

    /** Any of our widgets placed anywhere? Saves the work when none are. */
    suspend fun hasAny(context: Context): Boolean = placedCount(context) > 0

    /** How many of our widgets are on home screens (and lock screens) right now. */
    suspend fun placedCount(context: Context): Int {
        val manager = GlanceAppWidgetManager(context.applicationContext)
        return widgets.sumOf { runCatching { manager.getGlanceIds(it.javaClass).size }.getOrDefault(0) }
    }

    /**
     * Called from Application.onCreate, on boot, and when the first widget is placed or the last
     * removed: the periodic refresh and the next alarm, only while some widget is on a home
     * screen. Most people place none, and the work would otherwise start the app every 15 minutes.
     */
    fun schedule(context: Context) {
        val app = context.applicationContext
        publishPreviews(app)
        if (!anyPlaced(app)) {
            WorkManager.getInstance(app).cancelUniqueWork(WORK_NAME)
            return
        }
        WorkManager.getInstance(app).enqueueUniquePeriodicWork(
            WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<WidgetRefreshWorker>(REFRESH_MINUTES, TimeUnit.MINUTES).build()
        )
        armNextBoundary(app)
        QuietSession.running(app)?.let { armAt(app, it.endsAt) }
    }

    /** Whether any of the family is placed, asked of the system directly (no suspend, cheap). */
    fun anyPlaced(context: Context): Boolean {
        val manager = AppWidgetManager.getInstance(context) ?: return false
        return WidgetFamily.all.any { entry ->
            runCatching { manager.getAppWidgetIds(ComponentName(context, entry.receiver)).isNotEmpty() }.getOrDefault(false)
        }
    }

    /**
     * Android 15 and later draw the picker's previews from the widgets themselves
     * ([ZenGlanceWidget.providePreview]). The system rate-limits this, so each widget's preview is
     * published once per app version and preview revision, and one the system refused is retried
     * at the next start without repeating the ones that went through.
     */
    private fun publishPreviews(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) return
        val stamp = "${com.zenlauncher.zenmode.BuildConfig.VERSION_CODE}.$PREVIEWS_REVISION"
        val prefs = context.zenPrefs()
        scope.launch {
            val manager = GlanceAppWidgetManager(context)
            WidgetFamily.all.map { it.receiver }.forEach { receiver ->
                val key = KEY_PREVIEWS_VERSION + "_" + receiver.simpleName
                if (prefs.getString(key, null) == stamp) return@forEach
                val result = runCatching { manager.setWidgetPreviews(receiver.kotlin) }.getOrNull()
                if (result == GlanceAppWidgetManager.SET_WIDGET_PREVIEWS_RESULT_SUCCESS) prefs.edit { putString(key, stamp) }
            }
        }
    }

    /** The next part of the day, or a few seconds past midnight, whichever comes first. */
    fun armNextBoundary(context: Context, now: LocalDateTime = LocalDateTime.now()) {
        val minute = now.hour * 60 + now.minute
        val next = DayPart.nextBoundaryAfter(minute)
        val midnight = DayPart.MINUTES_PER_DAY
        val target = now.toLocalDate().atStartOfDay()
            .plusMinutes(minOf(next, midnight).toLong())
            .plusSeconds(MIDNIGHT_SLACK_SECONDS)
        armAt(context, target.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(), REQUEST_BOUNDARY)
    }

    /** An inexact, idle-friendly alarm at [atMillis] that redraws every widget. Never early. */
    fun armAt(context: Context, atMillis: Long, request: Int = REQUEST_QUIET_END) {
        val alarms = context.getSystemService(AlarmManager::class.java) ?: return
        val intent = Intent(context, WidgetTickReceiver::class.java).setAction(ACTION_TICK)
        val pending = PendingIntent.getBroadcast(context, request, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        // An exact alarm only if the person already granted one; it is never asked for.
        val exact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarms.canScheduleExactAlarms()
        if (exact && request == REQUEST_QUIET_END) {
            alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMillis, pending)
        } else {
            alarms.setAndAllowWhileIdle(AlarmManager.RTC, atMillis, pending)
        }
        // Without an exact alarm the session's end can be drawn many minutes late, the countdown
        // running below zero meanwhile. A one-off job lands close to it while the phone is in use.
        if (request == REQUEST_QUIET_END) {
            val delay = (atMillis - System.currentTimeMillis()).coerceAtLeast(0L)
            WorkManager.getInstance(context).enqueueUniqueWork(
                QUIET_END_WORK,
                ExistingWorkPolicy.REPLACE,
                OneTimeWorkRequestBuilder<WidgetRefreshWorker>().setInitialDelay(delay, TimeUnit.MILLISECONDS).build()
            )
        }
    }

    // ── Per-widget backdrop ─────────────────────────────────────────

    internal const val BACKDROP_PREFIX = "widget_backdrop_"

    fun backdropKey(appWidgetId: Int) = "$BACKDROP_PREFIX$appWidgetId"

    internal const val ACTION_TICK = "com.zenlauncher.zenmode.widget.TICK"
    private const val REQUEST_BOUNDARY = 4101
    private const val REQUEST_QUIET_END = 4102
    private const val QUIET_END_WORK = "zen_widgets_quiet_end"
    private const val MIDNIGHT_SLACK_SECONDS = 5L
}

/** The backdrop each placed widget wears (Scene, Glass or Plain), by app widget id. */
object WidgetPrefs {
    /** The style every widget follows unless it was given its own: Settings → Widgets → Style. */
    private const val KEY_STYLE = "widget_style_all"

    /** A widget's own backdrop, from a long press, or else the one chosen for every widget. */
    fun backdrop(context: Context, appWidgetId: Int): Backdrop {
        val prefs = context.zenPrefs()
        return Backdrop.of(prefs.getString(ZenWidgets.backdropKey(appWidgetId), null) ?: prefs.getString(KEY_STYLE, null))
    }

    fun setBackdrop(context: Context, appWidgetId: Int, backdrop: Backdrop) {
        context.zenPrefs().edit { putString(ZenWidgets.backdropKey(appWidgetId), backdrop.name) }
    }

    fun style(context: Context): Backdrop = Backdrop.of(context.zenPrefs().getString(KEY_STYLE, null))

    /** One backdrop for every widget, new and placed: each widget's own choice gives way to it. */
    fun setStyle(context: Context, backdrop: Backdrop) {
        val prefs = context.zenPrefs()
        prefs.edit {
            putString(KEY_STYLE, backdrop.name)
            prefs.all.keys.filter { it.startsWith(ZenWidgets.BACKDROP_PREFIX) }.forEach { remove(it) }
        }
    }
}

/** The 15-minute refresh. */
class WidgetRefreshWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        // The last widget went without onDisabled reaching us: stop the work instead of running.
        if (!ZenWidgets.anyPlaced(applicationContext)) {
            ZenWidgets.schedule(applicationContext)
            return Result.success()
        }
        ZenWidgets.updateAll(applicationContext)
        ZenWidgets.armNextBoundary(applicationContext)
        return Result.success()
    }
}

/** The day's boundaries, the end of a Quiet session, and the system events that move time. */
class WidgetTickReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        val app = context.applicationContext
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
            try {
                if (intent.action != ZenWidgets.ACTION_TICK) ZenWidgets.schedule(app)
                // No widget placed: let the chain of day-boundary alarms end here.
                if (ZenWidgets.anyPlaced(app)) {
                    ZenWidgets.armNextBoundary(app)
                    ZenWidgets.updateAll(app)
                }
            } finally {
                pending.finish()
            }
        }
    }
}
