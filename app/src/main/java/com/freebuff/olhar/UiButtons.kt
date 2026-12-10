package com.freebuff.olhar

import android.accessibilityservice.AccessibilityService
import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo

/**
 * Reads the labels and positions of the buttons from the accessibility tree.
 * No internet, no key and no text recognition.
 */
object UiButtons {

    fun read(service: AccessibilityService?, screenW: Int, screenH: Int): List<UiButton> {
        if (screenW <= 0 || screenH <= 0) return emptyList()
        val root = try {
            service?.rootInActiveWindow
        } catch (e: Exception) {
            null
        } ?: return emptyList()
        val out = ArrayList<UiButton>()
        val seen = HashSet<String>()
        walk(root, 0, out, seen, screenW.toFloat(), screenH.toFloat())
        return out
    }

    private fun walk(
        node: AccessibilityNodeInfo?,
        depth: Int,
        out: MutableList<UiButton>,
        seen: MutableSet<String>,
        w: Float,
        h: Float
    ) {
        if (node == null || depth > 40 || out.size >= 40) return
        val label = (node.text?.toString() ?: node.contentDescription?.toString())
            .orEmpty()
            .trim()
        val r = Rect()
        node.getBoundsInScreen(r)
        if (label.isNotEmpty() && r.width() > 0 && r.height() > 0) {
            val key = "$label|${r.centerX()}|${r.centerY()}"
            if (seen.add(key) && (node.isClickable || node.isVisibleToUser)) {
                out.add(
                    UiButton(
                        label,
                        r.centerX().toFloat() / w,
                        r.centerY().toFloat() / h
                    )
                )
            }
        }
        for (i in 0 until node.childCount) {
            walk(node.getChild(i), depth + 1, out, seen, w, h)
        }
    }
}
