package com.minimal.launcher

import android.app.Activity
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

internal class QuickAccessRow(private val activity: Activity, private val launch: (AppInfo, View) -> Unit) {
    val view = activity.findViewById<LinearLayout>(R.id.quickAccessRow)
    private val badges = mutableListOf<Pair<AppInfo, TextView>>()
    private var home = true
    private var observing = false
    private val listener: () -> Unit = { updateBadges() }

    fun start() {
        if (!observing) { NotificationBadges.addListener(listener); observing = true }
        refresh()
    }

    fun stop() {
        NotificationBadges.removeListener(listener)
        observing = false
    }

    fun setHomeVisible(visible: Boolean) { home = visible; updateVisibility() }

    fun refresh() {
        view.removeAllViews()
        badges.clear()
        val apps = AppRepository.apps.associateBy { it.key }
        Prefs.quickApps(activity).mapNotNull { apps[it] }.forEach { app ->
            val cell = FrameLayout(activity).apply {
                layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f)
                setBackgroundResource(R.drawable.ripple_borderless)
                isFocusable = true
            }
            val iconFrame = FrameLayout(activity).apply {
                layoutParams = FrameLayout.LayoutParams(dp(48), dp(48), Gravity.CENTER)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
            cell.addView(iconFrame)
            val icon = ImageView(activity).apply {
                layoutParams = FrameLayout.LayoutParams(dp(30), dp(30), Gravity.CENTER)
                setImageDrawable(app.icon)
                colorFilter = AppAdapter.GRAYSCALE
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
            iconFrame.addView(icon)
            val badge = TextView(activity).apply {
                layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(17), Gravity.TOP or Gravity.END).apply {
                    topMargin = dp(1); marginEnd = dp(2)
                }
                minWidth = dp(17)
                setPadding(dp(3), 0, dp(3), 0)
                gravity = Gravity.CENTER
                textSize = 9f
                typeface = Typeface.create(FontManager.getTypeface(activity), Typeface.BOLD)
                setTextColor(Theme.bg)
                background = GradientDrawable().apply { setColor(activity.getColor(R.color.grey_text)); cornerRadius = dp(8).toFloat() }
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
            iconFrame.addView(badge)
            cell.setOnClickListener { launch(app, icon) }
            badges += app to badge
            view.addView(cell)
        }
        updateBadges()
        updateVisibility()
    }

    private fun updateVisibility() {
        view.visibility = if (home && view.childCount > 0) View.VISIBLE else View.GONE
    }

    private fun updateBadges() {
        val enabled = Prefs.quickAppBadges(activity) && MusicNotificationListener.isEnabled(activity)
        badges.forEach { (app, badge) ->
            val count = if (enabled) NotificationBadges.count(app) else 0
            badge.visibility = if (count > 0) View.VISIBLE else View.GONE
            badge.text = if (count > 99) "99+" else count.toString()
            ((badge.parent as View).parent as View).contentDescription = if (count > 0) "${app.label}, $count notificaciones" else app.label
        }
    }

    private fun dp(value: Int) = (value * activity.resources.displayMetrics.density).toInt()
}
