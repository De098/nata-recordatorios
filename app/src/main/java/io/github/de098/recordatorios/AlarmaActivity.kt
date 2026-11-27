package io.github.de098.recordatorios

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * Pantalla de las alarmas (11-nov): sale encima de la pantalla de bloqueo cuando suena un aviso marcado
 * «Que suene alarma». El sonido lo da la propia notificación (canal «Alarmas», se repite hasta pararlo);
 * aquí están los botones grandes: Parar, Hecho (tareas) y posponer.
 */
class AlarmaActivity : Activity() {
    override fun onCreate(estado: Bundle?) {
        super.onCreate(estado)
        setShowWhenLocked(true); setTurnScreenOn(true)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        pintar(intent)
    }

    override fun onNewIntent(i: Intent) {
        super.onNewIntent(i)
        setIntent(i); pintar(i)
    }

    private fun dp(n: Int) = (n * resources.displayMetrics.density).toInt()

    private fun boton(texto: String, fondo: Int, letra: Int, accion: () -> Unit) = Button(this).apply {
        this.text = texto; textSize = 20f; isAllCaps = false; setTextColor(letra); typeface = Typeface.DEFAULT_BOLD
        background = GradientDrawable().apply { setColor(fondo); cornerRadius = dp(16).toFloat() }
        minHeight = dp(64); minimumHeight = dp(64)
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            .apply { topMargin = dp(12) }
        setOnClickListener { accion(); finishAndRemoveTask() }
    }

    private fun pintar(i: Intent) {
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(24), dp(48), dp(24), dp(32)); setBackgroundColor(Color.parseColor("#FFF8F0"))
        }
        col.addView(TextView(this).apply { text = "⏰"; textSize = 64f; gravity = Gravity.CENTER })
        col.addView(TextView(this).apply {
            text = i.getStringExtra("titulo") ?: getString(R.string.al_recordatorio); textSize = 28f; typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.parseColor("#2b2b2b")); gravity = Gravity.CENTER; setPadding(0, dp(12), 0, dp(8))
        })
        val txt = i.getStringExtra("texto") ?: ""
        if (txt.isNotBlank()) col.addView(TextView(this).apply {
            text = txt; textSize = 18f; setTextColor(Color.parseColor("#4a4a4a")); gravity = Gravity.CENTER
        })
        col.addView(View(this), LinearLayout.LayoutParams(1, dp(24)))
        if (Avisos.sePuedeHecho(i)) col.addView(boton(getString(R.string.hecho_btn), Color.parseColor("#26A269"), Color.WHITE) {
            Avisos.hecho(this, Intent(i).putExtra("k", i.getStringExtra("id")?.substringBefore("@")), true)
        })
        if (Avisos.sePuedePosponer(i)) {   // 27-nov: no en avisos de antes de la hora
            col.addView(boton(getString(R.string.al_posp10), Color.parseColor("#29b6f6"), Color.WHITE) { Avisos.posponer(this, i, 10) })
            col.addView(boton(getString(R.string.al_posp60), Color.parseColor("#29b6f6"), Color.WHITE) { Avisos.posponer(this, i, 60) })
            col.addView(boton(getString(R.string.al_pospman), Color.parseColor("#29b6f6"), Color.WHITE) { Avisos.posponer(this, i, -1) })
        }
        col.addView(boton(getString(R.string.parar), Color.parseColor("#e4e0da"), Color.parseColor("#2b2b2b")) { Avisos.quitar(this, i) })
        setContentView(ScrollView(this).apply { setBackgroundColor(Color.parseColor("#FFF8F0")); addView(col) })
    }
}
