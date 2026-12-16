package com.example.dynamicisland

import android.graphics.Typeface
import android.view.View
import android.view.ViewGroup
import android.widget.TextView

/**
 * บังคับให้ View ทุกตัวในแอป (รวมถึง Button, Switch, Dialog และ Overlay)
 * ใช้ Typeface.DEFAULT ของระบบโดยตรง เพื่อให้แสดงผลตามฟอนต์ที่ติดตั้งจาก Samsung Galaxy Store (FlipFont)
 * แทนการตกกลับไปใช้ sans-serif-medium ของ Material3
 */
object SystemFontHelper {

    fun getSystemTypeface(bold: Boolean = false): Typeface {
        val style = if (bold) Typeface.BOLD else Typeface.NORMAL
        return Typeface.create(Typeface.DEFAULT, style)
    }

    fun applyToTextView(textView: TextView, forceBold: Boolean? = null) {
        val isBold = forceBold ?: (textView.typeface?.isBold == true)
        textView.typeface = getSystemTypeface(isBold)
    }

    fun applyToViewTree(root: View?) {
        if (root == null) return
        if (root is TextView) {
            applyToTextView(root)
        }
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) {
                applyToViewTree(root.getChildAt(i))
            }
        }
    }
}
