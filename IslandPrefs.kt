package com.example.dynamicisland

import android.content.Context
import android.content.SharedPreferences

object IslandPrefs {
    private const val PREF_NAME = "s25u_island_prefs"

    const val ACTION_UPDATE_ISLAND = "com.example.dynamicisland.UPDATE_ISLAND"
    const val ACTION_CLEAR_MEDIA = "com.example.dynamicisland.CLEAR_MEDIA"
    const val ACTION_CLEAR_TIMER = "com.example.dynamicisland.CLEAR_TIMER"
    const val ACTION_CLEAR_NAV = "com.example.dynamicisland.CLEAR_NAV"
    const val ACTION_SIMULATE_SPEN = "com.example.dynamicisland.SIMULATE_SPEN"
    const val ACTION_RELOAD_CONFIG = "com.example.dynamicisland.RELOAD_CONFIG"
    const val ACTION_AUTO_CALIBRATE = "com.example.dynamicisland.AUTO_CALIBRATE"
    const val ACTION_CALIBRATION_UPDATED = "com.example.dynamicisland.CALIBRATION_UPDATED"

    const val SPEN_BUILTIN_NOTES = "builtin:notes"
    const val SPEN_BUILTIN_AI_SELECT = "builtin:aiselect"
    const val SPEN_BUILTIN_TRANSLATE = "builtin:translate"

    private const val KEY_OFFSET_X = "offset_x"
    private const val KEY_OFFSET_Y = "offset_y"
    private const val KEY_IDLE_W = "idle_w"
    private const val KEY_IDLE_H = "idle_h"
    private const val KEY_AUTO_COLLAPSE_SEC = "auto_collapse_sec"
    private const val KEY_FONT_SCALE_PCT = "island_font_scale_pct"
    private const val KEY_HIDE_LANDSCAPE = "hide_landscape"
    private const val KEY_COMPACT_MEDIA = "compact_media_enabled"
    private const val KEY_NAV_ENABLED = "nav_enabled"
    private const val KEY_SPEN_ENABLED = "spen_enabled"
    private const val KEY_SPEN_MENU_ENABLED = "spen_menu_enabled"
    private const val KEY_SPEN_SLOT_1 = "spen_slot_1"
    private const val KEY_SPEN_SLOT_2 = "spen_slot_2"
    private const val KEY_SPEN_SLOT_3 = "spen_slot_3"
    private const val KEY_WHITELIST_ENABLED = "whitelist_enabled"
    private const val KEY_ALLOWED_PACKAGES = "allowed_packages"

    private fun prefs(context: Context): SharedPreferences =
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)

    fun getOffsetX(context: Context): Int = prefs(context).getInt(KEY_OFFSET_X, 0)
    fun setOffsetX(context: Context, value: Int) = prefs(context).edit().putInt(KEY_OFFSET_X, value).apply()

    fun getOffsetY(context: Context): Int = prefs(context).getInt(KEY_OFFSET_Y, 9)
    fun setOffsetY(context: Context, value: Int) = prefs(context).edit().putInt(KEY_OFFSET_Y, value).apply()

    fun getIdleWidth(context: Context): Int = prefs(context).getInt(KEY_IDLE_W, 108)
    fun setIdleWidth(context: Context, value: Int) = prefs(context).edit().putInt(KEY_IDLE_W, value).apply()

    fun getIdleHeight(context: Context): Int = prefs(context).getInt(KEY_IDLE_H, 32)
    fun setIdleHeight(context: Context, value: Int) = prefs(context).edit().putInt(KEY_IDLE_H, value).apply()

    fun getAutoCollapseSec(context: Context): Int = prefs(context).getInt(KEY_AUTO_COLLAPSE_SEC, 4)
    fun setAutoCollapseSec(context: Context, value: Int) = prefs(context).edit().putInt(KEY_AUTO_COLLAPSE_SEC, value).apply()

    fun getFontScalePercent(context: Context): Int = prefs(context).getInt(KEY_FONT_SCALE_PCT, 100)
    fun setFontScalePercent(context: Context, value: Int) =
        prefs(context).edit().putInt(KEY_FONT_SCALE_PCT, value.coerceIn(75, 140)).apply()

    fun isHideInLandscape(context: Context): Boolean = prefs(context).getBoolean(KEY_HIDE_LANDSCAPE, true)
    fun setHideInLandscape(context: Context, value: Boolean) = prefs(context).edit().putBoolean(KEY_HIDE_LANDSCAPE, value).apply()

    fun isCompactMediaEnabled(context: Context): Boolean = prefs(context).getBoolean(KEY_COMPACT_MEDIA, true)
    fun setCompactMediaEnabled(context: Context, value: Boolean) = prefs(context).edit().putBoolean(KEY_COMPACT_MEDIA, value).apply()

    fun isNavEnabled(context: Context): Boolean = prefs(context).getBoolean(KEY_NAV_ENABLED, true)
    fun setNavEnabled(context: Context, value: Boolean) = prefs(context).edit().putBoolean(KEY_NAV_ENABLED, value).apply()

    fun isSpenEnabled(context: Context): Boolean = prefs(context).getBoolean(KEY_SPEN_ENABLED, true)
    fun setSpenEnabled(context: Context, value: Boolean) = prefs(context).edit().putBoolean(KEY_SPEN_ENABLED, value).apply()

    fun isSpenMenuEnabled(context: Context): Boolean = prefs(context).getBoolean(KEY_SPEN_MENU_ENABLED, true)
    fun setSpenMenuEnabled(context: Context, value: Boolean) = prefs(context).edit().putBoolean(KEY_SPEN_MENU_ENABLED, value).apply()

    fun getSpenShortcutSlot(context: Context, slotIndex: Int): String {
        return when (slotIndex) {
            1 -> prefs(context).getString(KEY_SPEN_SLOT_1, SPEN_BUILTIN_NOTES) ?: SPEN_BUILTIN_NOTES
            2 -> prefs(context).getString(KEY_SPEN_SLOT_2, SPEN_BUILTIN_AI_SELECT) ?: SPEN_BUILTIN_AI_SELECT
            else -> prefs(context).getString(KEY_SPEN_SLOT_3, SPEN_BUILTIN_TRANSLATE) ?: SPEN_BUILTIN_TRANSLATE
        }
    }

    fun setSpenShortcutSlot(context: Context, slotIndex: Int, value: String) {
        val key = when (slotIndex) {
            1 -> KEY_SPEN_SLOT_1
            2 -> KEY_SPEN_SLOT_2
            else -> KEY_SPEN_SLOT_3
        }
        prefs(context).edit().putString(key, value).apply()
    }

    fun resolveSpenSlotChipLabel(context: Context, slotValue: String): String {
        return when (slotValue) {
            SPEN_BUILTIN_NOTES -> "📝 โน้ตด่วน"
            SPEN_BUILTIN_AI_SELECT -> "✨ AI Select"
            SPEN_BUILTIN_TRANSLATE -> "🌐 แปลภาษา"
            else -> {
                try {
                    val pm = context.packageManager
                    val info = pm.getApplicationInfo(slotValue, 0)
                    pm.getApplicationLabel(info).toString()
                } catch (_: Exception) {
                    "📱 เปิดแอป"
                }
            }
        }
    }

    fun resolveSpenSlotSettingTitle(context: Context, slotValue: String): String {
        return when (slotValue) {
            SPEN_BUILTIN_NOTES -> "📝 โน้ตด่วน (Samsung Notes)"
            SPEN_BUILTIN_AI_SELECT -> "✨ AI Select (จับภาพหน้าจอ)"
            SPEN_BUILTIN_TRANSLATE -> "🌐 แปลภาษา (Interpreter / Translate)"
            else -> {
                try {
                    val pm = context.packageManager
                    val info = pm.getApplicationInfo(slotValue, 0)
                    "📱 ${pm.getApplicationLabel(info)}"
                } catch (_: Exception) {
                    "📱 $slotValue"
                }
            }
        }
    }

    fun isWhitelistEnabled(context: Context): Boolean = prefs(context).getBoolean(KEY_WHITELIST_ENABLED, false)
    fun setWhitelistEnabled(context: Context, value: Boolean) = prefs(context).edit().putBoolean(KEY_WHITELIST_ENABLED, value).apply()

    fun getAllowedPackages(context: Context): Set<String> =
        prefs(context).getStringSet(KEY_ALLOWED_PACKAGES, emptySet()) ?: emptySet()

    fun setAllowedPackages(context: Context, packages: Set<String>) =
        prefs(context).edit().putStringSet(KEY_ALLOWED_PACKAGES, packages).apply()

    fun isPackageAllowed(context: Context, packageName: String): Boolean {
        if (!isWhitelistEnabled(context)) return true
        return getAllowedPackages(context).contains(packageName)
    }

    fun resetDefaults(context: Context) {
        prefs(context).edit()
            .putInt(KEY_OFFSET_X, 0)
            .putInt(KEY_OFFSET_Y, 9)
            .putInt(KEY_IDLE_W, 108)
            .putInt(KEY_IDLE_H, 32)
            .putInt(KEY_AUTO_COLLAPSE_SEC, 4)
            .putInt(KEY_FONT_SCALE_PCT, 100)
            .putBoolean(KEY_HIDE_LANDSCAPE, true)
            .putBoolean(KEY_COMPACT_MEDIA, true)
            .putBoolean(KEY_NAV_ENABLED, true)
            .putBoolean(KEY_SPEN_ENABLED, true)
            .putBoolean(KEY_SPEN_MENU_ENABLED, true)
            .putString(KEY_SPEN_SLOT_1, SPEN_BUILTIN_NOTES)
            .putString(KEY_SPEN_SLOT_2, SPEN_BUILTIN_AI_SELECT)
            .putString(KEY_SPEN_SLOT_3, SPEN_BUILTIN_TRANSLATE)
            .apply()
    }
}
