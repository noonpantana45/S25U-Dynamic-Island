package com.example.dynamicisland

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.util.TypedValue
import android.view.accessibility.AccessibilityManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat

class MainActivity : AppCompatActivity() {

    private lateinit var rootScrollView: ScrollView
    private lateinit var statusAccessibility: TextView
    private lateinit var statusNotification: TextView

    private lateinit var seekX: SeekBar
    private lateinit var seekY: SeekBar
    private lateinit var seekW: SeekBar
    private lateinit var seekH: SeekBar
    private lateinit var seekFontScale: SeekBar
    private lateinit var seekCollapse: SeekBar

    private lateinit var labelX: TextView
    private lateinit var labelY: TextView
    private lateinit var labelW: TextView
    private lateinit var labelH: TextView
    private lateinit var labelFontScale: TextView
    private lateinit var labelCollapse: TextView

    private lateinit var switchSpen: SwitchCompat
    private lateinit var switchSpenMenu: SwitchCompat
    private lateinit var btnSpenSlot1: Button
    private lateinit var btnSpenSlot2: Button
    private lateinit var btnSpenSlot3: Button

    private lateinit var switchNav: SwitchCompat
    private lateinit var switchCompactMedia: SwitchCompat
    private lateinit var switchLandscape: SwitchCompat
    private lateinit var switchWhitelist: SwitchCompat
    private lateinit var btnSelectApps: Button

    private var simulatedPenInserted = false

    private val calibrationReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == IslandPrefs.ACTION_CALIBRATION_UPDATED) {
                loadSavedValuesToUI()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        rootScrollView = ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#111318"))
            isFillViewport = true
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20f), dp(28f), dp(20f), dp(36f))
        }

        val title = TextView(this).apply {
            text = "S25U Dynamic Island v7.0"
            setTextColor(Color.WHITE)
            textSize = 22f
            SystemFontHelper.applyToTextView(this, forceBold = true)
        }
        val subtitle = TextView(this).apply {
            text = "ปรับขนาดฟอนต์ Island • เลือกแอปทางลัด S Pen เองได้ • ฟอนต์ตามเครื่อง"
            setTextColor(Color.parseColor("#9CA3AF"))
            textSize = 13f
            setPadding(0, dp(4f), 0, dp(16f))
            SystemFontHelper.applyToTextView(this, forceBold = false)
        }
        root.addView(title)
        root.addView(subtitle)

        // --- การ์ดที่ 1: สิทธิ์การทำงาน ---
        val permCard = createCard()
        permCard.addView(createSectionHeader("1. สิทธิ์การทำงาน (จำเป็น)"))

        statusAccessibility = TextView(this).apply {
            textSize = 13f
            setPadding(0, dp(4f), 0, dp(6f))
        }
        val btnAccessibility = Button(this).apply {
            text = "เปิดสิทธิ์แสดงผลครอบรูกล้อง (Accessibility)"
            setOnClickListener {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
        }

        statusNotification = TextView(this).apply {
            textSize = 13f
            setPadding(0, dp(10f), 0, dp(6f))
        }
        val btnNotification = Button(this).apply {
            text = "เปิดสิทธิ์อ่านเพลง นำทาง และแจ้งเตือน (Notification)"
            setOnClickListener {
                startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            }
        }

        val btnBattery = Button(this).apply {
            text = "ตั้งค่าแบตเตอรี่เป็น "ไม่จำกัด" (กันระบบปิดแอป)"
            setOnClickListener {
                val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.fromParts("package", packageName, null)
                }
                startActivity(intent)
            }
        }

        permCard.addView(statusAccessibility)
        permCard.addView(btnAccessibility)
        permCard.addView(statusNotification)
        permCard.addView(btnNotification)
        permCard.addView(btnBattery)
        root.addView(permCard)

        // --- การ์ดที่ 2: จูนตำแหน่ง ขนาดฟอนต์ และฟีเจอร์ ---
        val tuneCard = createCard()
        tuneCard.addView(createSectionHeader("2. จูนตำแหน่งรูกล้อง & ขนาดตัวอักษร"))

        val fontSyncInfo = TextView(this).apply {
            text = "Aa ซิงค์ฟอนต์จาก Samsung Store อัตโนมัติ พร้อมแถบปรับขนาดฟอนต์ด้านล่าง"
            setTextColor(Color.parseColor("#4ADE80"))
            textSize = 12f
            setPadding(0, 0, 0, dp(10f))
        }
        tuneCard.addView(fontSyncInfo)

        val btnAutoCalibrate = Button(this).apply {
            text = "🎯 จัดตำแหน่งครอบรูกล้องอัตโนมัติ (DisplayCutout)"
            setOnClickListener {
                if (!isAccessibilityServiceEnabled()) {
                    Toast.makeText(
                        this@MainActivity,
                        "กรุณาเปิดสิทธิ์ข้อ 1 (Accessibility) ก่อนกดจัดตำแหน่งอัตโนมัติ",
                        Toast.LENGTH_LONG
                    ).show()
                } else {
                    sendBroadcast(Intent(IslandPrefs.ACTION_AUTO_CALIBRATE).setPackage(packageName))
                }
            }
        }
        tuneCard.addView(btnAutoCalibrate)

        labelX = createSliderLabel()
        seekX = createSeekBar(200) { progress ->
            val valDp = progress - 100
            IslandPrefs.setOffsetX(this, valDp)
            labelX.text = "ตำแหน่งแนวนอน (X): ${valDp} dp"
            notifyOverlayConfigChanged()
        }

        labelY = createSliderLabel()
        seekY = createSeekBar(60) { progress ->
            IslandPrefs.setOffsetY(this, progress)
            labelY.text = "ระยะห่างจากขอบบน (Y): ${progress} dp"
            notifyOverlayConfigChanged()
        }

        labelW = createSliderLabel()
        seekW = createSeekBar(160) { progress ->
            val widthDp = progress + 60
            IslandPrefs.setIdleWidth(this, widthDp)
            labelW.text = "ความกว้างตอนหด: ${widthDp} dp"
            notifyOverlayConfigChanged()
        }

        labelH = createSliderLabel()
        seekH = createSeekBar(40) { progress ->
            val heightDp = progress + 20
            IslandPrefs.setIdleHeight(this, heightDp)
            labelH.text = "ความสูงตอนหด: ${heightDp} dp"
            notifyOverlayConfigChanged()
        }

        labelFontScale = createSliderLabel()
        seekFontScale = createSeekBar(65) { progress ->
            val pct = progress + 75
            IslandPrefs.setFontScalePercent(this, pct)
            labelFontScale.text = "ขนาดตัวอักษรบน Dynamic Island: ${pct}%"
            notifyOverlayConfigChanged()
        }

        labelCollapse = createSliderLabel()
        seekCollapse = createSeekBar(13) { progress ->
            val sec = progress + 2
            IslandPrefs.setAutoCollapseSec(this, sec)
            labelCollapse.text = "หดกลับอัตโนมัติหลังแจ้งเตือน: ${sec} วินาที"
        }

        switchNav = SwitchCompat(this).apply {
            text = "แสดงลูกศรเลี้ยวและระยะทางจาก Google Maps"
            setTextColor(Color.WHITE)
            setPadding(0, dp(10f), 0, dp(6f))
            setOnCheckedChangeListener { _, isChecked ->
                IslandPrefs.setNavEnabled(this@MainActivity, isChecked)
                notifyOverlayConfigChanged()
            }
        }

        switchCompactMedia = SwitchCompat(this).apply {
            text = "โหมดปกจิ๋ว + คลื่นเสียงซ้าย-ขวาขณะเปิดเพลง"
            setTextColor(Color.WHITE)
            setPadding(0, dp(6f), 0, dp(6f))
            setOnCheckedChangeListener { _, isChecked ->
                IslandPrefs.setCompactMediaEnabled(this@MainActivity, isChecked)
                notifyOverlayConfigChanged()
            }
        }

        switchLandscape = SwitchCompat(this).apply {
            text = "ซ่อนอัตโนมัติเมื่อหมุนจอแนวนอน (ดูวิดีโอ/เล่นเกม)"
            setTextColor(Color.WHITE)
            setPadding(0, dp(6f), 0, dp(10f))
            setOnCheckedChangeListener { _, isChecked ->
                IslandPrefs.setHideInLandscape(this@MainActivity, isChecked)
                notifyOverlayConfigChanged()
            }
        }

        val btnTestNav = Button(this).apply {
            text = "ทดสอบนำทาง Google Maps (ลูกศรเลี้ยว + ระยะทาง)"
            setOnClickListener {
                val navTest = Intent(IslandPrefs.ACTION_UPDATE_ISLAND).apply {
                    setPackage(packageName)
                    putExtra("type", "NAVIGATION")
                    putExtra("title", "250 ม.")
                    putExtra("subtitle", "เลี้ยวซ้ายเข้าสู่ ถ.ซุปเปอร์ไฮเวย์ เชียงใหม่-ลำปาง")
                    putExtra("subInfo", "12 นาที • 8.4 กม. • ถึงเวลา 16:05")
                    putExtra("isPlaying", true)
                }
                sendBroadcast(navTest)
            }
        }

        val btnTestMedia = Button(this).apply {
            text = "ทดสอบโหมดเล่นเพลง (ปกจิ๋ว + คลื่นเสียง + แถบเวลา)"
            setOnClickListener {
                val mediaTest = Intent(IslandPrefs.ACTION_UPDATE_ISLAND).apply {
                    setPackage(packageName)
                    putExtra("type", "MEDIA")
                    putExtra("title", "Blinding Lights")
                    putExtra("subtitle", "The Weeknd")
                    putExtra("isPlaying", true)
                    putExtra("durationMs", 200000L)
                    putExtra("positionMs", 45000L)
                    putExtra("updateTimeMs", SystemClock.elapsedRealtime())
                    putExtra("playbackSpeed", 1.0f)
                }
                sendBroadcast(mediaTest)
            }
        }

        val btnTestNotif = Button(this).apply {
            text = "ทดสอบเด้งแจ้งเตือนข้อความ (ดูขนาดฟอนต์)"
            setOnClickListener {
                val testIntent = Intent(IslandPrefs.ACTION_UPDATE_ISLAND).apply {
                    setPackage(packageName)
                    putExtra("type", "NOTIFICATION")
                    putExtra("title", "S25 Ultra Dynamic Island")
                    putExtra("subtitle", "ทดสอบขนาดฟอนต์บนแถบแจ้งเตือน ปัดซ้าย/ขวาเพื่อปิด")
                    putExtra("isPlaying", false)
                }
                sendBroadcast(testIntent)
            }
        }

        val btnReset = Button(this).apply {
            text = "รีเซ็ตค่าเริ่มต้น S25 Ultra"
            setOnClickListener {
                IslandPrefs.resetDefaults(this@MainActivity)
                loadSavedValuesToUI()
                notifyOverlayConfigChanged()
                Toast.makeText(this@MainActivity, "รีเซ็ตค่าเริ่มต้นแล้ว", Toast.LENGTH_SHORT).show()
            }
        }

        tuneCard.addView(labelX)
        tuneCard.addView(seekX)
        tuneCard.addView(labelY)
        tuneCard.addView(seekY)
        tuneCard.addView(labelW)
        tuneCard.addView(seekW)
        tuneCard.addView(labelH)
        tuneCard.addView(seekH)
        tuneCard.addView(labelFontScale)
        tuneCard.addView(seekFontScale)
        tuneCard.addView(labelCollapse)
        tuneCard.addView(seekCollapse)
        tuneCard.addView(switchNav)
        tuneCard.addView(switchCompactMedia)
        tuneCard.addView(switchLandscape)
        tuneCard.addView(btnTestNav)
        tuneCard.addView(btnTestMedia)
        tuneCard.addView(btnTestNotif)
        tuneCard.addView(btnReset)
        root.addView(tuneCard)

        // --- การ์ดที่ 3: ตั้งค่าปากกา S Pen & เลือกแอปในปุ่มลัดเองได้ ---
        val spenCard = createCard()
        spenCard.addView(createSectionHeader("3. ปากกา S Pen & เลือกแอปในปุ่มลัด"))

        switchSpen = SwitchCompat(this).apply {
            text = "แสดงแอนิเมชันแจ้งเตือนตอนดึงและเก็บปากกา S Pen"
            setTextColor(Color.WHITE)
            setPadding(0, dp(4f), 0, dp(6f))
            setOnCheckedChangeListener { _, isChecked ->
                IslandPrefs.setSpenEnabled(this@MainActivity, isChecked)
            }
        }

        switchSpenMenu = SwitchCompat(this).apply {
            text = "แสดงแถบปุ่มทางลัด 3 ช่องเมื่อดึงปากกาออก"
            setTextColor(Color.WHITE)
            setPadding(0, dp(4f), 0, dp(10f))
            setOnCheckedChangeListener { _, isChecked ->
                IslandPrefs.setSpenMenuEnabled(this@MainActivity, isChecked)
            }
        }

        btnSpenSlot1 = Button(this).apply {
            setOnClickListener { showSpenSlotPickerDialog(1) }
        }
        btnSpenSlot2 = Button(this).apply {
            setOnClickListener { showSpenSlotPickerDialog(2) }
        }
        btnSpenSlot3 = Button(this).apply {
            setOnClickListener { showSpenSlotPickerDialog(3) }
        }

        val btnTestSpen = Button(this).apply {
            text = "ทดสอบเมนูทางลัดและแอนิเมชัน S Pen (ดึงออก / เก็บเข้า)"
            setOnClickListener {
                val testIntent = Intent(IslandPrefs.ACTION_SIMULATE_SPEN).apply {
                    setPackage(packageName)
                    putExtra("penInsert", simulatedPenInserted)
                }
                sendBroadcast(testIntent)
                simulatedPenInserted = !simulatedPenInserted
            }
        }

        spenCard.addView(switchSpen)
        spenCard.addView(switchSpenMenu)
        spenCard.addView(btnSpenSlot1)
        spenCard.addView(btnSpenSlot2)
        spenCard.addView(btnSpenSlot3)
        spenCard.addView(btnTestSpen)
        root.addView(spenCard)

        // --- การ์ดที่ 4: กรองเฉพาะแอปที่อนุญาต ---
        val appCard = createCard()
        appCard.addView(createSectionHeader("4. กรองเฉพาะแอปที่ให้เด้ง (App Whitelist)"))

        switchWhitelist = SwitchCompat(this).apply {
            text = "เปิดใช้ตัวกรอง (หากปิดไว้จะแสดงทุกแอป)"
            setTextColor(Color.WHITE)
            setPadding(0, dp(6f), 0, dp(8f))
            setOnCheckedChangeListener { _, isChecked ->
                IslandPrefs.setWhitelistEnabled(this@MainActivity, isChecked)
            }
        }

        btnSelectApps = Button(this).apply {
            setOnClickListener { showAppPickerDialog() }
        }

        appCard.addView(switchWhitelist)
        appCard.addView(btnSelectApps)
        root.addView(appCard)

        rootScrollView.addView(root)
        setContentView(rootScrollView)

        SystemFontHelper.applyToViewTree(rootScrollView)

        val filter = IntentFilter(IslandPrefs.ACTION_CALIBRATION_UPDATED)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(calibrationReceiver, filter, RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(calibrationReceiver, filter)
        }

        loadSavedValuesToUI()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        SystemFontHelper.applyToViewTree(rootScrollView)
    }

    override fun onDestroy() {
        super.onDestroy()
        try {
            unregisterReceiver(calibrationReceiver)
        } catch (_: Exception) {
        }
    }

    override fun onResume() {
        super.onResume()
        SystemFontHelper.applyToViewTree(rootScrollView)
        refreshPermissionStatus()
        loadSavedValuesToUI()
    }

    private fun isAccessibilityServiceEnabled(): Boolean {
        val am = getSystemService(ACCESSIBILITY_SERVICE) as AccessibilityManager
        val enabledServices = am.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
        return enabledServices.any {
            it.resolveInfo.serviceInfo.packageName == packageName
        }
    }

    private fun refreshPermissionStatus() {
        if (isAccessibilityServiceEnabled()) {
            statusAccessibility.text = "สถานะ: ✅ เปิดใช้งานครอบรูกล้องแล้ว"
            statusAccessibility.setTextColor(Color.parseColor("#4ADE80"))
        } else {
            statusAccessibility.text = "สถานะ: ⚠️ ยังไม่ได้เปิดสิทธิ์ Accessibility"
            statusAccessibility.setTextColor(Color.parseColor("#FBBF24"))
        }

        val flat = Settings.Secure.getString(contentResolver, "enabled_notification_listeners") ?: ""
        val myComponent = ComponentName(this, IslandNotificationService::class.java).flattenToString()
        val isNotifEnabled = flat.contains(myComponent) || flat.contains(packageName)

        if (isNotifEnabled) {
            statusNotification.text = "สถานะ: ✅ เปิดสิทธิ์อ่านเพลง นำทาง และแจ้งเตือนแล้ว"
            statusNotification.setTextColor(Color.parseColor("#4ADE80"))
        } else {
            statusNotification.text = "สถานะ: ⚠️ ยังไม่ได้เปิดสิทธิ์ Notification"
            statusNotification.setTextColor(Color.parseColor("#FBBF24"))
        }
    }

    private fun loadSavedValuesToUI() {
        val x = IslandPrefs.getOffsetX(this)
        val y = IslandPrefs.getOffsetY(this)
        val w = IslandPrefs.getIdleWidth(this)
        val h = IslandPrefs.getIdleHeight(this)
        val fontPct = IslandPrefs.getFontScalePercent(this)
        val sec = IslandPrefs.getAutoCollapseSec(this)

        seekX.progress = (x + 100).coerceIn(0, 200)
        seekY.progress = y.coerceIn(0, 60)
        seekW.progress = (w - 60).coerceIn(0, 160)
        seekH.progress = (h - 20).coerceIn(0, 40)
        seekFontScale.progress = (fontPct - 75).coerceIn(0, 65)
        seekCollapse.progress = (sec - 2).coerceIn(0, 13)

        labelX.text = "ตำแหน่งแนวนอน (X): ${x} dp"
        labelY.text = "ระยะห่างจากขอบบน (Y): ${y} dp"
        labelW.text = "ความกว้างตอนหด: ${w} dp"
        labelH.text = "ความสูงตอนหด: ${h} dp"
        labelFontScale.text = "ขนาดตัวอักษรบน Dynamic Island: ${fontPct}%"
        labelCollapse.text = "หดกลับอัตโนมัติหลังแจ้งเตือน: ${sec} วินาที"

        switchSpen.isChecked = IslandPrefs.isSpenEnabled(this)
        switchSpenMenu.isChecked = IslandPrefs.isSpenMenuEnabled(this)
        updateSpenSlotButtonsText()

        switchNav.isChecked = IslandPrefs.isNavEnabled(this)
        switchCompactMedia.isChecked = IslandPrefs.isCompactMediaEnabled(this)
        switchLandscape.isChecked = IslandPrefs.isHideInLandscape(this)
        switchWhitelist.isChecked = IslandPrefs.isWhitelistEnabled(this)
        updateSelectedAppsButtonText()
    }

    private fun updateSpenSlotButtonsText() {
        val s1 = IslandPrefs.resolveSpenSlotSettingTitle(this, IslandPrefs.getSpenShortcutSlot(this, 1))
        val s2 = IslandPrefs.resolveSpenSlotSettingTitle(this, IslandPrefs.getSpenShortcutSlot(this, 2))
        val s3 = IslandPrefs.resolveSpenSlotSettingTitle(this, IslandPrefs.getSpenShortcutSlot(this, 3))
        btnSpenSlot1.text = "ปุ่มลัดช่องที่ 1: $s1"
        btnSpenSlot2.text = "ปุ่มลัดช่องที่ 2: $s2"
        btnSpenSlot3.text = "ปุ่มลัดช่องที่ 3: $s3"
    }

    private fun showSpenSlotPickerDialog(slotIndex: Int) {
        val pm = packageManager
        val installedApps = pm.getInstalledApplications(0)
            .filter {
                it.packageName != packageName && pm.getLaunchIntentForPackage(it.packageName) != null
            }
            .map { "📱 ${pm.getApplicationLabel(it)} (${it.packageName})" to it.packageName }
            .sortedBy { it.first.lowercase() }

        val builtInItems = listOf(
            "📝 โน้ตด่วน (Samsung Notes)" to IslandPrefs.SPEN_BUILTIN_NOTES,
            "✨ AI Select (จับภาพหน้าจอ)" to IslandPrefs.SPEN_BUILTIN_AI_SELECT,
            "🌐 แปลภาษา (Interpreter / Translate)" to IslandPrefs.SPEN_BUILTIN_TRANSLATE
        )

        val allItems = builtInItems + installedApps
        val labels = allItems.map { it.first }.toTypedArray()
        val values = allItems.map { it.second }
        val currentVal = IslandPrefs.getSpenShortcutSlot(this, slotIndex)
        val checkedIdx = values.indexOf(currentVal).coerceAtLeast(0)

        val dialog = AlertDialog.Builder(this)
            .setTitle("เลือกคำสั่งหรือแอปสำหรับปุ่มลัดช่องที่ $slotIndex")
            .setSingleChoiceItems(labels, checkedIdx) { dlg, which ->
                IslandPrefs.setSpenShortcutSlot(this, slotIndex, values[which])
                updateSpenSlotButtonsText()
                notifyOverlayConfigChanged()
                dlg.dismiss()
            }
            .setNegativeButton("ยกเลิก", null)
            .create()

        dialog.show()
        SystemFontHelper.applyToViewTree(dialog.window?.decorView)
    }

    private fun updateSelectedAppsButtonText() {
        val count = IslandPrefs.getAllowedPackages(this).size
        btnSelectApps.text = "เลือกแอปที่อนุญาต (เลือกไว้แล้ว $count แอป)"
    }

    private fun showAppPickerDialog() {
        val pm = packageManager
        val installed = pm.getInstalledApplications(0)
            .filter {
                it.packageName != packageName &&
                        (pm.getLaunchIntentForPackage(it.packageName) != null ||
                                (it.flags and ApplicationInfo.FLAG_SYSTEM) == 0)
            }
            .map { pm.getApplicationLabel(it).toString() to it.packageName }
            .sortedBy { it.first.lowercase() }

        val labels = installed.map { "${it.first} (${it.second})" }.toTypedArray()
        val packages = installed.map { it.second }
        val saved = IslandPrefs.getAllowedPackages(this).toMutableSet()
        val checkedItems = BooleanArray(packages.size) { idx -> saved.contains(packages[idx]) }

        val dialog = AlertDialog.Builder(this)
            .setTitle("เลือกแอปที่ให้เด้งบน Dynamic Island")
            .setMultiChoiceItems(labels, checkedItems) { _, which, isChecked ->
                if (isChecked) saved.add(packages[which]) else saved.remove(packages[which])
            }
            .setPositiveButton("บันทึก") { _, _ ->
                IslandPrefs.setAllowedPackages(this, saved)
                updateSelectedAppsButtonText()
            }
            .setNegativeButton("ยกเลิก", null)
            .create()

        dialog.show()
        SystemFontHelper.applyToViewTree(dialog.window?.decorView)
    }

    private fun notifyOverlayConfigChanged() {
        val intent = Intent(IslandPrefs.ACTION_RELOAD_CONFIG).apply {
            setPackage(packageName)
        }
        sendBroadcast(intent)
    }

    private fun createCard(): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16f), dp(16f), dp(16f), dp(16f))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#1C1F26"))
                cornerRadius = dp(16f).toFloat()
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(14f)
            }
        }
    }

    private fun createSectionHeader(text: String): TextView {
        return TextView(this).apply {
            this.text = text
            setTextColor(Color.parseColor("#60A5FA"))
            textSize = 15f
            SystemFontHelper.applyToTextView(this, forceBold = true)
            setPadding(0, 0, 0, dp(8f))
        }
    }

    private fun createSliderLabel(): TextView {
        return TextView(this).apply {
            setTextColor(Color.parseColor("#E5E7EB"))
            textSize = 13f
            setPadding(0, dp(8f), 0, dp(2f))
            SystemFontHelper.applyToTextView(this, forceBold = false)
        }
    }

    private fun createSeekBar(maxVal: Int, onChange: (Int) -> Unit): SeekBar {
        return SeekBar(this).apply {
            max = maxVal
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                    if (fromUser) onChange(progress)
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        }
    }

    private fun dp(value: Float): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, resources.displayMetrics).toInt()
}
