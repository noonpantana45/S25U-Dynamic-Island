package com.example.dynamicisland

import android.accessibilityservice.AccessibilityService
import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Outline
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.media.session.PlaybackState
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewOutlineProvider
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.Space
import android.widget.TextView
import android.widget.Toast
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

class IslandOverlayService : AccessibilityService() {

    private enum class IslandState {
        IDLE,
        COMPACT,
        EXPANDED
    }

    companion object {
        private const val ACTION_SAMSUNG_PEN_INSERT = "com.samsung.pen.INSERT"
        private const val ACTION_SAMSUNG_ANDROID_PEN_INSERT = "com.samsung.android.pen.INSERT"
        private const val SAMSUNG_NOTES_PKG = "com.samsung.android.app.notes"
        private const val SAMSUNG_INTERPRETER_PKG = "com.samsung.android.app.interpreter"
        private const val GOOGLE_TRANSLATE_PKG = "com.google.android.apps.translate"
    }

    private lateinit var windowManager: WindowManager
    private lateinit var islandContainer: FrameLayout

    // โหมดหดเล็กแบบแยกซ้าย-ขวา (Compact Pill: Left Slot + Camera Spacer + Right Slot)
    private lateinit var compactRow: LinearLayout
    private lateinit var compactLeftSlot: FrameLayout
    private lateinit var compactArtView: ImageView
    private lateinit var compactCenterSpacer: Space
    private lateinit var compactRightSlot: FrameLayout
    private lateinit var equalizerView: EqualizerView
    private lateinit var compactBadgeText: TextView

    // โหมดขยายเต็ม (Expanded Card)
    private lateinit var expandedContainer: LinearLayout
    private lateinit var topContentRow: LinearLayout
    private lateinit var albumArtView: ImageView
    private lateinit var titleText: TextView
    private lateinit var subtitleText: TextView
    private lateinit var subInfoText: TextView

    // เมนูทางลัด S Pen แบบปรับแต่งเองได้ 3 ช่อง
    private lateinit var spenActionsRow: LinearLayout
    private lateinit var spenChipButtons: List<TextView>

    // แถบเวลาเพลง + ปุ่มควบคุม
    private lateinit var progressRow: LinearLayout
    private lateinit var elapsedText: TextView
    private lateinit var musicSeekBar: SeekBar
    private lateinit var durationText: TextView
    private lateinit var mediaControlsRow: LinearLayout
    private lateinit var btnPlayPause: ImageButton

    private lateinit var params: WindowManager.LayoutParams

    private var state = IslandState.IDLE
    private var currentAnimator: ValueAnimator? = null
    private var iconAnimatorSet: AnimatorSet? = null

    // สถานะปากกา S Pen (null = ยังไม่เคยรับค่าจากระบบ)
    private var lastPenInserted: Boolean? = null
    private var isSpenMenuShowing = false

    // สถานะนำทาง Google Maps (Navigation)
    private var hasActiveNav = false
    private var navDistance = ""
    private var navInstruction = ""
    private var navEta = ""
    private var navTurnIcon: Bitmap? = null
    private var navIntent: PendingIntent? = null

    // สถานะสื่อที่เล่นอยู่ (Media)
    private var hasActiveMedia = false
    private var isMediaPlaying = false
    private var mediaTitle = ""
    private var mediaArtist = ""
    private var mediaArt: Bitmap? = null
    private var mediaIntent: PendingIntent? = null
    private var mediaDurationMs = 0L
    private var mediaPositionMs = 0L
    private var mediaUpdateTimeMs = 0L
    private var mediaSpeed = 1.0f
    private var isUserSeeking = false

    // สถานะตัวจับเวลาสด (Timer / Stopwatch)
    private var hasActiveTimer = false
    private var timerTitle = ""
    private var timerTargetWhenMs = 0L
    private var timerIsCountDown = false
    private var timerIntent: PendingIntent? = null

    // สถานะเหตุการณ์ปัจจุบันในแถบขยาย
    private var expandedModeType = "NONE"
    private var currentActionIntent: PendingIntent? = null

    private val expandedWidthDp = 344f
    private val expandedMediaHeightDp = 152f
    private val expandedSpenMenuHeightDp = 128f
    private val expandedNavHeightDp = 102f
    private val expandedCompactHeightDp = 88f

    private val handler = Handler(Looper.getMainLooper())
    private val autoCollapseRunnable = Runnable {
        if (state == IslandState.EXPANDED) {
            isSpenMenuShowing = false
            transitionTo(determineRestingState())
        }
    }

    private val tickerRunnable = object : Runnable {
        override fun run() {
            updateLiveTickers()
            handler.postDelayed(this, 1000L)
        }
    }

    private val internalReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                IslandPrefs.ACTION_RELOAD_CONFIG -> applySavedLayoutConfig()
                IslandPrefs.ACTION_AUTO_CALIBRATE -> performAutoCalibrate()
                IslandPrefs.ACTION_UPDATE_ISLAND -> handleIslandUpdate(intent)
                IslandPrefs.ACTION_SIMULATE_SPEN -> {
                    val inserted = intent.getBooleanExtra("penInsert", false)
                    lastPenInserted = inserted
                    showSPenAnimationBanner(inserted)
                }
                IslandPrefs.ACTION_CLEAR_NAV -> {
                    hasActiveNav = false
                    navTurnIcon = null
                    if (state != IslandState.EXPANDED || expandedModeType == "NAVIGATION") {
                        transitionTo(determineRestingState())
                    }
                }
                IslandPrefs.ACTION_CLEAR_MEDIA -> {
                    hasActiveMedia = false
                    isMediaPlaying = false
                    mediaArt = null
                    if (state != IslandState.EXPANDED || expandedModeType == "MEDIA") {
                        transitionTo(determineRestingState())
                    }
                }
                IslandPrefs.ACTION_CLEAR_TIMER -> {
                    hasActiveTimer = false
                    if (state != IslandState.EXPANDED || expandedModeType == "TIMER") {
                        transitionTo(determineRestingState())
                    }
                }
            }
        }
    }

    private val systemEventReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_POWER_CONNECTED -> {
                    val bm = getSystemService(BATTERY_SERVICE) as BatteryManager
                    val level = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
                    showChargingBanner(level)
                }
                ACTION_SAMSUNG_PEN_INSERT, ACTION_SAMSUNG_ANDROID_PEN_INSERT -> {
                    if (!IslandPrefs.isSpenEnabled(this@IslandOverlayService)) return
                    if (!intent.hasExtra("penInsert")) return
                    val penInsert = intent.getBooleanExtra("penInsert", true)

                    // กรอง Sticky Broadcast ตอนเปิด Service ครั้งแรกหากปากกาเสียบอยู่ในเครื่องอยู่แล้ว
                    if (lastPenInserted == null && penInsert) {
                        lastPenInserted = true
                        return
                    }
                    if (lastPenInserted == penInsert) return
                    lastPenInserted = penInsert
                    showSPenAnimationBanner(penInsert)
                }
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        setupIslandView()

        val internalFilter = IntentFilter().apply {
            addAction(IslandPrefs.ACTION_UPDATE_ISLAND)
            addAction(IslandPrefs.ACTION_SIMULATE_SPEN)
            addAction(IslandPrefs.ACTION_CLEAR_NAV)
            addAction(IslandPrefs.ACTION_CLEAR_MEDIA)
            addAction(IslandPrefs.ACTION_CLEAR_TIMER)
            addAction(IslandPrefs.ACTION_RELOAD_CONFIG)
            addAction(IslandPrefs.ACTION_AUTO_CALIBRATE)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(internalReceiver, internalFilter, RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(internalReceiver, internalFilter)
        }

        val systemFilter = IntentFilter().apply {
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(ACTION_SAMSUNG_PEN_INSERT)
            addAction(ACTION_SAMSUNG_ANDROID_PEN_INSERT)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(systemEventReceiver, systemFilter, RECEIVER_EXPORTED)
        } else {
            registerReceiver(systemEventReceiver, systemFilter)
        }

        handler.post(tickerRunnable)
        updateOrientationVisibility(resources.configuration.orientation)
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupIslandView() {
        islandContainer = FrameLayout(this).apply {
            background = GradientDrawable().apply {
                setColor(Color.BLACK)
                cornerRadius = dp(50f).toFloat()
            }
            elevation = dp(10f).toFloat()
        }

        // --- 1. Compact Split-Pill Row (สมมาตรซ้าย-ขวา เว้นรูกล้องตรงกลาง) ---
        compactRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            visibility = View.GONE
        }

        compactLeftSlot = FrameLayout(this)
        compactArtView = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            setImageResource(R.drawable.ic_music_note)
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    outline.setRoundRect(0, 0, view.width, view.height, dp(6f).toFloat())
                }
            }
            clipToOutline = true
        }
        val leftArtLp = FrameLayout.LayoutParams(dp(22f), dp(22f), Gravity.END or Gravity.CENTER_VERTICAL)
        compactLeftSlot.addView(compactArtView, leftArtLp)

        compactCenterSpacer = Space(this)

        compactRightSlot = FrameLayout(this)
        equalizerView = EqualizerView(this)
        val eqLp = FrameLayout.LayoutParams(dp(20f), dp(14f), Gravity.START or Gravity.CENTER_VERTICAL)

        compactBadgeText = TextView(this).apply {
            setTextColor(Color.parseColor("#38BDF8"))
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            visibility = View.GONE
        }
        val badgeLp = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT,
            FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.START or Gravity.CENTER_VERTICAL
        )

        compactRightSlot.addView(equalizerView, eqLp)
        compactRightSlot.addView(compactBadgeText, badgeLp)

        compactRow.addView(compactLeftSlot, LinearLayout.LayoutParams(dp(34f), FrameLayout.LayoutParams.MATCH_PARENT))
        compactRow.addView(compactCenterSpacer, LinearLayout.LayoutParams(dp(84f), 1))
        compactRow.addView(compactRightSlot, LinearLayout.LayoutParams(dp(34f), FrameLayout.LayoutParams.MATCH_PARENT))

        // --- 2. Expanded Card Container ---
        expandedContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16f), dp(12f), dp(16f), dp(10f))
            visibility = View.GONE
        }

        topContentRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        albumArtView = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            visibility = View.GONE
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    outline.setRoundRect(0, 0, view.width, view.height, dp(10f).toFloat())
                }
            }
            clipToOutline = true
        }
        val artParams = LinearLayout.LayoutParams(dp(46f), dp(46f)).apply {
            marginEnd = dp(12f)
        }

        val textColumn = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val textColParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)

        titleText = TextView(this).apply {
            setTextColor(Color.WHITE)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }

        subtitleText = TextView(this).apply {
            setTextColor(Color.parseColor("#E5E7EB"))
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }

        subInfoText = TextView(this).apply {
            setTextColor(Color.parseColor("#38BDF8"))
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            visibility = View.GONE
        }

        textColumn.addView(titleText)
        textColumn.addView(subtitleText)
        textColumn.addView(subInfoText)
        topContentRow.addView(albumArtView, artParams)
        topContentRow.addView(textColumn, textColParams)

        // --- เมนูทางลัด S Pen แบบปรับแต่งได้ 3 ช่อง ---
        spenActionsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            visibility = View.GONE
        }
        val spenRowParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            topMargin = dp(10f)
        }

        val chip1 = createSpenChipButton(1)
        val chip2 = createSpenChipButton(2)
        val chip3 = createSpenChipButton(3)
        spenChipButtons = listOf(chip1, chip2, chip3)

        spenChipButtons.forEach { chip ->
            spenActionsRow.addView(chip, LinearLayout.LayoutParams(0, dp(34f), 1f).apply {
                marginStart = dp(3f)
                marginEnd = dp(3f)
            })
        }
        refreshSpenShortcutButtons()

        // แถบเวลาเพลง (Elapsed + SeekBar + Duration)
        progressRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = View.GONE
        }
        val progressRowParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            topMargin = dp(8f)
        }

        elapsedText = TextView(this).apply {
            setTextColor(Color.parseColor("#9CA3AF"))
            text = "0:00"
        }

        musicSeekBar = SeekBar(this).apply {
            max = 1000
            progressDrawable.setTint(Color.WHITE)
            thumb.setTint(Color.WHITE)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                    if (fromUser && mediaDurationMs > 0L) {
                        val targetMs = (mediaDurationMs * (progress / 1000f)).toLong()
                        elapsedText.text = formatDuration(targetMs)
                    }
                }

                override fun onStartTrackingTouch(sb: SeekBar?) {
                    isUserSeeking = true
                    handler.removeCallbacks(autoCollapseRunnable)
                }

                override fun onStopTrackingTouch(sb: SeekBar?) {
                    isUserSeeking = false
                    if (mediaDurationMs > 0L) {
                        val targetMs = (mediaDurationMs * ((sb?.progress ?: 0) / 1000f)).toLong()
                        IslandNotificationService.activeMediaController?.transportControls?.seekTo(targetMs)
                        mediaPositionMs = targetMs
                        mediaUpdateTimeMs = SystemClock.elapsedRealtime()
                    }
                    resetAutoCollapseTimer()
                }
            })
        }
        val seekParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)

        durationText = TextView(this).apply {
            setTextColor(Color.parseColor("#9CA3AF"))
            text = "0:00"
        }

        progressRow.addView(elapsedText)
        progressRow.addView(musicSeekBar, seekParams)
        progressRow.addView(durationText)

        // แถวปุ่มควบคุมเพลง
        mediaControlsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            visibility = View.GONE
        }
        val controlsRowParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            topMargin = dp(2f)
        }

        val btnPrev = createMediaButton(R.drawable.ic_prev) {
            IslandNotificationService.activeMediaController?.transportControls?.skipToPrevious()
            resetAutoCollapseTimer()
        }

        btnPlayPause = createMediaButton(R.drawable.ic_pause) {
            val controller = IslandNotificationService.activeMediaController
            if (controller != null) {
                val playing = controller.playbackState?.state == PlaybackState.STATE_PLAYING
                if (playing) {
                    controller.transportControls.pause()
                    isMediaPlaying = false
                    btnPlayPause.setImageResource(R.drawable.ic_play)
                } else {
                    controller.transportControls.play()
                    isMediaPlaying = true
                    btnPlayPause.setImageResource(R.drawable.ic_pause)
                }
            }
            resetAutoCollapseTimer()
        }

        val btnNext = createMediaButton(R.drawable.ic_next) {
            IslandNotificationService.activeMediaController?.transportControls?.skipToNext()
            resetAutoCollapseTimer()
        }

        mediaControlsRow.addView(btnPrev)
        mediaControlsRow.addView(btnPlayPause)
        mediaControlsRow.addView(btnNext)

        expandedContainer.addView(topContentRow)
        expandedContainer.addView(spenActionsRow, spenRowParams)
        expandedContainer.addView(progressRow, progressRowParams)
        expandedContainer.addView(mediaControlsRow, controlsRowParams)

        islandContainer.addView(
            compactRow,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        )
        islandContainer.addView(
            expandedContainer,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        )

        // Gestures: แตะ 1 ครั้ง, แตะค้าง, ปัดซ้าย/ขวา
        val touchSlop = ViewConfiguration.get(this).scaledTouchSlop
        var downX = 0f
        var downY = 0f
        var isLongPressed = false
        val longPressRunnable = Runnable {
            isLongPressed = true
            handler.removeCallbacks(autoCollapseRunnable)
            if (state == IslandState.EXPANDED) {
                isSpenMenuShowing = false
                transitionTo(determineRestingState())
            } else if (hasActiveNav || hasActiveMedia || hasActiveTimer || currentActionIntent != null) {
                prepareExpandedContentFromActive()
                transitionTo(IslandState.EXPANDED)
            }
        }

        islandContainer.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX
                    downY = event.rawY
                    isLongPressed = false
                    handler.postDelayed(longPressRunnable, 450L)
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (abs(event.rawX - downX) > touchSlop || abs(event.rawY - downY) > touchSlop) {
                        handler.removeCallbacks(longPressRunnable)
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    handler.removeCallbacks(longPressRunnable)
                    val dx = event.rawX - downX
                    if (abs(dx) > dp(36f)) {
                        collapseIslandImmediately()
                    } else if (!isLongPressed && abs(dx) <= touchSlop) {
                        if (state == IslandState.EXPANDED) {
                            currentActionIntent?.let {
                                try {
                                    it.send()
                                } catch (_: Exception) {
                                }
                            }
                            collapseIslandImmediately()
                        } else if (hasActiveNav || hasActiveMedia || hasActiveTimer || expandedModeType != "NONE") {
                            prepareExpandedContentFromActive()
                            transitionTo(IslandState.EXPANDED)
                            resetAutoCollapseTimer()
                        }
                    }
                    true
                }
                MotionEvent.ACTION_CANCEL -> {
                    handler.removeCallbacks(longPressRunnable)
                    true
                }
                else -> false
            }
        }

        val idleW = IslandPrefs.getIdleWidth(this).toFloat()
        val idleH = IslandPrefs.getIdleHeight(this).toFloat()

        params = WindowManager.LayoutParams(
            dp(idleW),
            dp(idleH),
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            x = dp(IslandPrefs.getOffsetX(this@IslandOverlayService).toFloat())
            y = dp(IslandPrefs.getOffsetY(this@IslandOverlayService).toFloat())
            layoutInDisplayCutoutMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            } else {
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }

        windowManager.addView(islandContainer, params)
        refreshAllTypography()
    }

    private fun createSpenChipButton(slotIndex: Int): TextView {
        return TextView(this).apply {
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(dp(6f), dp(4f), dp(6f), dp(4f))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#1E293B"))
                cornerRadius = dp(17f).toFloat()
                setStroke(dp(1f), Color.parseColor("#38BDF8"))
            }
            setOnClickListener {
                val targetValue = IslandPrefs.getSpenShortcutSlot(this@IslandOverlayService, slotIndex)
                executeSpenSlotAction(targetValue)
            }
        }
    }

    private fun refreshSpenShortcutButtons() {
        if (!::spenChipButtons.isInitialized) return
        spenChipButtons.forEachIndexed { idx, chip ->
            val slotValue = IslandPrefs.getSpenShortcutSlot(this, idx + 1)
            chip.text = IslandPrefs.resolveSpenSlotChipLabel(this, slotValue)
        }
    }

    private fun executeSpenSlotAction(slotValue: String) {
        collapseIslandImmediately()
        when (slotValue) {
            IslandPrefs.SPEN_BUILTIN_NOTES -> openSamsungNotes()
            IslandPrefs.SPEN_BUILTIN_AI_SELECT -> {
                handler.postDelayed({ triggerAiSelectOrCapture() }, 200L)
            }
            IslandPrefs.SPEN_BUILTIN_TRANSLATE -> openTranslatorApp()
            else -> openPackageByName(slotValue)
        }
    }

    private fun openPackageByName(pkg: String) {
        val launchIntent = packageManager.getLaunchIntentForPackage(pkg)?.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (launchIntent != null) {
            try {
                startActivity(launchIntent)
            } catch (_: Exception) {
                Toast.makeText(this, "ไม่สามารถเปิดแอปที่เลือกได้", Toast.LENGTH_SHORT).show()
            }
        } else {
            Toast.makeText(this, "ไม่พบแอปในเครื่อง กรุณาเลือกใหม่ในหน้าตั้งค่า", Toast.LENGTH_SHORT).show()
        }
    }

    private fun createMediaButton(iconRes: Int, onClick: () -> Unit): ImageButton {
        return ImageButton(this).apply {
            setImageResource(iconRes)
            setBackgroundColor(Color.TRANSPARENT)
            setPadding(dp(20f), dp(4f), dp(20f), dp(4f))
            setOnClickListener { onClick() }
        }
    }

    private fun getFontScaleMultiplier(): Float {
        return IslandPrefs.getFontScalePercent(this) / 100f
    }

    private fun refreshAllTypography() {
        if (!::islandContainer.isInitialized) return
        val scale = getFontScaleMultiplier()

        SystemFontHelper.applyToTextView(compactBadgeText, forceBold = true)
        compactBadgeText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f * scale)

        SystemFontHelper.applyToTextView(titleText, forceBold = true)
        titleText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f * scale)

        SystemFontHelper.applyToTextView(subtitleText, forceBold = false)
        subtitleText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f * scale)

        SystemFontHelper.applyToTextView(subInfoText, forceBold = false)
        subInfoText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f * scale)

        SystemFontHelper.applyToTextView(elapsedText, forceBold = false)
        elapsedText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f * scale)

        SystemFontHelper.applyToTextView(durationText, forceBold = false)
        durationText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f * scale)

        if (::spenChipButtons.isInitialized) {
            spenChipButtons.forEach { chip ->
                SystemFontHelper.applyToTextView(chip, forceBold = true)
                chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f * scale)
            }
        }
    }

    private fun collapseIslandImmediately() {
        handler.removeCallbacks(autoCollapseRunnable)
        isSpenMenuShowing = false
        transitionTo(determineRestingState())
    }

    private fun openSamsungNotes() {
        val launchIntent = packageManager.getLaunchIntentForPackage(SAMSUNG_NOTES_PKG)?.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (launchIntent != null) {
            startActivity(launchIntent)
        } else {
            Toast.makeText(this, "ไม่พบแอป Samsung Notes ในเครื่อง", Toast.LENGTH_SHORT).show()
        }
    }

    private fun triggerAiSelectOrCapture() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val ok = performGlobalAction(GLOBAL_ACTION_TAKE_SCREENSHOT)
            if (ok) return
        }
        Toast.makeText(this, "ไม่สามารถเรียก AI Select บนหน้าจอนี้ได้", Toast.LENGTH_SHORT).show()
    }

    private fun openTranslatorApp() {
        val interpreterIntent = packageManager.getLaunchIntentForPackage(SAMSUNG_INTERPRETER_PKG)?.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (interpreterIntent != null) {
            startActivity(interpreterIntent)
            return
        }

        val googleTranslateIntent = packageManager.getLaunchIntentForPackage(GOOGLE_TRANSLATE_PKG)?.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (googleTranslateIntent != null) {
            startActivity(googleTranslateIntent)
            return
        }

        val webTranslate = Intent(Intent.ACTION_VIEW, Uri.parse("https://translate.google.com")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            startActivity(webTranslate)
        } catch (_: Exception) {
            Toast.makeText(this, "ไม่พบแอปแปลภาษา", Toast.LENGTH_SHORT).show()
        }
    }

    private fun resetIconViewTransforms() {
        iconAnimatorSet?.cancel()
        iconAnimatorSet = null
        albumArtView.clearColorFilter()
        albumArtView.rotation = 0f
        albumArtView.scaleX = 1f
        albumArtView.scaleY = 1f
        albumArtView.translationX = 0f
        albumArtView.translationY = 0f
    }

    private fun showSPenAnimationBanner(isInserted: Boolean) {
        resetIconViewTransforms()
        refreshAllTypography()
        refreshSpenShortcutButtons()

        albumArtView.setImageResource(R.drawable.ic_spen)
        albumArtView.visibility = View.VISIBLE
        subInfoText.visibility = View.GONE
        progressRow.visibility = View.GONE
        mediaControlsRow.visibility = View.GONE

        if (!isInserted) {
            // ดึงปากกา S Pen ออก
            val showMenu = IslandPrefs.isSpenMenuEnabled(this)
            isSpenMenuShowing = showMenu
            expandedModeType = if (showMenu) "SPEN_MENU" else "SPEN"

            titleText.setTextColor(Color.parseColor("#38BDF8"))
            titleText.text = "ดึงปากกา S Pen ออกแล้ว"
            subtitleText.text = if (showMenu) {
                "เลือกทางลัดด้านล่าง หรือปัดซ้าย/ขวาเพื่อปิด"
            } else {
                "พร้อมจดโน้ตและวาดภาพ • แตะเพื่อเปิดแอปหลัก"
            }
            subtitleText.visibility = View.VISIBLE
            spenActionsRow.visibility = if (showMenu) View.VISIBLE else View.GONE
            albumArtView.setColorFilter(Color.parseColor("#38BDF8"))

            val primarySlot = IslandPrefs.getSpenShortcutSlot(this, 1)
            val primaryLaunch = when (primarySlot) {
                IslandPrefs.SPEN_BUILTIN_NOTES -> packageManager.getLaunchIntentForPackage(SAMSUNG_NOTES_PKG)
                IslandPrefs.SPEN_BUILTIN_TRANSLATE ->
                    packageManager.getLaunchIntentForPackage(SAMSUNG_INTERPRETER_PKG)
                        ?: packageManager.getLaunchIntentForPackage(GOOGLE_TRANSLATE_PKG)
                IslandPrefs.SPEN_BUILTIN_AI_SELECT -> null
                else -> packageManager.getLaunchIntentForPackage(primarySlot)
            }
            currentActionIntent = if (primaryLaunch != null) {
                PendingIntent.getActivity(
                    this,
                    501,
                    primaryLaunch,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            } else {
                null
            }
        } else {
            // เก็บปากกา S Pen เข้าที่
            isSpenMenuShowing = false
            expandedModeType = "SPEN"
            spenActionsRow.visibility = View.GONE

            titleText.setTextColor(Color.parseColor("#4ADE80"))
            titleText.text = "เก็บปากกา S Pen เข้าที่แล้ว"
            subtitleText.text = "ล็อกเข้าช่องเก็บปากกาเรียบร้อย"
            subtitleText.visibility = View.VISIBLE
            albumArtView.setColorFilter(Color.parseColor("#4ADE80"))
            currentActionIntent = null
        }

        if (state == IslandState.EXPANDED) {
            refreshExpandedHeight()
        } else {
            transitionTo(IslandState.EXPANDED)
        }

        // แอนิเมชันเฉพาะตัวของไอคอน S Pen
        iconAnimatorSet = AnimatorSet().apply {
            if (!isInserted) {
                albumArtView.scaleX = 0.55f
                albumArtView.scaleY = 0.55f
                albumArtView.rotation = -42f
                albumArtView.translationY = dp(8f).toFloat()
                playTogether(
                    ObjectAnimator.ofFloat(albumArtView, View.SCALE_X, 0.55f, 1.08f, 1f),
                    ObjectAnimator.ofFloat(albumArtView, View.SCALE_Y, 0.55f, 1.08f, 1f),
                    ObjectAnimator.ofFloat(albumArtView, View.ROTATION, -42f, 6f, 0f),
                    ObjectAnimator.ofFloat(albumArtView, View.TRANSLATION_Y, dp(8f).toFloat(), 0f)
                )
                duration = 420L
                interpolator = OvershootInterpolator(1.4f)
            } else {
                albumArtView.translationY = -dp(10f).toFloat()
                albumArtView.rotation = 18f
                playTogether(
                    ObjectAnimator.ofFloat(albumArtView, View.TRANSLATION_Y, -dp(10f).toFloat(), 0f),
                    ObjectAnimator.ofFloat(albumArtView, View.ROTATION, 18f, 0f),
                    ObjectAnimator.ofFloat(albumArtView, View.SCALE_X, 1.15f, 0.95f, 1f),
                    ObjectAnimator.ofFloat(albumArtView, View.SCALE_Y, 1.15f, 0.95f, 1f)
                )
                duration = 380L
                interpolator = DecelerateInterpolator()
            }
            start()
        }

        if (isSpenMenuShowing) {
            handler.removeCallbacks(autoCollapseRunnable)
            val menuDelayMs = max(IslandPrefs.getAutoCollapseSec(this), 6) * 1000L
            handler.postDelayed(autoCollapseRunnable, menuDelayMs)
        } else {
            resetAutoCollapseTimer()
        }
    }

    private fun handleIslandUpdate(intent: Intent) {
        val type = intent.getStringExtra("type") ?: "NOTIFICATION"
        val title = intent.getStringExtra("title") ?: return
        val subtitle = intent.getStringExtra("subtitle") ?: ""
        val subInfo = intent.getStringExtra("subInfo") ?: ""
        val playing = intent.getBooleanExtra("isPlaying", false)
        val pendingIntent: PendingIntent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra("intent", PendingIntent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra("intent")
        }

        isSpenMenuShowing = false
        spenActionsRow.visibility = View.GONE

        when (type) {
            "NAVIGATION" -> {
                val iconBmp: Bitmap? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra("albumArt", Bitmap::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra("albumArt")
                }

                val instructionChanged = subtitle.isNotEmpty() && subtitle != navInstruction
                hasActiveNav = true
                navDistance = title
                navInstruction = subtitle
                navEta = subInfo
                if (iconBmp != null) navTurnIcon = iconBmp
                navIntent = pendingIntent

                updateCompactVisuals()

                if (state == IslandState.EXPANDED && expandedModeType == "NAVIGATION") {
                    bindNavToExpanded()
                    refreshExpandedHeight()
                } else if (instructionChanged) {
                    bindNavToExpanded()
                    transitionTo(IslandState.EXPANDED)
                    resetAutoCollapseTimer()
                } else if (state != IslandState.EXPANDED) {
                    transitionTo(IslandState.COMPACT)
                }
            }

            "MEDIA" -> {
                val art: Bitmap? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra("albumArt", Bitmap::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra("albumArt")
                }

                val trackChanged = title != mediaTitle
                hasActiveMedia = true
                isMediaPlaying = playing
                mediaTitle = title
                mediaArtist = subtitle
                mediaArt = art
                mediaIntent = pendingIntent
                mediaDurationMs = intent.getLongExtra("durationMs", 0L)
                mediaPositionMs = intent.getLongExtra("positionMs", 0L)
                mediaUpdateTimeMs = intent.getLongExtra("updateTimeMs", SystemClock.elapsedRealtime())
                mediaSpeed = intent.getFloatExtra("playbackSpeed", 1.0f)

                updateCompactVisuals()

                if (!playing) {
                    if (state == IslandState.EXPANDED && expandedModeType == "MEDIA") {
                        btnPlayPause.setImageResource(R.drawable.ic_play)
                    }
                    transitionTo(determineRestingState())
                    return
                }

                if (state == IslandState.EXPANDED && expandedModeType == "MEDIA") {
                    bindMediaToExpanded()
                    refreshExpandedHeight()
                    resetAutoCollapseTimer()
                } else if (trackChanged && !hasActiveNav) {
                    bindMediaToExpanded()
                    transitionTo(IslandState.EXPANDED)
                    resetAutoCollapseTimer()
                } else if (state != IslandState.EXPANDED) {
                    transitionTo(determineRestingState())
                }
            }

            "TIMER" -> {
                hasActiveTimer = true
                timerTitle = title
                timerTargetWhenMs = intent.getLongExtra("targetWhenMs", 0L)
                timerIsCountDown = intent.getBooleanExtra("isCountDown", true)
                timerIntent = pendingIntent

                updateCompactVisuals()
                if (state == IslandState.IDLE) {
                    transitionTo(IslandState.COMPACT)
                }
            }

            else -> {
                expandedModeType = "NOTIFICATION"
                resetIconViewTransforms()
                currentActionIntent = pendingIntent

                titleText.setTextColor(Color.WHITE)
                titleText.text = title
                subtitleText.text = subtitle
                subtitleText.visibility = if (subtitle.isNotEmpty()) View.VISIBLE else View.GONE
                subInfoText.visibility = View.GONE
                albumArtView.visibility = View.GONE
                progressRow.visibility = View.GONE
                mediaControlsRow.visibility = View.GONE

                if (state == IslandState.EXPANDED) {
                    refreshExpandedHeight()
                } else {
                    transitionTo(IslandState.EXPANDED)
                }
                resetAutoCollapseTimer()
            }
        }
    }

    private fun showChargingBanner(level: Int) {
        expandedModeType = "CHARGING"
        isSpenMenuShowing = false
        spenActionsRow.visibility = View.GONE
        resetIconViewTransforms()
        currentActionIntent = null

        titleText.setTextColor(Color.parseColor("#4ADE80"))
        titleText.text = "⚡ กำลังชาร์จแบตเตอรี่"
        subtitleText.text = if (level in 1..100) "ระดับแบตเตอรี่ปัจจุบัน $level%" else "เชื่อมต่อสายชาร์จแล้ว"
        subtitleText.visibility = View.VISIBLE
        subInfoText.visibility = View.GONE
        albumArtView.visibility = View.GONE
        progressRow.visibility = View.GONE
        mediaControlsRow.visibility = View.GONE

        if (state == IslandState.EXPANDED) {
            refreshExpandedHeight()
        } else {
            transitionTo(IslandState.EXPANDED)
        }
        resetAutoCollapseTimer()
    }

    private fun prepareExpandedContentFromActive() {
        isSpenMenuShowing = false
        spenActionsRow.visibility = View.GONE
        if (hasActiveNav) {
            bindNavToExpanded()
        } else if (hasActiveMedia) {
            bindMediaToExpanded()
        } else if (hasActiveTimer) {
            expandedModeType = "TIMER"
            resetIconViewTransforms()
            currentActionIntent = timerIntent
            titleText.setTextColor(Color.parseColor("#FBBF24"))
            titleText.text = "⏱ $timerTitle"
            subtitleText.text = formatTimerText()
            subtitleText.visibility = View.VISIBLE
            subInfoText.visibility = View.GONE
            albumArtView.visibility = View.GONE
            progressRow.visibility = View.GONE
            mediaControlsRow.visibility = View.GONE
        }
    }

    private fun bindNavToExpanded() {
        expandedModeType = "NAVIGATION"
        spenActionsRow.visibility = View.GONE
        resetIconViewTransforms()
        currentActionIntent = navIntent

        titleText.setTextColor(Color.WHITE)
        titleText.text = navDistance
        subtitleText.text = navInstruction
        subtitleText.visibility = if (navInstruction.isNotEmpty()) View.VISIBLE else View.GONE

        if (navEta.isNotEmpty()) {
            subInfoText.text = navEta
            subInfoText.visibility = View.VISIBLE
        } else {
            subInfoText.visibility = View.GONE
        }

        if (navTurnIcon != null) {
            albumArtView.setImageBitmap(navTurnIcon)
        } else {
            albumArtView.setImageResource(R.drawable.ic_nav_turn_left)
        }
        albumArtView.visibility = View.VISIBLE
        progressRow.visibility = View.GONE
        mediaControlsRow.visibility = View.GONE
    }

    private fun bindMediaToExpanded() {
        expandedModeType = "MEDIA"
        spenActionsRow.visibility = View.GONE
        resetIconViewTransforms()
        currentActionIntent = mediaIntent

        titleText.setTextColor(Color.WHITE)
        titleText.text = "🎵 $mediaTitle"
        subtitleText.text = mediaArtist
        subtitleText.visibility = if (mediaArtist.isNotEmpty()) View.VISIBLE else View.GONE
        subInfoText.visibility = View.GONE

        if (mediaArt != null) {
            albumArtView.setImageBitmap(mediaArt)
            albumArtView.visibility = View.VISIBLE
        } else {
            albumArtView.visibility = View.GONE
        }

        btnPlayPause.setImageResource(if (isMediaPlaying) R.drawable.ic_pause else R.drawable.ic_play)
        progressRow.visibility = if (mediaDurationMs > 0L) View.VISIBLE else View.GONE
        mediaControlsRow.visibility = View.VISIBLE
        updateMediaSeekBarUI()
    }

    private fun isWideCompactMode(): Boolean {
        return (hasActiveNav && IslandPrefs.isNavEnabled(this)) || hasActiveTimer
    }

    private fun getCompactTotalWidthDp(): Float {
        val idleW = IslandPrefs.getIdleWidth(this).toFloat()
        return if (isWideCompactMode()) idleW + 104f else idleW + 68f
    }

    private fun updateCompactVisuals() {
        val idleW = IslandPrefs.getIdleWidth(this).toFloat()
        val wideCompact = isWideCompactMode()
        val sideSlotDp = if (wideCompact) 62f else 34f
        val spacerDp = max(32f, idleW - 20f)

        (compactLeftSlot.layoutParams as LinearLayout.LayoutParams).width = dp(sideSlotDp)
        (compactCenterSpacer.layoutParams as LinearLayout.LayoutParams).width = dp(spacerDp)
        (compactRightSlot.layoutParams as LinearLayout.LayoutParams).width = dp(sideSlotDp)

        if (hasActiveNav && IslandPrefs.isNavEnabled(this)) {
            equalizerView.stopAnimation()
            equalizerView.visibility = View.GONE

            if (navTurnIcon != null) {
                compactArtView.setImageBitmap(navTurnIcon)
            } else {
                compactArtView.setImageResource(R.drawable.ic_nav_turn_left)
            }
            compactArtView.visibility = View.VISIBLE

            compactBadgeText.setTextColor(Color.parseColor("#38BDF8"))
            compactBadgeText.text = navDistance
            compactBadgeText.visibility = View.VISIBLE
        } else if (hasActiveMedia && isMediaPlaying && IslandPrefs.isCompactMediaEnabled(this)) {
            if (mediaArt != null) {
                compactArtView.setImageBitmap(mediaArt)
            } else {
                compactArtView.setImageResource(R.drawable.ic_music_note)
            }
            compactArtView.visibility = View.VISIBLE
            compactBadgeText.visibility = View.GONE
            equalizerView.visibility = View.VISIBLE
            if (state == IslandState.COMPACT) equalizerView.startAnimation()
        } else if (hasActiveTimer) {
            equalizerView.stopAnimation()
            equalizerView.visibility = View.GONE
            compactArtView.visibility = View.GONE
            compactBadgeText.setTextColor(Color.parseColor("#FBBF24"))
            compactBadgeText.text = formatTimerText()
            compactBadgeText.visibility = View.VISIBLE
        } else {
            equalizerView.stopAnimation()
        }
    }

    private fun determineRestingState(): IslandState {
        val showNav = hasActiveNav && IslandPrefs.isNavEnabled(this)
        val showCompactMedia = hasActiveMedia && isMediaPlaying && IslandPrefs.isCompactMediaEnabled(this)
        return if (showNav || showCompactMedia || hasActiveTimer) {
            IslandState.COMPACT
        } else {
            IslandState.IDLE
        }
    }

    private fun getExpandedHeightDp(): Float {
        val baseHeight = when (expandedModeType) {
            "MEDIA" -> expandedMediaHeightDp
            "SPEN_MENU" -> expandedSpenMenuHeightDp
            "NAVIGATION" -> expandedNavHeightDp
            else -> expandedCompactHeightDp
        }
        val extraScale = (getFontScaleMultiplier() - 1f).coerceAtLeast(0f)
        return baseHeight + (extraScale * 26f)
    }

    private fun transitionTo(target: IslandState) {
        updateCompactVisuals()

        val idleW = IslandPrefs.getIdleWidth(this).toFloat()
        val idleH = IslandPrefs.getIdleHeight(this).toFloat()

        val endW = when (target) {
            IslandState.IDLE -> dp(idleW)
            IslandState.COMPACT -> dp(getCompactTotalWidthDp())
            IslandState.EXPANDED -> dp(expandedWidthDp)
        }

        val endH = when (target) {
            IslandState.IDLE -> dp(idleH)
            IslandState.COMPACT -> dp(max(idleH, 34f))
            IslandState.EXPANDED -> dp(getExpandedHeightDp())
        }

        if (state == target && params.width == endW && params.height == endH) return
        state = target

        compactRow.visibility = if (target == IslandState.COMPACT) View.VISIBLE else View.GONE
        expandedContainer.visibility = if (target == IslandState.EXPANDED) View.VISIBLE else View.GONE

        val showEq = target == IslandState.COMPACT &&
                !(hasActiveNav && IslandPrefs.isNavEnabled(this)) &&
                hasActiveMedia && isMediaPlaying
        if (showEq) {
            equalizerView.startAnimation()
        } else {
            equalizerView.stopAnimation()
        }

        val startW = params.width
        val startH = params.height
        val startRadius = (islandContainer.background as GradientDrawable).cornerRadius
        val endRadius = if (target == IslandState.EXPANDED) dp(28f).toFloat() else (endH / 2f)

        currentAnimator?.cancel()
        currentAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 280L
            interpolator = OvershootInterpolator(1.05f)
            addUpdateListener { anim ->
                val f = anim.animatedValue as Float
                params.width = (startW + (endW - startW) * f).toInt()
                params.height = (startH + (endH - startH) * f).toInt()
                (islandContainer.background as GradientDrawable).cornerRadius =
                    startRadius + (endRadius - startRadius) * f
                if (::islandContainer.isInitialized && islandContainer.isAttachedToWindow) {
                    windowManager.updateViewLayout(islandContainer, params)
                }
            }
            start()
        }
    }

    private fun refreshExpandedHeight() {
        if (state != IslandState.EXPANDED) return
        params.height = dp(getExpandedHeightDp())
        windowManager.updateViewLayout(islandContainer, params)
    }

    private fun updateLiveTickers() {
        if (hasActiveMedia && state == IslandState.EXPANDED && expandedModeType == "MEDIA") {
            updateMediaSeekBarUI()
        }
        if (hasActiveTimer && !(hasActiveNav && IslandPrefs.isNavEnabled(this))) {
            val formatted = formatTimerText()
            if (state == IslandState.COMPACT) {
                compactBadgeText.text = formatted
            } else if (state == IslandState.EXPANDED && expandedModeType == "TIMER") {
                subtitleText.text = formatted
            }
        }
    }

    private fun updateMediaSeekBarUI() {
        if (mediaDurationMs <= 0L || isUserSeeking) return
        val controller = IslandNotificationService.activeMediaController
        val pb = controller?.playbackState
        val currentPos = if (pb != null) {
            val delta = if (pb.state == PlaybackState.STATE_PLAYING) {
                ((SystemClock.elapsedRealtime() - pb.lastPositionUpdateTime) * pb.playbackSpeed).toLong()
            } else 0L
            (pb.position + delta).coerceIn(0L, mediaDurationMs)
        } else {
            val delta = if (isMediaPlaying) {
                ((SystemClock.elapsedRealtime() - mediaUpdateTimeMs) * mediaSpeed).toLong()
            } else 0L
            (mediaPositionMs + delta).coerceIn(0L, mediaDurationMs)
        }

        elapsedText.text = formatDuration(currentPos)
        durationText.text = formatDuration(mediaDurationMs)
        musicSeekBar.progress = ((currentPos * 1000L) / mediaDurationMs).toInt().coerceIn(0, 1000)
    }

    private fun formatDuration(ms: Long): String {
        val totalSec = (ms / 1000L).coerceAtLeast(0L)
        val min = totalSec / 60L
        val sec = totalSec % 60L
        return String.format(Locale.US, "%d:%02d", min, sec)
    }

    private fun formatTimerText(): String {
        val now = System.currentTimeMillis()
        val diffMs = if (timerIsCountDown) {
            (timerTargetWhenMs - now).coerceAtLeast(0L)
        } else {
            (now - timerTargetWhenMs).coerceAtLeast(0L)
        }
        val totalSec = diffMs / 1000L
        val hrs = totalSec / 3600L
        val min = (totalSec % 3600L) / 60L
        val sec = totalSec % 60L
        return if (hrs > 0L) {
            String.format(Locale.US, "%d:%02d:%02d", hrs, min, sec)
        } else {
            String.format(Locale.US, "%02d:%02d", min, sec)
        }
    }

    private fun performAutoCalibrate() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            Toast.makeText(this, "อุปกรณ์ไม่รองรับ DisplayCutout API", Toast.LENGTH_SHORT).show()
            return
        }

        val cutout = islandContainer.rootWindowInsets?.displayCutout
            ?: windowManager.currentWindowMetrics.windowInsets.displayCutout
        val rect = cutout?.boundingRects?.firstOrNull()

        if (rect == null) {
            Toast.makeText(this, "ไม่พบข้อมูลรูกล้องจากระบบ ใช้ค่ามาตรฐาน S25 Ultra แทน", Toast.LENGTH_SHORT).show()
            IslandPrefs.resetDefaults(this)
        } else {
            val density = resources.displayMetrics.density
            val screenWidth = windowManager.currentWindowMetrics.bounds.width()
            val padPx = dp(3f)

            val offsetX = ((rect.centerX() - screenWidth / 2f) / density).roundToInt().coerceIn(-100, 100)
            val offsetY = ((rect.top - padPx).coerceAtLeast(0) / density).roundToInt().coerceIn(0, 60)
            val pillH = ((rect.height() + padPx * 2) / density).roundToInt().coerceIn(22, 60)
            val pillW = ((rect.width() + dp(62f)) / density).roundToInt().coerceIn(72, 200)

            IslandPrefs.setOffsetX(this, offsetX)
            IslandPrefs.setOffsetY(this, offsetY)
            IslandPrefs.setIdleWidth(this, pillW)
            IslandPrefs.setIdleHeight(this, pillH)

            Toast.makeText(
                this,
                "จัดตำแหน่งครอบกล้องสำเร็จ (X:$offsetX, Y:$offsetY, ${pillW}x${pillH}dp)",
                Toast.LENGTH_SHORT
            ).show()
        }

        applySavedLayoutConfig()
        sendBroadcast(Intent(IslandPrefs.ACTION_CALIBRATION_UPDATED).setPackage(packageName))
    }

    private fun resetAutoCollapseTimer() {
        handler.removeCallbacks(autoCollapseRunnable)
        val delayMs = IslandPrefs.getAutoCollapseSec(this) * 1000L
        handler.postDelayed(autoCollapseRunnable, delayMs)
    }

    private fun applySavedLayoutConfig() {
        if (!::islandContainer.isInitialized) return
        refreshAllTypography()
        refreshSpenShortcutButtons()

        params.x = dp(IslandPrefs.getOffsetX(this).toFloat())
        params.y = dp(IslandPrefs.getOffsetY(this).toFloat())

        val resting = determineRestingState()
        if (state != IslandState.EXPANDED) {
            state = resting
            val idleW = IslandPrefs.getIdleWidth(this).toFloat()
            val idleH = IslandPrefs.getIdleHeight(this).toFloat()
            params.width = if (resting == IslandState.COMPACT) dp(getCompactTotalWidthDp()) else dp(idleW)
            params.height = if (resting == IslandState.COMPACT) dp(max(idleH, 34f)) else dp(idleH)
            (islandContainer.background as GradientDrawable).cornerRadius = params.height / 2f
            compactRow.visibility = if (resting == IslandState.COMPACT) View.VISIBLE else View.GONE
            updateCompactVisuals()
        } else {
            params.height = dp(getExpandedHeightDp())
        }

        windowManager.updateViewLayout(islandContainer, params)
        updateOrientationVisibility(resources.configuration.orientation)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        refreshAllTypography()
        updateOrientationVisibility(newConfig.orientation)
    }

    private fun updateOrientationVisibility(orientation: Int) {
        if (!::islandContainer.isInitialized) return
        val shouldHide = IslandPrefs.isHideInLandscape(this) &&
                orientation == Configuration.ORIENTATION_LANDSCAPE
        islandContainer.visibility = if (shouldHide) View.GONE else View.VISIBLE
    }

    private fun dp(value: Float): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, resources.displayMetrics).toInt()

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    override fun onDestroy() {
        super.onDestroy()
        handler.removeCallbacksAndMessages(null)
        currentAnimator?.cancel()
        iconAnimatorSet?.cancel()
        equalizerView.stopAnimation()
        try {
            unregisterReceiver(internalReceiver)
            unregisterReceiver(systemEventReceiver)
        } catch (_: Exception) {
        }
        if (::islandContainer.isInitialized) {
            windowManager.removeView(islandContainer)
        }
    }
}
