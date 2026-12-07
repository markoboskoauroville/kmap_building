package com.mantra.kmap

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStreamWriter

class TrailService : Service() {

    private lateinit var locator: Locator
    private var writer: OutputStreamWriter? = null
    private var file: File? = null
    private var startedMs: Long = 0L
    private var name: String = ""

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        TrackRules.maxAccuracyM = Store(this).maxAccuracyM   // v10: the gate chosen in Settings
        when (intent?.action) {
            ACTION_START -> begin(intent.getStringExtra(EXTRA_NAME) ?: defaultName())
            ACTION_PAUSE -> {
                Trail.pause()
                writer?.appendSafely(Gpx.segmentBreak())
                notifyNow()
            }

            ACTION_RESUME -> {
                Trail.resume()
                notifyNow()
            }

            ACTION_STOP -> finish()
            else -> Unit
        }
        return START_STICKY
    }

    private fun begin(trackName: String) {
        if (Trail.isRecording()) return
        startedMs = System.currentTimeMillis()
        name = trackName
        Trail.start(startedMs)

        val dir = File(filesDir, "tracks").apply { mkdirs() }
        var f = File(dir, Tracks.safeFileName(name))
        var n = 2
        while (f.exists()) { f = File(dir, Tracks.safeFileName("$name ($n)")); n++ }
        file = f
        currentFile = f
        writer = try {
            OutputStreamWriter(FileOutputStream(f), Charsets.UTF_8).also {
                it.append(Gpx.header(name, startedMs))
                it.flush()
            }
        } catch (e: Exception) {
            Trail.say("The walk file did not open: ${e.javaClass.simpleName}")
            null
        }

        locator = Locator(this)
        FixWriter.attach { fix -> onAccepted(fix) }
        locator.start(1_000L)
        startForeground(NOTIFICATION_ID, buildNotification(), foregroundType())
    }

    private fun onAccepted(fix: Fix) {
        writer?.appendSafely(Gpx.point(fix))
        val n = Trail.stats.value.points
        if (n % 10 == 0) notifyNow()
    }

    private fun finish() {
        val points = Trail.stop()
        writer?.appendSafely(Gpx.footer())
        try {
            writer?.flush()
            writer?.close()
        } catch (e: Exception) {
            Trail.say("The walk file did not close cleanly: ${e.javaClass.simpleName}")
        }
        writer = null
        if (::locator.isInitialized) locator.stop()
        FixWriter.detach()
        currentFile = null
        LastTrack.set(file, points, name, startedMs)
        Trail.finished(file)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager)
            .cancel(NOTIFICATION_ID)
        super.onDestroy()
    }

    private fun foregroundType(): Int = ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION

    private fun notifyNow() {
        (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager)
            .notify(NOTIFICATION_ID, buildNotification())
    }

    private fun buildNotification(): Notification {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (manager.getNotificationChannel(CHANNEL) == null) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL, "Recording a walk", NotificationManager.IMPORTANCE_LOW)
            )
        }
        val stats = Trail.stats.value
        val open = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val state = if (Trail.paused.value) "paused" else "recording"
        return Notification.Builder(this, CHANNEL)
            .setContentTitle("Walk $state")
            .setContentText(
                "${Geo.formatDistance(stats.distanceM)} · ${Geo.formatDuration(stats.durationMs)} · ${stats.points} points"
            )
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
    }

    private fun OutputStreamWriter.appendSafely(text: String) {
        try {
            append(text)
            flush()
        } catch (e: Exception) {
            Trail.say("The walk file no longer takes points: ${e.javaClass.simpleName}")
        }
    }

    companion object {
        const val ACTION_START = "com.mantra.kmap.START"
        const val ACTION_PAUSE = "com.mantra.kmap.PAUSE"
        const val ACTION_RESUME = "com.mantra.kmap.RESUME"
        const val ACTION_STOP = "com.mantra.kmap.STOP"
        const val EXTRA_NAME = "name"
        private const val CHANNEL = "recording"
        private const val NOTIFICATION_ID = 41

        @Volatile
        var currentFile: File? = null

        fun defaultName(): String = Tracks.defaultName(System.currentTimeMillis())

        fun start(context: Context, name: String) {
            context.startForegroundService(
                Intent(context, TrailService::class.java)
                    .setAction(ACTION_START)
                    .putExtra(EXTRA_NAME, name)
            )
        }

        fun send(context: Context, action: String) {
            context.startService(Intent(context, TrailService::class.java).setAction(action))
        }
    }
}

object FixWriter {
    private var sink: ((Fix) -> Unit)? = null

    fun attach(f: (Fix) -> Unit) {
        sink = f
    }

    fun detach() {
        sink = null
    }

    fun wrote(fix: Fix) {
        sink?.invoke(fix)
    }
}

object LastTrack {
    var file: File? = null
        private set
    var points: List<Fix> = emptyList()
        private set
    var name: String = ""
        private set
    var startedMs: Long = 0L
        private set

    fun set(f: File?, p: List<Fix>, n: String, started: Long) {
        file = f
        points = p
        name = n
        startedMs = started
    }
}
