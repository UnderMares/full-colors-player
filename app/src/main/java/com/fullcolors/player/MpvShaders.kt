package com.fullcolors.player

import java.util.Locale

object MpvShaders {
    fun build(
        temp: Int, tint: Int, vib: Int, shd: Int, hi: Int, blk: Int,
        cas: Int, anime: Int, denoise: Int
    ): String? {
        val hasGrade = temp != 0 || tint != 0 || vib != 0 || shd != 0 || hi != 0 || blk != 0
        val hasCas = cas > 0
        val hasAnime = anime > 0
        val hasDenoise = denoise > 0
        if (!hasGrade && !hasCas && !hasAnime && !hasDenoise) return null

        fun f(v: Double) = String.format(Locale.US, "%.4f", v)
        val sb = StringBuilder()
        sb.appendLine("//!HOOK MAIN")
        sb.appendLine("//!BIND HOOKED")
        sb.appendLine("//!DESC fc_lab")
        sb.appendLine("vec4 hook() {")
        sb.appendLine("    vec4 base = HOOKED_texOff(vec2(0.0, 0.0));")
        sb.appendLine("    vec3 rgb = clamp(base.rgb, 0.0, 1.0);")

        if (hasDenoise) {
            val sig = if (denoise >= 2) 0.045 else 0.018
            val mixAmt = if (denoise >= 2) 0.80 else 0.50
            sb.appendLine("    vec3 dnN = HOOKED_texOff(vec2(0.0, -1.0)).rgb;")
            sb.appendLine("    vec3 dnS = HOOKED_texOff(vec2(0.0, 1.0)).rgb;")
            sb.appendLine("    vec3 dnE = HOOKED_texOff(vec2(1.0, 0.0)).rgb;")
            sb.appendLine("    vec3 dnW = HOOKED_texOff(vec2(-1.0, 0.0)).rgb;")
            sb.appendLine("    float wN = exp(-dot(dnN - rgb, dnN - rgb) / ${f(sig)});")
            sb.appendLine("    float wS = exp(-dot(dnS - rgb, dnS - rgb) / ${f(sig)});")
            sb.appendLine("    float wE = exp(-dot(dnE - rgb, dnE - rgb) / ${f(sig)});")
            sb.appendLine("    float wW = exp(-dot(dnW - rgb, dnW - rgb) / ${f(sig)});")
            sb.appendLine("    vec3 dnAvg = (rgb + dnN * wN + dnS * wS + dnE * wE + dnW * wW) / (1.0 + wN + wS + wE + wW);")
            sb.appendLine("    rgb = mix(rgb, dnAvg, ${f(mixAmt)});")
        }

        if (hasCas || hasAnime) {
            sb.appendLine("    vec3 nbN = HOOKED_texOff(vec2(0.0, -1.0)).rgb;")
            sb.appendLine("    vec3 nbS = HOOKED_texOff(vec2(0.0, 1.0)).rgb;")
            sb.appendLine("    vec3 nbE = HOOKED_texOff(vec2(1.0, 0.0)).rgb;")
            sb.appendLine("    vec3 nbW = HOOKED_texOff(vec2(-1.0, 0.0)).rgb;")
            sb.appendLine("    vec3 nbMin = min(rgb, min(min(nbN, nbS), min(nbE, nbW)));")
            sb.appendLine("    vec3 nbMax = max(rgb, max(max(nbN, nbS), max(nbE, nbW)));")
            sb.appendLine("    vec3 nbAvg = (nbN + nbS + nbE + nbW) * 0.25;")
            if (hasCas) {
                val str = (cas / 100.0) * 0.90
                sb.appendLine("    vec3 casAmp = clamp(min(nbMin, 1.0 - nbMax) / max(nbMax, vec3(0.001)), 0.0, 1.0);")
                sb.appendLine("    vec3 casW = sqrt(casAmp) * ${f(str)};")
                sb.appendLine("    rgb = clamp(rgb + (rgb - nbAvg) * casW, 0.0, 1.0);")
            }
            if (hasAnime) {
                val edgeGain = if (anime >= 2) 0.58 else 0.30
                val lineDark = if (anime >= 2) 0.26 else 0.13
                sb.appendLine("    float cL = dot(rgb, vec3(0.2126, 0.7152, 0.0722));")
                sb.appendLine("    float aL = dot(nbAvg, vec3(0.2126, 0.7152, 0.0722));")
                sb.appendLine("    float edge = clamp(aL - cL, 0.0, 1.0);")
                sb.appendLine("    rgb = clamp(rgb + (rgb - nbAvg) * ${f(edgeGain)}, 0.0, 1.0);")
                sb.appendLine("    rgb = clamp(rgb * (1.0 - edge * ${f(lineDark)}), 0.0, 1.0);")
            }
        }

        if (hasGrade) {
            val t = temp / 100.0
            val ti = tint / 100.0
            val v = vib / 100.0
            val s = shd / 100.0
            val h = hi / 100.0
            val b = blk / 100.0 * 0.12
            if (temp != 0) sb.appendLine("    rgb.r += ${f(t * 0.18)}; rgb.b -= ${f(t * 0.18)};")
            if (tint != 0) sb.appendLine("    rgb.g -= ${f(ti * 0.12)}; rgb.r += ${f(ti * 0.06)}; rgb.b += ${f(ti * 0.06)};")
            if (blk != 0) sb.appendLine("    rgb = (rgb - vec3(${f(b)})) / max(0.25, ${f(1.0 - b)});")
            sb.appendLine("    rgb = clamp(rgb, 0.0, 1.0);")
            if (shd != 0 || hi != 0 || vib != 0) {
                sb.appendLine("    float lum = dot(rgb, vec3(0.2126, 0.7152, 0.0722));")
                if (shd != 0) sb.appendLine("    rgb += vec3(${f(s * 0.25)} * (1.0 - lum) * (1.0 - lum));")
                if (hi != 0) sb.appendLine("    rgb += vec3(${f(h * 0.25)} * lum * lum);")
                if (vib != 0) {
                    sb.appendLine("    float mx = max(rgb.r, max(rgb.g, rgb.b));")
                    sb.appendLine("    float mn = min(rgb.r, min(rgb.g, rgb.b));")
                    sb.appendLine("    float sat = mx - mn;")
                    sb.appendLine("    rgb = mix(vec3(lum), rgb, max(0.0, 1.0 + ${f(v)} * (1.0 - sat)));")
                }
            }
        }

        sb.appendLine("    return vec4(clamp(rgb, 0.0, 1.0), base.a);")
        sb.appendLine("}")
        return sb.toString()
    }
}
