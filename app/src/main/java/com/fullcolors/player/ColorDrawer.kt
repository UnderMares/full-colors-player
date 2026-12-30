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
    private val titleTv: TextView,
    private val tabsRow: LinearLayout,
    private val t1: TextView,
    private val t2: TextView,
    private val t3: TextView,
    private val t4: TextView,
    private val btnCmp: TextView,
    private val btnRst: TextView,
    private val btnCls: TextView,
    private val body: LinearLayout,
    private val onToast: (String) -> Unit,
    private val onClose: () -> Unit
) {
    enum class Mode { COLOR, ENHANCE, PRESETS }
    var mode = Mode.COLOR
        private set
    private var sub = 0

    init {
        setPanelAlpha(false)
        titleTv.setShadowLayer(4f, 0f, 1f, 0xCC000000.toInt())
        btnCmp.background = PlayerUi.box(act, 0x55000000, 0x44FFFFFF, 1, 5f)
        btnRst.background = PlayerUi.box(act, 0x55000000, 0x33FFFFFF, 1, 5f)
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
        t1.setOnClickListener { sub = 0; render() }
        t2.setOnClickListener { sub = 1; render() }
        t3.setOnClickListener { sub = 2; render() }
        t4.setOnClickListener { sub = 3; render() }
        render()
    }

    private fun setPanelAlpha(dragging: Boolean) {
        panel.background = PlayerUi.box(
            act,
            if (dragging) 0x1F000000 else 0x72000000,
            if (dragging) 0x18FFFFFF else 0x33FFFFFF,
            1, 0f
        )
    }

    private fun syncCompareBtn() {
        btnCmp.setTextColor(if (mpv.cmpOrig) Color.BLACK else 0xFFEAEAEA.toInt())
        btnCmp.background = PlayerUi.box(
            act,
            if (mpv.cmpOrig) Color.WHITE else 0x55000000,
            0x44FFFFFF, 1, 5f
        )
    }

    private fun syncTabs() {
        fun style(tv: TextView, label: String, active: Boolean) {
            tv.visibility = View.VISIBLE
            tv.text = label
            tv.setTextColor(if (active) Color.BLACK else 0xFFE5E5E5.toInt())
            tv.setShadowLayer(if (active) 0f else 3f, 0f, 1f, 0xCC000000.toInt())
            tv.background = if (active) PlayerUi.box(act, Color.WHITE, 0, 0, 5f) else null
        }
        when (mode) {
            Mode.COLOR -> {
                titleTv.text = "Color"
                tabsRow.visibility = View.VISIBLE
                style(t1, "Básico", sub == 0)
                style(t2, "Más", sub == 1)
                style(t3, "Tono", sub == 2)
                style(t4, "Luz", sub == 3)
            }
            Mode.ENHANCE -> {
                titleTv.text = "Mejora"
                tabsRow.visibility = View.VISIBLE
                style(t1, "Nitidez", sub == 0)
                style(t2, "Filtros", sub == 1)
                style(t3, "Motor", sub == 2)
                t4.visibility = View.GONE
            }
            Mode.PRESETS -> {
                titleTv.text = "Presets"
                tabsRow.visibility = View.GONE
            }
        }
    }

    fun layout(sT: Int, sB: Int, sR: Int) {
        val land = act.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val lp = panel.layoutParams as FrameLayout.LayoutParams
        if (land) {
            lp.width = PlayerUi.dp(act, 256f); lp.height = -1; lp.gravity = Gravity.END
            panel.setPadding(0, sT, sR, 0)
        } else {
            lp.width = -1; lp.height = PlayerUi.dp(act, 218f) + sB; lp.gravity = Gravity.BOTTOM
            panel.setPadding(0, 0, 0, sB)
        }
        panel.layoutParams = lp
    }

    fun showMode(m: Mode, sT: Int, sB: Int, sR: Int) {
        mode = m
        sub = 0
        layout(sT, sB, sR)
        render()
        panel.visibility = View.VISIBLE
    }

    fun hide() { setPanelAlpha(false); panel.visibility = View.GONE }
    fun isOpen() = panel.visibility == View.VISIBLE

    private fun render() {
        syncTabs()
        body.removeAllViews()
        when (mode) {
            Mode.COLOR -> when (sub) {
                0 -> {
                    PlayerUi.sliderF(act, body, "Brillo", mpv.br, -100f, 100f, "", ::setPanelAlpha) { mpv.br = it; mpv.applyColor(); mpv.save() }
                    PlayerUi.sliderF(act, body, "Contraste", mpv.co, -100f, 200f, "", ::setPanelAlpha) { mpv.co = it; mpv.applyColor(); mpv.save() }
                    PlayerUi.sliderF(act, body, "Saturación", mpv.sa, -100f, 200f, "", ::setPanelAlpha) { mpv.sa = it; mpv.applyColor(); mpv.save() }
                }
                1 -> {
                    PlayerUi.sliderF(act, body, "Gamma", mpv.ga, -100f, 100f, "", ::setPanelAlpha) { mpv.ga = it; mpv.applyColor(); mpv.save() }
                    PlayerUi.sliderF(act, body, "Tono (Hue)", mpv.hu, -180f, 180f, "°", ::setPanelAlpha) { mpv.hu = it; mpv.applyColor(); mpv.save() }
                }
                2 -> {
                    PlayerUi.sliderF(act, body, "Temperatura", mpv.tmp, -100f, 100f, "", ::setPanelAlpha) { mpv.tmp = it; mpv.applyColor(); mpv.save() }
                    PlayerUi.sliderF(act, body, "Tinte", mpv.tnt, -100f, 100f, "", ::setPanelAlpha) { mpv.tnt = it; mpv.applyColor(); mpv.save() }
                    PlayerUi.sliderF(act, body, "Vibrancia", mpv.vib, -100f, 200f, "", ::setPanelAlpha) { mpv.vib = it; mpv.applyColor(); mpv.save() }
                }
                else -> {
                    PlayerUi.sliderF(act, body, "Sombras", mpv.shd, -100f, 100f, "", ::setPanelAlpha) { mpv.shd = it; mpv.applyColor(); mpv.save() }
                    PlayerUi.sliderF(act, body, "Luces", mpv.hi, -100f, 100f, "", ::setPanelAlpha) { mpv.hi = it; mpv.applyColor(); mpv.save() }
                    PlayerUi.sliderF(act, body, "Nivel de negros", mpv.blk, -100f, 100f, "", ::setPanelAlpha) { mpv.blk = it; mpv.applyColor(); mpv.save() }
                }
            }
            Mode.ENHANCE -> when (sub) {
                0 -> {
                    PlayerUi.toggleNote(act, body, "Ultra Fluido (sin filtros)", "Desactiva shaders al instante", mpv.ultra) {
                        mpv.ultra = it; mpv.applyColor(true); mpv.save()
                        onToast(if (it) "Ultra Fluido activo" else "Filtros restaurados")
                    }
                    PlayerUi.slider(act, body, "Nitidez clásica", mpv.sh, 0, 20, { String.format(Locale.US, "%.1f", it / 10.0) }, ::setPanelAlpha) { mpv.sh = it; mpv.applyColor(true); mpv.save() }
                    PlayerUi.slider(act, body, "Nitidez adaptativa (CAS)", mpv.cas, 0, 100, { "$it%" }, ::setPanelAlpha) { mpv.cas = it; mpv.applyColor(); mpv.save() }
                }
                1 -> {
                    PlayerUi.chipRow(act, body, "Líneas / Anime", "prueba", listOf("Off", "Suave", "Fuerte"), mpv.anm) { mpv.anm = it; mpv.applyColor(true); mpv.save() }
                    PlayerUi.chipRow(act, body, "Reducir ruido (Denoise)", "pesado", listOf("Off", "Suave", "Fuerte"), mpv.dn) { mpv.dn = it; mpv.applyColor(true); mpv.save() }
                    PlayerUi.chipRow(act, body, "Anti-banding (Deband)", null, listOf("Off", "Suave", "Medio", "Fuerte"), mpv.dbLvl) { mpv.dbLvl = it; mpv.applyColor(true); mpv.save() }
                }
                else -> {
                    PlayerUi.chipRow(act, body, "Mapeo HDR → SDR", null, listOf("Auto", "Off", "Brillo", "Cine"), mpv.hdr) { mpv.hdr = it; mpv.applyColor(true); mpv.save() }
                    PlayerUi.chipRow(act, body, "Escalado GPU", "Lanczos pesado", listOf("Bilin.", "Mitch.", "Spline", "Lanczos"), mpv.scl) { mpv.scl = it; mpv.applyColor(true); mpv.save() }
                    PlayerUi.toggleNote(act, body, "Alta precisión GPU (Dither)", null, mpv.hp) { mpv.hp = it; mpv.applyColor(true); mpv.save() }
                    PlayerUi.toggleNote(act, body, "Interpolación 60 fps", "Experimental", mpv.intp) { mpv.intp = it; mpv.applyColor(true); mpv.save() }
                }
            }
            Mode.PRESETS -> {
                val saveBtn = TextView(act).apply {
                    text = "+ Guardar preset actual"; gravity = Gravity.CENTER; setTextColor(Color.WHITE)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                    background = PlayerUi.box(act, 0x55000000, 0x44FFFFFF, 1, 7f)
                    layoutParams = LinearLayout.LayoutParams(-1, PlayerUi.dp(act, 34f)).apply { bottomMargin = PlayerUi.dp(act, 8f) }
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
                PlayerUi.presetRow(act, body, "Nítido HD", "Más detalle y CAS limpio", null) { mpv.applyFixedPreset(0f, 10f, 8f, 0f, 0f, vb = 18f, sr = 5, cs = 45, db = 1); syncCompareBtn(); onToast("Preset: Nítido HD") }
                PlayerUi.presetRow(act, body, "Vívido", "Color intenso sin quemar pieles", null) { mpv.applyFixedPreset(0f, 14f, 12f, 4f, 0f, vb = 42f, cs = 30); syncCompareBtn(); onToast("Preset: Vívido") }
                PlayerUi.presetRow(act, body, "Cine", "Tono cálido y negros profundos", null) { mpv.applyFixedPreset(-4f, 16f, 4f, 4f, 0f, tm = 18f, sd = -12f, bk = 16f, db = 1); syncCompareBtn(); onToast("Preset: Cine") }
                PlayerUi.presetRow(act, body, "Anime", "Líneas marcadas y menos bandas", null) { mpv.applyFixedPreset(0f, 10f, 12f, 0f, 0f, vb = 24f, cs = 25, an = 1, db = 2); syncCompareBtn(); onToast("Preset: Anime") }
                PlayerUi.presetRow(act, body, "Nocturno", "Brillo suave y tono cálido", null) { mpv.applyFixedPreset(-8f, -6f, 0f, 10f, 0f, tm = 40f, hl = -18f, db = 1); syncCompareBtn(); onToast("Preset: Nocturno") }
            }
        }
    }
}
