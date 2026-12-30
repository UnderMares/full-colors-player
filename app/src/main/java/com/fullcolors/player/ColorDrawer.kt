package com.fullcolors.player

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.util.TypedValue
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
    private val tMas: ImageButton,
    private val btnCmp: TextView,
    private val btnRst: TextView,
    private val btnCls: TextView,
    private val body: LinearLayout,
    private val onToast: (String) -> Unit,
    private val onClose: () -> Unit
) {
    private enum class Tab { BASICO, MEJORA, PRESETS, MAS }
    private var tab = Tab.BASICO

    init {
        panel.background = PlayerUi.box(act, 0xF50A0A0A.toInt(), 0x28FFFFFF, 1, 0f)
        btnCmp.background = PlayerUi.box(act, Color.TRANSPARENT, 0x33FFFFFF, 1, 6f)
        btnRst.background = PlayerUi.box(act, Color.TRANSPARENT, 0x22FFFFFF, 1, 6f)
        btnCls.setOnClickListener { onClose() }
        btnCmp.setOnClickListener {
            mpv.cmpOrig = !mpv.cmpOrig
            syncCompareBtn()
            mpv.applyColor(true)
            onToast(if (mpv.cmpOrig) "Comparando original" else "Filtros activos")
        }
        btnRst.setOnClickListener {
            mpv.resetAll()
            syncCompareBtn()
            render()
            onToast("Ajustes restablecidos")
        }
        tBas.setOnClickListener { tab = Tab.BASICO; render() }
        tMej.setOnClickListener { tab = Tab.MEJORA; render() }
        tPre.setOnClickListener { tab = Tab.PRESETS; render() }
        tMas.setOnClickListener { tab = Tab.MAS; render() }
        render()
    }

    private fun syncCompareBtn() {
        btnCmp.setTextColor(if (mpv.cmpOrig) Color.BLACK else 0xFFBDBDBD.toInt())
        btnCmp.background = PlayerUi.box(act, if (mpv.cmpOrig) Color.WHITE else Color.TRANSPARENT, 0x44FFFFFF, 1, 6f)
    }

    private fun syncTabs() {
        fun style(tv: TextView, active: Boolean) {
            tv.setTextColor(if (active) Color.BLACK else 0xFF909090.toInt())
            tv.background = if (active) PlayerUi.box(act, Color.WHITE, 0, 0, 6f) else null
        }
        style(tBas, tab == Tab.BASICO)
        style(tMej, tab == Tab.MEJORA)
        style(tPre, tab == Tab.PRESETS)
        val masOn = tab == Tab.MAS
        tMas.setImageDrawable(PlayerUi.plusIcon(act, if (masOn) Color.BLACK else 0xFFD0D0D0.toInt()))
        tMas.background = PlayerUi.box(act, if (masOn) Color.WHITE else 0x12FFFFFF, 0x33FFFFFF, 1, 6f)
    }

    fun layout(sT: Int, sB: Int, sR: Int) {
        val land = act.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val lp = panel.layoutParams as FrameLayout.LayoutParams
        if (land) {
            lp.width = PlayerUi.dp(act, 300f); lp.height = -1; lp.gravity = Gravity.END
            panel.setPadding(0, sT, sR, 0)
        } else {
            lp.width = -1; lp.height = PlayerUi.dp(act, 325f) + sB; lp.gravity = Gravity.BOTTOM
            panel.setPadding(0, 0, 0, sB)
        }
        panel.layoutParams = lp
    }

    fun show(sT: Int, sB: Int, sR: Int) { layout(sT, sB, sR); render(); panel.visibility = View.VISIBLE }
    fun hide() { panel.visibility = View.GONE }
    fun isOpen() = panel.visibility == View.VISIBLE

    private fun render() {
        syncTabs()
        body.removeAllViews()
        when (tab) {
            Tab.BASICO -> {
                PlayerUi.slider(act, body, "Brillo", mpv.br, -100, 100) { mpv.br = it; mpv.applyColor(true); mpv.save() }
                PlayerUi.slider(act, body, "Contraste", mpv.co, -100, 100) { mpv.co = it; mpv.applyColor(true); mpv.save() }
                PlayerUi.slider(act, body, "Saturación", mpv.sa, -100, 100) { mpv.sa = it; mpv.applyColor(true); mpv.save() }
                PlayerUi.slider(act, body, "Gamma", mpv.ga, -100, 100) { mpv.ga = it; mpv.applyColor(true); mpv.save() }
                PlayerUi.slider(act, body, "Tono (Hue)", mpv.hu, -100, 100) { mpv.hu = it; mpv.applyColor(true); mpv.save() }
            }
            Tab.MAS -> {
                PlayerUi.slider(act, body, "Temperatura", mpv.tmp, -100, 100) { mpv.tmp = it; mpv.applyColor(); mpv.save() }
                PlayerUi.slider(act, body, "Tinte", mpv.tnt, -100, 100) { mpv.tnt = it; mpv.applyColor(); mpv.save() }
                PlayerUi.slider(act, body, "Vibrancia", mpv.vib, -100, 100) { mpv.vib = it; mpv.applyColor(); mpv.save() }
                PlayerUi.slider(act, body, "Sombras", mpv.shd, -100, 100) { mpv.shd = it; mpv.applyColor(); mpv.save() }
                PlayerUi.slider(act, body, "Luces", mpv.hi, -100, 100) { mpv.hi = it; mpv.applyColor(); mpv.save() }
                PlayerUi.slider(act, body, "Nivel de negros", mpv.blk, -100, 100) { mpv.blk = it; mpv.applyColor(); mpv.save() }
            }
            Tab.MEJORA -> {
                PlayerUi.toggleNote(act, body, "Ultra Fluido (sin filtros)", "Desactiva shaders para comparar fluidez", mpv.ultra) {
                    mpv.ultra = it; mpv.applyColor(true); mpv.save()
                    onToast(if (it) "Ultra Fluido activo" else "Filtros restaurados")
                }
                PlayerUi.slider(act, body, "Nitidez clásica", mpv.sh, 0, 20, { String.format(Locale.US, "%.1f", it / 10.0) }) { mpv.sh = it; mpv.applyColor(true); mpv.save() }
                PlayerUi.slider(act, body, "Nitidez adaptativa (CAS)", mpv.cas, 0, 100, { "$it%" }) { mpv.cas = it; mpv.applyColor(); mpv.save() }
                PlayerUi.chipRow(act, body, "Líneas / Anime", "prueba", listOf("Off", "Suave", "Fuerte"), mpv.anm) { mpv.anm = it; mpv.applyColor(true); mpv.save() }
                PlayerUi.chipRow(act, body, "Reducir ruido (Denoise)", "pesado", listOf("Off", "Suave", "Fuerte"), mpv.dn) { mpv.dn = it; mpv.applyColor(true); mpv.save() }
                PlayerUi.chipRow(act, body, "Anti-banding (Deband)", null, listOf("Off", "Suave", "Medio", "Fuerte"), mpv.dbLvl) { mpv.dbLvl = it; mpv.applyColor(true); mpv.save() }
                PlayerUi.chipRow(act, body, "Mapeo HDR → SDR", null, listOf("Auto", "Off", "Brillo", "Cine"), mpv.hdr) { mpv.hdr = it; mpv.applyColor(true); mpv.save() }
                PlayerUi.chipRow(act, body, "Escalado GPU", "Lanczos pesado", listOf("Bilin.", "Mitch.", "Spline", "Lanczos"), mpv.scl) { mpv.scl = it; mpv.applyColor(true); mpv.save() }
                PlayerUi.toggleNote(act, body, "Alta precisión GPU (Dither)", "Mejor degradado, más carga", mpv.hp) { mpv.hp = it; mpv.applyColor(true); mpv.save() }
                PlayerUi.toggleNote(act, body, "Interpolación 60 fps", "Experimental — puede dar tirones", mpv.intp) { mpv.intp = it; mpv.applyColor(true); mpv.save() }
            }
            Tab.PRESETS -> {
                val saveBtn = TextView(act).apply {
                    text = "+ Guardar preset actual"; gravity = Gravity.CENTER; setTextColor(Color.WHITE)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                    background = PlayerUi.box(act, 0x1AFFFFFF, 0x44FFFFFF, 1, 8f)
                    layoutParams = LinearLayout.LayoutParams(-1, PlayerUi.dp(act, 36f)).apply { bottomMargin = PlayerUi.dp(act, 10f) }
                    setOnClickListener {
                        val name = mpv.addCustomPreset()
                        onToast("Guardado: $name")
                        render()
                    }
                }
                body.addView(saveBtn)

                mpv.loadCustomPresets().forEach { cp ->
                    PlayerUi.presetRow(act, body, cp.name, "Ajuste guardado", {
                        mpv.deleteCustomPreset(cp.id); onToast("Preset eliminado"); render()
                    }) {
                        mpv.applyCustomPreset(cp); syncCompareBtn(); onToast("Preset: ${cp.name}")
                    }
                }

                PlayerUi.presetRow(act, body, "Original", "Sin ajustes", null) { mpv.resetAll(); syncCompareBtn(); onToast("Preset: Original") }
                PlayerUi.presetRow(act, body, "Nítido HD", "Más detalle y CAS limpio", null) { mpv.applyFixedPreset(0, 10, 8, 0, 0, vb = 18, sr = 5, cs = 45, db = 1); syncCompareBtn(); onToast("Preset: Nítido HD") }
                PlayerUi.presetRow(act, body, "Vívido", "Color intenso sin quemar pieles", null) { mpv.applyFixedPreset(0, 14, 12, 4, 0, vb = 42, cs = 30); syncCompareBtn(); onToast("Preset: Vívido") }
                PlayerUi.presetRow(act, body, "Cine", "Tono cálido y negros profundos", null) { mpv.applyFixedPreset(-4, 16, 4, 4, 0, tm = 18, sd = -12, bk = 16, db = 1); syncCompareBtn(); onToast("Preset: Cine") }
                PlayerUi.presetRow(act, body, "Anime", "Líneas marcadas y menos bandas", null) { mpv.applyFixedPreset(0, 10, 12, 0, 0, vb = 24, cs = 25, an = 1, db = 2); syncCompareBtn(); onToast("Preset: Anime") }
                PlayerUi.presetRow(act, body, "Nocturno", "Brillo suave y tono cálido", null) { mpv.applyFixedPreset(-8, -6, 0, 10, 0, tm = 40, hl = -18, db = 1); syncCompareBtn(); onToast("Preset: Nocturno") }
            }
        }
    }
}
