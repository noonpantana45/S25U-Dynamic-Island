package com.example.dynamicisland

import android.app.Notification
import android.app.PendingIntent
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

class IslandNotificationService : NotificationListenerService() {

    companion object {
        private const val GOOGLE_MAPS_PKG = "com.google.android.apps.maps"
        var activeMediaController: MediaController? = null
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val notification = sbn?.notification ?: return
        val pkg = sbn.packageName ?: return

        if (pkg == packageName) return
        val extras = notification.extras

        // 1. ตรวจจับการนำทางจาก Google Maps (ไอคอนลูกศรเลี้ยว + ระยะทาง + เวลาถึงที่หมาย)
        if (pkg == GOOGLE_MAPS_PKG && IslandPrefs.isNavEnabled(this)) {
            val isOngoing = (notification.flags and Notification.FLAG_ONGOING_EVENT) != 0
            val isNavCategory = notification.category == Notification.CATEGORY_NAVIGATION
            if (isOngoing || isNavCategory) {
                val rawTitle = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
                val rawText = (extras.getCharSequence(Notification.EXTRA_BIG_TEXT)
                    ?: extras.getCharSequence(Notification.EXTRA_TEXT))?.toString()?.trim().orEmpty()
                val rawSubText = extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString()?.trim().orEmpty()

                if (rawTitle.isNotEmpty() || rawText.isNotEmpty()) {
                    val turnIcon = extractNotificationIconBitmap(notification)
                    sendToIsland(
                        type = "NAVIGATION",
                        title = rawTitle.ifEmpty { rawText },
                        subtitle = if (rawTitle.isNotEmpty()) rawText else "",
                        subInfo = rawSubText,
                        isPlaying = true,
                        intent = notification.contentIntent,
                        iconBitmap = turnIcon
                    )
                    return
                }
            }
        }

        // 2. ตรวจจับการเล่นเพลง / สื่อ (MediaStyle)
        val token = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            extras.getParcelable(Notification.EXTRA_MEDIA_SESSION, MediaSession.Token::class.java)
        } else {
            @Suppress("DEPRECATION")
            extras.getParcelable(Notification.EXTRA_MEDIA_SESSION)
        }

        if (token != null) {
            if (!IslandPrefs.isPackageAllowed(this, pkg)) return
            val controller = MediaController(this, token)
            activeMediaController = controller

            val meta = controller.metadata
            val pbState = controller.playbackState
            val isPlaying = pbState?.state == PlaybackState.STATE_PLAYING
            val song = meta?.getString(MediaMetadata.METADATA_KEY_TITLE) ?: "กำลังเล่นสื่อ"
            val artist = meta?.getString(MediaMetadata.METADATA_KEY_ARTIST) ?: ""
            val durationMs = meta?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L
            val positionMs = pbState?.position ?: 0L
            val updateTimeMs = pbState?.lastPositionUpdateTime ?: SystemClock.elapsedRealtime()
            val speed = pbState?.playbackSpeed ?: if (isPlaying) 1.0f else 0f

            val rawArt = meta?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
                ?: meta?.getBitmap(MediaMetadata.METADATA_KEY_ART)
            val scaledArt = rawArt?.let { Bitmap.createScaledBitmap(it, 112, 112, true) }

            sendToIsland(
                type = "MEDIA",
                title = song,
                subtitle = artist,
                isPlaying = isPlaying,
                intent = notification.contentIntent,
                iconBitmap = scaledArt,
                durationMs = durationMs,
                positionMs = positionMs,
                updateTimeMs = updateTimeMs,
                playbackSpeed = speed
            )
            return
        }

        // 3. ตรวจจับตัวนับเวลาถอยหลัง / จับเวลาจากแอปนาฬิกา (Chronometer)
        val showChronometer = extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER, false)
        if (showChronometer && notification.`when` > 0L) {
            val isCountDown = extras.getBoolean(Notification.EXTRA_CHRONOMETER_COUNT_DOWN, false)
            val title = extras.getString(Notification.EXTRA_TITLE)
                ?: if (isCountDown) "ตัวนับเวลาถอยหลัง" else "จับเวลา"

            sendToIsland(
                type = "TIMER",
                title = title,
                subtitle = "",
                isPlaying = true,
                intent = notification.contentIntent,
                targetWhenMs = notification.`when`,
                isCountDown = isCountDown
            )
            return
        }

        // 4. ข้ามการแจ้งเตือนระบบที่ปักหมุดค้างไว้
        if ((notification.flags and Notification.FLAG_ONGOING_EVENT) != 0) return
        if (!IslandPrefs.isPackageAllowed(this, pkg)) return

        val sender = extras.getString(Notification.EXTRA_TITLE) ?: return
        val message = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString() ?: return
        if (sender.isBlank() && message.isBlank()) return

        sendToIsland(
            type = "NOTIFICATION",
            title = sender,
            subtitle = message,
            isPlaying = false,
            intent = notification.contentIntent
        )
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        val notification = sbn?.notification ?: return
        val pkg = sbn.packageName ?: return
        val extras = notification.extras

        if (pkg == GOOGLE_MAPS_PKG) {
            sendBroadcast(Intent(IslandPrefs.ACTION_CLEAR_NAV).setPackage(packageName))
            return
        }

        val hasMedia = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            extras.getParcelable(Notification.EXTRA_MEDIA_SESSION, MediaSession.Token::class.java) != null
        } else {
            @Suppress("DEPRECATION")
            extras.getParcelable<MediaSession.Token>(Notification.EXTRA_MEDIA_SESSION) != null
        }

        if (hasMedia) {
            activeMediaController = null
            sendBroadcast(Intent(IslandPrefs.ACTION_CLEAR_MEDIA).setPackage(packageName))
            return
        }

        if (extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER, false)) {
            sendBroadcast(Intent(IslandPrefs.ACTION_CLEAR_TIMER).setPackage(packageName))
        }
    }

    private fun extractNotificationIconBitmap(notification: Notification): Bitmap? {
        val largeDrawable = notification.getLargeIcon()?.loadDrawable(this)
        if (largeDrawable != null) {
            return drawableToBitmap(largeDrawable, 84)
        }
        val smallDrawable = notification.smallIcon?.loadDrawable(this)
        return drawableToBitmap(smallDrawable, 84)
    }

    private fun drawableToBitmap(drawable: Drawable?, targetPx: Int): Bitmap? {
        if (drawable == null) return null
        if (drawable is BitmapDrawable && drawable.bitmap != null) {
            return Bitmap.createScaledBitmap(drawable.bitmap, targetPx, targetPx, true)
        }
        val w = if (drawable.intrinsicWidth > 0) drawable.intrinsicWidth else targetPx
        val h = if (drawable.intrinsicHeight > 0) drawable.intrinsicHeight else targetPx
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, canvas.width, canvas.height)
        drawable.draw(canvas)
        return Bitmap.createScaledBitmap(bitmap, targetPx, targetPx, true)
    }

    private fun sendToIsland(
        type: String,
        title: String,
        subtitle: String,
        subInfo: String = "",
        isPlaying: Boolean,
        intent: PendingIntent?,
        iconBitmap: Bitmap? = null,
        durationMs: Long = 0L,
        positionMs: Long = 0L,
        updateTimeMs: Long = 0L,
        playbackSpeed: Float = 1.0f,
        targetWhenMs: Long = 0L,
        isCountDown: Boolean = false
    ) {
        val updateIntent = Intent(IslandPrefs.ACTION_UPDATE_ISLAND).apply {
            setPackage(packageName)
            putExtra("type", type)
            putExtra("title", title)
            putExtra("subtitle", subtitle)
            putExtra("subInfo", subInfo)
            putExtra("isPlaying", isPlaying)
            putExtra("intent", intent)
            putExtra("albumArt", iconBitmap)
            putExtra("durationMs", durationMs)
            putExtra("positionMs", positionMs)
            putExtra("updateTimeMs", updateTimeMs)
            putExtra("playbackSpeed", playbackSpeed)
            putExtra("targetWhenMs", targetWhenMs)
            putExtra("isCountDown", isCountDown)
        }
        sendBroadcast(updateIntent)
    }
}
