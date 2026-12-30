package com.fullcolors.player

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.view.*
import android.widget.*
import java.util.Locale

class ColorDrawer(
    private val act: Context,
    private val mpv: MpvCtl,
    private val panel: LinearLayout,
    private val tBas: TextView,
    private val tMej: TextView,
    private val tPre: TextView,
    private val btnCmp: TextView,
    private val btnRst: TextView,
    private val btnCls: TextView,
    private val body: LinearLayout,
    private val onToast: (String) -> Unit,
    private val onClose: () -> Unit
) {
    private enum class Tab { BASICO, MEJORA, PRESETS }
    private var tab = Tab.BASICO

    init {
        panel.background = PlayerUi.box(act, 0xF50A0A0A.toInt(), 0x28FFFFFF, 1, 0f)
        btnCmp.background = PlayerUi.box(act, Color.TRANSPARENT, 0x33FFFFFF, 1, 6f)
        btnRst.background = PlayerUi.box(act, Color.TRANSPARENT, 0x22FFFFFF, 1, 6f)
        btnCls.setOnClickListener { onClose() }
        btnCmp.setOnClickListener {
            mpv.cmpOrig = !mpv.cmpOrig
            syncCompareBtn()
            mpv.applyColor()
            onToast(if (mpv.cmpOrig) "Comparando original" else "Filtros activos")
        }
        btnRst.setOnClickListener {
            mpv.setPreset(0, 0, 0, 0, 0, 0, false)
            syncCompareBtn()
            render()
            onToast("Color restablecido")
        }
        tBas.setOnClickListener { tab = Tab.BASICO; render() }
        tMej.setOnClickListener { tab = Tab.MEJORA; render() }
        tPre.setOnClickListener { tab = Tab.PRESETS; render() }
        render()
    }

    private fun syncCompareBtn() {
        btnCmp.setTextColor(if (mpv.cmpOrig) Color.BLACK else 0xFFBDBDBD.toInt())
        btnCmp.background = PlayerUi.box(act, if (mpv.cmpOrig) Color.WHITE else Color.TRANSPARENT, 0x44FFFFFF, 1, 6f)
    }

    fun layout(sT: Int, sB: Int, sR: Int) {
        val land = act.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val lp = panel.layoutParams as FrameLayout.LayoutParams
        if (land) {
            lp.width = PlayerUi.dp(act, 290f); lp.height = -1; lp.gravity = Gravity.END
            panel.setPadding(0, sT, sR, 0)
        } else {
            lp.width = -1; lp.height = PlayerUi.dp(act, 295f) + sB; lp.gravity = Gravity.BOTTOM
            panel.setPadding(0, 0, 0, sB)
        }
        panel.layoutParams = lp
    }

    fun show(sT: Int, sB: Int, sR: Int) { layout(sT, sB, sR); render(); panel.visibility = View.VISIBLE }
    fun hide() { panel.visibility = View.GONE }
    fun isOpen() = panel.visibility == View.VISIBLE

    private fun render() {
        val off = 0xFF808080.toInt()
        tBas.setTextColor(if (tab == Tab.BASICO) Color.WHITE else off)
        tMej.setTextColor(if (tab == Tab.MEJORA) Color.WHITE else off)
        tPre.setTextColor(if (tab == Tab.PRESETS) Color.WHITE else off)
        body.removeAllViews()
        when (tab) {
            Tab.BASICO -> {
                PlayerUi.slider(act, body, "Brillo", mpv.br, -100, 100) { mpv.br = it; mpv.applyColor(); mpv.save() }
                PlayerUi.slider(act, body, "Contraste", mpv.co, -100, 100) { mpv.co = it; mpv.applyColor(); mpv.save() }
                PlayerUi.slider(act, body, "Saturación", mpv.sa, -100, 100) { mpv.sa = it; mpv.applyColor(); mpv.save() }
                PlayerUi.slider(act, body, "Gamma", mpv.ga, -100, 100) { mpv.ga = it; mpv.applyColor(); mpv.save() }
                PlayerUi.slider(act, body, "Tono (Hue)", mpv.hu, -100, 100) { mpv.hu = it; mpv.applyColor(); mpv.save() }
            }
            Tab.MEJORA -> {
                PlayerUi.slider(act, body, "Nitidez", mpv.sh, 0, 20, { String.format(Locale.US, "%.1f", it / 10.0) }) { mpv.sh = it; mpv.applyColor(); mpv.save() }
                PlayerUi.toggle(act, body, "Anti-banding (Deband)", mpv.db) { mpv.db = it; mpv.applyColor(); mpv.save() }
            }
            Tab.PRESETS -> {
                PlayerUi.preset(act, body, "Original", "Sin ajustes") { mpv.setPreset(0, 0, 0, 0, 0, 0, false); syncCompareBtn(); onToast("Preset: Original") }
                PlayerUi.preset(act, body, "Cine", "Contraste suave y tono cálido") { mpv.setPreset(-2, 10, 6, 4, -2, 2, true); syncCompareBtn(); onToast("Preset: Cine") }
                PlayerUi.preset(act, body, "Nítido", "Mayor definición y detalle") { mpv.setPreset(0, 8, 10, 0, 0, 9, true); syncCompareBtn(); onToast("Preset: Nítido") }
                PlayerUi.preset(act, body, "Alto contraste", "Negros profundos y color vivo") { mpv.setPreset(-6, 22, 14, -4, 0, 4, false); syncCompareBtn(); onToast("Preset: Alto contraste") }
                PlayerUi.preset(act, body, "Nocturno", "Brillo suave para poca luz") { mpv.setPreset(6, -8, -12, 10, 0, 0, true); syncCompareBtn(); onToast("Preset: Nocturno") }
            }
        }
    }
}
