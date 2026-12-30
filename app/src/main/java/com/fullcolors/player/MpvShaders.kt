package com.fullcolors.player

import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

object MpvShaders {
    fun build(
        br: Float, co: Float, sa: Float, ga: Float, hu: Float,
        temp: Float, tint: Float, vib: Float, shd: Float, hi: Float, blk: Float,
        cas: Int, anime: Int, denoise: Int
    ): String? {
        val hasBasic = abs(br) > 0.01f || abs(co) > 0.01f || abs(sa) > 0.01f || abs(ga) > 0.01f || abs(hu) > 0.01f
        val hasExt = abs(temp) > 0.01f || abs(tint) > 0.01f || abs(vib) > 0.01f || abs(shd) > 0.01f || abs(hi) > 0.01f || abs(blk) > 0.01f
        val hasCas = cas > 0
        val hasAnime = anime > 0
        val hasDenoise = denoise > 0
        if (!hasBasic && !hasExt && !hasCas && !hasAnime && !hasDenoise) return null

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

        if (abs(ga) > 0.01f) {
            val exp = 4.0.pow(-ga.toDouble() / 100.0)
            sb.appendLine("    rgb = pow(max(rgb, vec3(0.0)), vec3(${f(exp)}));")
        }

        if (abs(co) > 0.01f) {
            val mul = if (co <= 0f) (1.0 + co.toDouble() / 100.0).coerceAtLeast(0.0) else 1.0 + (co.toDouble() / 100.0) * 3.0
            sb.appendLine("    rgb = (rgb - vec3(0.5)) * ${f(mul)} + vec3(0.5);")
        }

        if (abs(br) > 0.01f) {
            sb.appendLine("    rgb = rgb + vec3(${f(br.toDouble() / 100.0)});")
        }

        if (abs(blk) > 0.01f) {
            val b = (blk.toDouble() / 100.0) * 0.35
            sb.appendLine("    rgb = (rgb - vec3(${f(b)})) / max(0.20, ${f(1.0 - b)});")
        }

        sb.appendLine("    rgb = clamp(rgb, 0.0, 1.0);")

        if (abs(shd) > 0.01f || abs(hi) > 0.01f) {
            sb.appendLine("    float lm = dot(rgb, vec3(0.2126, 0.7152, 0.0722));")
            if (abs(shd) > 0.01f) sb.appendLine("    rgb += vec3(${f((shd.toDouble() / 100.0) * 0.50)} * (1.0 - lm) * (1.0 - lm));")
            if (abs(hi) > 0.01f) sb.appendLine("    rgb += vec3(${f((hi.toDouble() / 100.0) * 0.50)} * lm * lm);")
            sb.appendLine("    rgb = clamp(rgb, 0.0, 1.0);")
        }

        if (abs(temp) > 0.01f) {
            val t = (temp.toDouble() / 100.0) * 0.35
            sb.appendLine("    rgb.r += ${f(t)}; rgb.b -= ${f(t)};")
        }
        if (abs(tint) > 0.01f) {
            val ti = (tint.toDouble() / 100.0) * 0.25
            sb.appendLine("    rgb.g -= ${f(ti)}; rgb.r += ${f(ti * 0.5)}; rgb.b += ${f(ti * 0.5)};")
        }

        if (abs(hu) > 0.01f) {
            val rad = Math.toRadians(hu.toDouble())
            val cs = cos(rad)
            val sn = sin(rad)
            val k = 1.0 / 3.0
            val m = 0.57735027 * sn
            val a = cs + k * (1.0 - cs)
            val b1 = k * (1.0 - cs) - m
            val c1 = k * (1.0 - cs) + m
            sb.appendLine("    rgb = vec3(")
            sb.appendLine("        rgb.r * ${f(a)} + rgb.g * ${f(b1)} + rgb.b * ${f(c1)},")
            sb.appendLine("        rgb.r * ${f(c1)} + rgb.g * ${f(a)} + rgb.b * ${f(b1)},")
            sb.appendLine("        rgb.r * ${f(b1)} + rgb.g * ${f(c1)} + rgb.b * ${f(a)}")
            sb.appendLine("    );")
        }

        if (abs(sa) > 0.01f || abs(vib) > 0.01f) {
            sb.appendLine("    float lSat = dot(rgb, vec3(0.2126, 0.7152, 0.0722));")
            if (abs(sa) > 0.01f) {
                val sMul = if (sa <= 0f) (1.0 + sa.toDouble() / 100.0).coerceAtLeast(0.0) else 1.0 + (sa.toDouble() / 100.0) * 1.5
                sb.appendLine("    rgb = mix(vec3(lSat), rgb, ${f(sMul)});")
            }
            if (abs(vib) > 0.01f) {
                val vAmt = (vib.toDouble() / 100.0) * 1.5
                sb.appendLine("    float mx = max(rgb.r, max(rgb.g, rgb.b));")
                sb.appendLine("    float mn = min(rgb.r, min(rgb.g, rgb.b));")
                sb.appendLine("    float satAmt = mx - mn;")
                sb.appendLine("    rgb = mix(vec3(lSat), rgb, max(0.0, 1.0 + ${f(vAmt)} * (1.0 - satAmt)));")
            }
        }

        sb.appendLine("    return vec4(clamp(rgb, 0.0, 1.0), base.a);")
        sb.appendLine("}")
        return sb.toString()
    }
}
