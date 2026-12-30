package com.raha.browser.tv

import android.app.Activity
import android.view.KeyEvent
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar

/** Physical direction follows the selected layout, including forced RTL on English TVs. */
internal class TvSettings(private val host: Activity, initial: Int) {
    private val rail = host.findViewById<LinearLayout>(R.id.settingRail)
    private val panes = host.findViewById<LinearLayout>(R.id.settingPanes)
    private val scroll = host.findViewById<ScrollView>(R.id.settingScroll)
    var section: Int = initial.coerceIn(0, rail.childCount - 1)
        private set

    init {
        for (i in 0 until rail.childCount) {
            val item = rail.getChildAt(i)
            item.setOnFocusChangeListener { _, has -> if (has) show(i) }
            item.setOnClickListener {
                show(i)
                firstOption().requestFocus()
            }
            item.setOnKeyListener { _, key, event ->
                val inward = if (item.layoutDirection == View.LAYOUT_DIRECTION_RTL)
                    KeyEvent.KEYCODE_DPAD_LEFT else KeyEvent.KEYCODE_DPAD_RIGHT
                if (key != inward) false else {
                    if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) firstOption().requestFocus()
                    true
                }
            }
            val group = panes.getChildAt(i) as LinearLayout
            for (row in 1 until group.childCount) {
                val option = group.getChildAt(row)
                option.setOnKeyListener { v, key, event ->
                    val outward = if (v.layoutDirection == View.LAYOUT_DIRECTION_RTL)
                        KeyEvent.KEYCODE_DPAD_RIGHT else KeyEvent.KEYCODE_DPAD_LEFT
                    if (key != outward || v is SeekBar) false else {
                        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) item.requestFocus()
                        true
                    }
                }
            }
        }
        show(section)
        rail.getChildAt(section).requestFocus()
    }

    private fun firstOption() = (panes.getChildAt(section) as LinearLayout).getChildAt(1)
    private fun show(index: Int) {
        section = index
        for (i in 0 until rail.childCount) {
            panes.getChildAt(i).visibility = if (i == index) View.VISIBLE else View.GONE
            (rail.getChildAt(i) as Button).apply {
                isActivated = index == i
                setTextColor(host.getColor(if (isActivated) R.color.focus else R.color.toolbar_text))
            }
        }
        scroll.scrollTo(0, 0)
    }

    fun back() {
        if (panes.hasFocus()) rail.getChildAt(section).requestFocus() else host.finish()
    }
}
