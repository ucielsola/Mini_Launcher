package com.minimal.launcher

import android.app.Activity
import android.provider.Settings

internal object QuickAccessSettings {
    fun show(activity: Activity, onChanged: () -> Unit = {}) {
        val keys = Prefs.quickApps(activity)
        val apps = AppRepository.apps.associateBy { it.key }
        val rows = keys.mapIndexed { index, key ->
            MinimalDialog.MenuRow("${index + 1}. ${apps[key]?.label ?: "App no disponible"}") {
                edit(activity, key, apps[key]?.label ?: "App no disponible", onChanged)
            }
        }.toMutableList()
        if (keys.size < Prefs.MAX_QUICK_APPS) rows += MinimalDialog.MenuRow("+ Agregar app") { choose(activity, onChanged = onChanged) }
        rows += MinimalDialog.MenuRow("Contadores de notificaciones", isOn = { Prefs.quickAppBadges(activity) }) {
            val enable = !Prefs.quickAppBadges(activity)
            Prefs.setQuickAppBadges(activity, enable)
            onChanged()
            if (enable && !MusicNotificationListener.isEnabled(activity)) requestAccess(activity)
        }
        rows += MinimalDialog.MenuRow(if (MusicNotificationListener.isEnabled(activity)) "Acceso a notificaciones ✓" else "Activar acceso a notificaciones") {
            requestAccess(activity)
        }
        MinimalDialog.toggleMenu(activity, "Accesos rápidos · ${keys.size}/6",
            "Tocá una app para cambiarla, moverla o quitarla.", rows)
    }

    private fun edit(activity: Activity, key: String, label: String, onChanged: () -> Unit) {
        val keys = Prefs.quickApps(activity)
        val index = keys.indexOf(key)
        if (index < 0) return
        val rows = mutableListOf(
            MinimalDialog.MenuRow("Cambiar app") { choose(activity, key, onChanged) },
            MinimalDialog.MenuRow("Quitar") {
                Prefs.setQuickApps(activity, Prefs.quickApps(activity).filterNot { it == key })
                onChanged()
                show(activity, onChanged)
            }
        )
        fun move(delta: Int) {
            val current = Prefs.quickApps(activity).toMutableList()
            val from = current.indexOf(key)
            val to = from + delta
            if (from >= 0 && to in current.indices) {
                current.removeAt(from); current.add(to, key)
                Prefs.setQuickApps(activity, current)
            }
            onChanged()
            show(activity, onChanged)
        }
        if (index > 0) rows += MinimalDialog.MenuRow("← Mover a la izquierda") { move(-1) }
        if (index < keys.lastIndex) rows += MinimalDialog.MenuRow("Mover a la derecha →") { move(1) }
        MinimalDialog.toggleMenu(activity, label, rows = rows)
    }

    private fun choose(activity: Activity, replace: String? = null, onChanged: () -> Unit) {
        val selected = Prefs.quickApps(activity)
        val choices = AppRepository.apps.filter { it.key !in selected && it.packageName != activity.packageName }
        if (choices.isEmpty()) {
            MinimalDialog.confirm(activity, title = "Accesos rápidos", message = "No hay más apps disponibles para agregar.",
                positiveText = "Cerrar", onPositive = {})
            return
        }
        MinimalDialog.appList(activity, "Elegí una app", choices) { app ->
            val current = Prefs.quickApps(activity).toMutableList()
            val index = current.indexOf(replace)
            if (index >= 0) current[index] = app.key
            else if (current.size < Prefs.MAX_QUICK_APPS) current.add(app.key)
            Prefs.setQuickApps(activity, current)
            onChanged()
            show(activity, onChanged)
        }
    }

    private fun requestAccess(activity: Activity) {
        MinimalDialog.confirm(activity, title = "Contadores de notificaciones",
            message = "Activá el acceso a notificaciones para MiniLauncher. Se cuentan las notificaciones activas de cada app, sin duplicar los resúmenes de grupos ni contar notificaciones permanentes. No es el total de mensajes sin leer.\n\nLos contadores quedan en memoria y no se envían ni se guardan los textos de las notificaciones.",
            positiveText = "Abrir ajustes", negativeText = "Cancelar",
            onPositive = { SpecialAccess.open(activity, Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS) })
    }
}
