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

    private fun commitColor() {
        mpv.flushShader()
        mpv.save()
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
                    PlayerUi.sliderF(act, body, "Brillo", mpv.br, -100f, 100f, "", ::setPanelAlpha, ::commitColor) { mpv.br = it; mpv.applyColorOnly(false) }
                    PlayerUi.sliderF(act, body, "Contraste", mpv.co, -100f, 200f, "", ::setPanelAlpha, ::commitColor) { mpv.co = it; mpv.applyColorOnly(false) }
                    PlayerUi.sliderF(act, body, "Saturación", mpv.sa, -100f, 200f, "", ::setPanelAlpha, ::commitColor) { mpv.sa = it; mpv.applyColorOnly(false) }
                }
                1 -> {
                    PlayerUi.sliderF(act, body, "Gamma", mpv.ga, -100f, 100f, "", ::setPanelAlpha, ::commitColor) { mpv.ga = it; mpv.applyColorOnly(false) }
                    PlayerUi.sliderF(act, body, "Tono (Hue)", mpv.hu, -180f, 180f, "°", ::setPanelAlpha, ::commitColor) { mpv.hu = it; mpv.applyColorOnly(false) }
                }
                2 -> {
                    PlayerUi.sliderF(act, body, "Temperatura", mpv.tmp, -100f, 100f, "", ::setPanelAlpha, ::commitColor) { mpv.tmp = it; mpv.applyColorOnly(false) }
                    PlayerUi.sliderF(act, body, "Tinte", mpv.tnt, -100f, 100f, "", ::setPanelAlpha, ::commitColor) { mpv.tnt = it; mpv.applyColorOnly(false) }
                    PlayerUi.sliderF(act, body, "Vibrancia", mpv.vib, -100f, 200f, "", ::setPanelAlpha, ::commitColor) { mpv.vib = it; mpv.applyColorOnly(false) }
                }
                else -> {
                    PlayerUi.sliderF(act, body, "Sombras", mpv.shd, -100f, 100f, "", ::setPanelAlpha, ::commitColor) { mpv.shd = it; mpv.applyColorOnly(false) }
                    PlayerUi.sliderF(act, body, "Luces", mpv.hi, -100f, 100f, "", ::setPanelAlpha, ::commitColor) { mpv.hi = it; mpv.applyColorOnly(false) }
                    PlayerUi.sliderF(act, body, "Nivel de negros", mpv.blk, -100f, 100f, "", ::setPanelAlpha, ::commitColor) { mpv.blk = it; mpv.applyColorOnly(false) }
                }
            }
            Mode.ENHANCE -> {
                val hint = mpv.readHint()
                val strip = LinearLayout(act).apply {
                    orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                    setPadding(PlayerUi.dp(act, 6f), PlayerUi.dp(act, 4f), PlayerUi.dp(act, 5f), PlayerUi.dp(act, 4f))
                    background = PlayerUi.box(act, 0x24FFFFFF, 0x33FFFFFF, 1, 5f)
                    layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = PlayerUi.dp(act, 6f) }
                }
                val hTv = TextView(act).apply {
                    text = "${hint.label}: ${hint.tip}"
                    setTextColor(0xFFEEEEEE.toInt())
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
                    setShadowLayer(3f, 0f, 1f, 0xCC000000.toInt())
                    layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
                }
                val applyBtn = TextView(act).apply {
                    text = "Aplicar"; gravity = Gravity.CENTER; setTextColor(Color.WHITE)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
                    background = PlayerUi.box(act, 0x66000000, 0x4DFFFFFF, 1, 4f)
                    setPadding(PlayerUi.dp(act, 8f), PlayerUi.dp(act, 3f), PlayerUi.dp(act, 8f), PlayerUi.dp(act, 3f))
                    layoutParams = LinearLayout.LayoutParams(-2, -2).apply { marginStart = PlayerUi.dp(act, 6f) }
                    setOnClickListener {
                        hint.apply()
                        onToast("Recomendado aplicado")
                        render()
                    }
                }
                strip.addView(hTv); strip.addView(applyBtn)
                body.addView(strip)
                when (sub) {
                0 -> {
                    PlayerUi.toggleNote(act, body, "Ultra Fluido (sin filtros)", "Desactiva shaders al instante", mpv.ultra) {
                        mpv.ultra = it; mpv.applyColor(true); mpv.save()
                        onToast(if (it) "Ultra Fluido activo" else "Filtros restaurados")
                    }
                    PlayerUi.slider(act, body, "Nitidez clásica", mpv.sh, 0, 20, { String.format(Locale.US, "%.1f", it / 10.0) }, ::setPanelAlpha) { mpv.sh = it; mpv.applyEngine(); mpv.save() }
                    PlayerUi.slider(act, body, "Nitidez adaptativa (CAS)", mpv.cas, 0, 100, { "$it%" }, ::setPanelAlpha) { mpv.cas = it; mpv.applyColorOnly(false); mpv.save() }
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
                }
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
                PlayerUi.presetRow(act, body, "Original", "Referencia y fluidez máxima", null) { mpv.resetAll(); syncCompareBtn(); onToast("Preset: Original") }
                PlayerUi.presetRow(act, body, "Nítido Natural", "Detalle limpio sin halos", null) { mpv.applyFixedPreset(c = 4f, vb = 10f, cs = 38, db = 1, sc = 1); syncCompareBtn(); onToast("Preset: Nítido Natural") }
                PlayerUi.presetRow(act, body, "Rescate Viejo", "Para 480p y videos antiguos", null) { mpv.applyFixedPreset(c = 8f, vb = 12f, bk = 6f, sr = 5, cs = 20, dnL = 1, db = 1); syncCompareBtn(); onToast("Preset: Rescate Viejo") }
                PlayerUi.presetRow(act, body, "Anti-Compresión", "Limpia bandas de TikTok/MP4", null) { mpv.applyFixedPreset(c = 6f, vb = 14f, cs = 35, db = 2, hpOn = true); syncCompareBtn(); onToast("Preset: Anti-Compresión") }
                PlayerUi.presetRow(act, body, "HDR Cine", "Rango fiel en 10-bit HDR", null) { mpv.applyFixedPreset(c = 6f, vb = 12f, sd = 6f, hl = -8f, db = 1, hdrM = 3); syncCompareBtn(); onToast("Preset: HDR Cine") }
                PlayerUi.presetRow(act, body, "HDR Brillante", "Levanta HDR muy oscuros", null) { mpv.applyFixedPreset(g = 5f, vb = 18f, cs = 20, db = 1, hdrM = 2); syncCompareBtn(); onToast("Preset: HDR Brillante") }
                PlayerUi.presetRow(act, body, "Cine Oscuro", "Negros profundos y cálido", null) { mpv.applyFixedPreset(b = -3f, c = 14f, g = 3f, tm = 14f, sd = -10f, bk = 14f, db = 1); syncCompareBtn(); onToast("Preset: Cine Oscuro") }
                PlayerUi.presetRow(act, body, "Detalle HD+", "Máxima claridad en HD/FullHD", null) { mpv.applyFixedPreset(c = 10f, s = 6f, vb = 20f, sr = 4, cs = 55, db = 1, sc = 2); syncCompareBtn(); onToast("Preset: Detalle HD+") }
                PlayerUi.presetRow(act, body, "Anime / Dibujos", "Líneas firmes y sin bandas", null) { mpv.applyFixedPreset(c = 10f, s = 10f, vb = 22f, cs = 25, an = 1, db = 2); syncCompareBtn(); onToast("Preset: Anime / Dibujos") }
                PlayerUi.presetRow(act, body, "Vívido / Exterior", "Más luz y color al aire libre", null) { mpv.applyFixedPreset(b = 8f, c = 14f, s = 10f, g = 10f, vb = 36f, cs = 25); syncCompareBtn(); onToast("Preset: Vívido / Exterior") }
                PlayerUi.presetRow(act, body, "Piel Natural", "Rostros cálidos y naturales", null) { mpv.applyFixedPreset(c = 6f, tm = 8f, ti = 2f, vb = 18f, sd = 10f, hl = -6f, cs = 20); syncCompareBtn(); onToast("Preset: Piel Natural") }
                PlayerUi.presetRow(act, body, "Nocturno", "Suave y cálido a oscuras", null) { mpv.applyFixedPreset(b = -8f, c = -6f, g = 10f, tm = 36f, hl = -18f, db = 1); syncCompareBtn(); onToast("Preset: Nocturno") }
            }
        }
    }
}
