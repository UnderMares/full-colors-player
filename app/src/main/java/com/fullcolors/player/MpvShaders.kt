package com.fullcolors.player

import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

object MpvShaders {
    const val PARAM_STEM = "fc_param"
    const val PARAM_FILE = "fc_param.glsl"

    /**
     * Permanent GLSL hook using libplacebo / mpv //!PARAM uniforms.
     * Compiles ONCE on vo=gpu-next (Vulkan or OpenGL) and updates in 0 ms via glsl-shader-opts!
     */
    fun buildParam(): String {
        return """
//!PARAM fc_br
//!TYPE float
//!MINIMUM -100.0
//!MAXIMUM 100.0
0.0

//!PARAM fc_co
//!TYPE float
//!MINIMUM -100.0
//!MAXIMUM 200.0
0.0

//!PARAM fc_ga
//!TYPE float
//!MINIMUM -100.0
//!MAXIMUM 100.0
0.0

//!PARAM fc_sa
//!TYPE float
//!MINIMUM -100.0
//!MAXIMUM 200.0
0.0

//!PARAM fc_hu
//!TYPE float
//!MINIMUM -180.0
//!MAXIMUM 180.0
0.0

//!PARAM fc_tm
//!TYPE float
//!MINIMUM -100.0
//!MAXIMUM 100.0
0.0

//!PARAM fc_ti
//!TYPE float
//!MINIMUM -100.0
//!MAXIMUM 100.0
0.0

//!PARAM fc_vb
//!TYPE float
//!MINIMUM -100.0
//!MAXIMUM 100.0
0.0

//!PARAM fc_sd
//!TYPE float
//!MINIMUM -100.0
//!MAXIMUM 100.0
0.0

//!PARAM fc_hi
//!TYPE float
//!MINIMUM -100.0
//!MAXIMUM 100.0
0.0

//!PARAM fc_bk
//!TYPE float
//!MINIMUM -100.0
//!MAXIMUM 100.0
0.0

//!PARAM fc_cs
//!TYPE float
//!MINIMUM 0.0
//!MAXIMUM 100.0
0.0

//!PARAM fc_an
//!TYPE float
//!MINIMUM 0.0
//!MAXIMUM 2.0
0.0

//!PARAM fc_dn
//!TYPE float
//!MINIMUM 0.0
//!MAXIMUM 2.0
0.0

//!PARAM fc_sp
//!TYPE float
//!MINIMUM 0.0
//!MAXIMUM 1.0
0.0

//!HOOK OUTPUT
//!BIND HOOKED
//!DESC fc_param
vec4 hook() {
    vec4 base = HOOKED_tex(HOOKED_pos);
    if (fc_sp > 0.5) {
        if (abs(HOOKED_pos.x - 0.5) < max(HOOKED_pt.x * 1.5, 0.0014)) {
            return vec4(1.0, 1.0, 1.0, 1.0);
        }
        if (HOOKED_pos.x < 0.5) {
            return vec4(clamp(base.rgb, 0.0, 1.0), base.a);
        }
    }

    vec3 rgb = clamp(base.rgb, 0.0, 1.0);

    if (fc_dn > 0.5) {
        float sig = (fc_dn >= 1.5) ? 0.045 : 0.018;
        float mixAmt = (fc_dn >= 1.5) ? 0.80 : 0.50;
        vec3 dnN = HOOKED_texOff(vec2(0.0, -1.0)).rgb;
        vec3 dnS = HOOKED_texOff(vec2(0.0, 1.0)).rgb;
        vec3 dnE = HOOKED_texOff(vec2(1.0, 0.0)).rgb;
        vec3 dnW = HOOKED_texOff(vec2(-1.0, 0.0)).rgb;
        float wN = exp(-dot(dnN - rgb, dnN - rgb) / sig);
        float wS = exp(-dot(dnS - rgb, dnS - rgb) / sig);
        float wE = exp(-dot(dnE - rgb, dnE - rgb) / sig);
        float wW = exp(-dot(dnW - rgb, dnW - rgb) / sig);
        vec3 dnAvg = (rgb + dnN * wN + dnS * wS + dnE * wE + dnW * wW) / (1.0 + wN + wS + wE + wW);
        rgb = mix(rgb, dnAvg, mixAmt);
    }

    if (fc_cs > 0.5 || fc_an > 0.5) {
        vec3 nbN = HOOKED_texOff(vec2(0.0, -1.0)).rgb;
        vec3 nbS = HOOKED_texOff(vec2(0.0, 1.0)).rgb;
        vec3 nbE = HOOKED_texOff(vec2(1.0, 0.0)).rgb;
        vec3 nbW = HOOKED_texOff(vec2(-1.0, 0.0)).rgb;
        vec3 nbMin = min(rgb, min(min(nbN, nbS), min(nbE, nbW)));
        vec3 nbMax = max(rgb, max(max(nbN, nbS), max(nbE, nbW)));
        vec3 nbAvg = (nbN + nbS + nbE + nbW) * 0.25;
        if (fc_cs > 0.5) {
            float str = (fc_cs / 100.0) * 0.90;
            vec3 casAmp = clamp(min(nbMin, 1.0 - nbMax) / max(nbMax, vec3(0.001)), 0.0, 1.0);
            vec3 casW = sqrt(casAmp) * str;
            rgb = clamp(rgb + (rgb - nbAvg) * casW, 0.0, 1.0);
        }
        if (fc_an > 0.5) {
            float edgeGain = (fc_an >= 1.5) ? 0.58 : 0.30;
            float lineDark = (fc_an >= 1.5) ? 0.26 : 0.13;
            float cL = dot(rgb, vec3(0.2126, 0.7152, 0.0722));
            float aL = dot(nbAvg, vec3(0.2126, 0.7152, 0.0722));
            float edge = clamp(aL - cL, 0.0, 1.0);
            rgb = clamp(rgb + (rgb - nbAvg) * edgeGain, 0.0, 1.0);
            rgb = clamp(rgb * (1.0 - edge * lineDark), 0.0, 1.0);
        }
    }

    if (abs(fc_ga) > 0.05) {
        float gPow = pow(2.0, -fc_ga / 100.0);
        rgb = pow(max(rgb, vec3(0.0)), vec3(gPow));
    }

    if (abs(fc_co) > 0.05) {
        float cMul = (fc_co <= 0.0)
            ? max(0.0, 1.0 + fc_co / 100.0)
            : (fc_co <= 100.0 ? (1.0 + fc_co / 100.0) : (2.0 + (fc_co - 100.0) / 100.0 * 2.5));
        rgb = (rgb - vec3(0.5)) * cMul + vec3(0.5);
    }

    if (abs(fc_br) > 0.05) {
        rgb += vec3(fc_br / 100.0 * 0.50);
    }

    if (abs(fc_bk) > 0.05) {
        float b = (fc_bk / 100.0) * 0.35;
        rgb = (rgb - vec3(b)) / max(0.20, 1.0 - b);
    }

    rgb = clamp(rgb, 0.0, 1.0);

    if (abs(fc_sd) > 0.05 || abs(fc_hi) > 0.05) {
        float lm = dot(rgb, vec3(0.2126, 0.7152, 0.0722));
        if (abs(fc_sd) > 0.05) rgb += vec3((fc_sd / 100.0) * 0.50 * (1.0 - lm) * (1.0 - lm));
        if (abs(fc_hi) > 0.05) rgb += vec3((fc_hi / 100.0) * 0.50 * lm * lm);
        rgb = clamp(rgb, 0.0, 1.0);
    }

    if (abs(fc_tm) > 0.05) {
        float t = (fc_tm / 100.0) * 0.35;
        rgb.r += t; rgb.b -= t;
    }
    if (abs(fc_ti) > 0.05) {
        float ti = (fc_ti / 100.0) * 0.25;
        rgb.g -= ti; rgb.r += ti * 0.5; rgb.b += ti * 0.5;
    }

    if (abs(fc_hu) > 0.05) {
        float rad = fc_hu * 0.0174532925;
        float csH = cos(rad);
        float snH = sin(rad);
        float k = 1.0 / 3.0;
        float m = 0.57735027 * snH;
        float a = csH + k * (1.0 - csH);
        float b1 = k * (1.0 - csH) - m;
        float c1 = k * (1.0 - csH) + m;
        rgb = vec3(
            rgb.r * a + rgb.g * b1 + rgb.b * c1,
            rgb.r * c1 + rgb.g * a + rgb.b * b1,
            rgb.r * b1 + rgb.g * c1 + rgb.b * a
        );
    }

    if (abs(fc_sa) > 0.05 || abs(fc_vb) > 0.05) {
        float lSat = dot(rgb, vec3(0.2126, 0.7152, 0.0722));
        if (abs(fc_sa) > 0.05) {
            float sMul = (fc_sa <= 0.0) ? max(0.0, 1.0 + fc_sa / 100.0) : (1.0 + fc_sa / 100.0 * 1.5);
            rgb = mix(vec3(lSat), rgb, sMul);
        }
        if (abs(fc_vb) > 0.05) {
            float vAmt = (fc_vb / 100.0) * 1.5;
            float mx = max(rgb.r, max(rgb.g, rgb.b));
            float mn = min(rgb.r, min(rgb.g, rgb.b));
            float satAmt = mx - mn;
            rgb = mix(vec3(lSat), rgb, max(0.0, 1.0 + vAmt * (1.0 - satAmt)));
        }
    }

    return vec4(clamp(rgb, 0.0, 1.0), base.a);
}
""".trimIndent() + "\n"
    }

    /** Classic fallback shader builder for OpenGL vo=gpu (engineMode == 2). */
    fun build(
        extraCo: Float, sa: Float, hu: Float,
        temp: Float, tint: Float, vib: Float, shd: Float, hi: Float, blk: Float,
        cas: Int, anime: Int, denoise: Int, ver: Int = 0,
        splitCmp: Boolean = false, brSplit: Float = 0f, coSplit: Float = 0f, gaSplit: Float = 0f
    ): String? {
        val hasSa = abs(sa) > 0.01f
        val hasHu = abs(hu) > 0.01f
        val hasExtra = extraCo > 0.01f || hasSa || hasHu
        val hasExt = abs(temp) > 0.01f || abs(tint) > 0.01f || abs(vib) > 0.01f || abs(shd) > 0.01f || abs(hi) > 0.01f || abs(blk) > 0.01f
        val hasCas = cas > 0
        val hasAnime = anime > 0
        val hasDenoise = denoise > 0
        val hasEqSplit = splitCmp && (abs(brSplit) > 0.01f || abs(coSplit) > 0.01f || abs(gaSplit) > 0.01f)
        if (!hasExtra && !hasExt && !hasCas && !hasAnime && !hasDenoise && !hasEqSplit && !splitCmp) return null

        fun f(v: Double) = String.format(Locale.US, "%.4f", v)
        val sb = StringBuilder()
        sb.appendLine("//!HOOK OUTPUT")
        sb.appendLine("//!BIND HOOKED")
        sb.appendLine("//!DESC fc_out_$ver")
        sb.appendLine("vec4 hook() {")
        sb.appendLine("    vec4 base = HOOKED_tex(HOOKED_pos);")
        if (splitCmp) {
            sb.appendLine("    if (abs(HOOKED_pos.x - 0.5) < max(HOOKED_pt.x * 1.5, 0.0014)) return vec4(1.0, 1.0, 1.0, 1.0);")
            sb.appendLine("    if (HOOKED_pos.x < 0.5) return vec4(clamp(base.rgb, 0.0, 1.0), base.a);")
        }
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

        if (splitCmp) {
            if (abs(gaSplit) > 0.01f) {
                val gPow = Math.pow(2.0, -gaSplit.toDouble() / 100.0)
                sb.appendLine("    rgb = pow(max(rgb, vec3(0.0)), vec3(${f(gPow)}));")
            }
            if (abs(coSplit) > 0.01f) {
                val cMul = if (coSplit <= 0f) Math.max(0.0, 1.0 + coSplit / 100.0)
                    else if (coSplit <= 100f) 1.0 + coSplit / 100.0
                    else 2.0 + (coSplit - 100f) / 100.0 * 2.5
                sb.appendLine("    rgb = (rgb - vec3(0.5)) * ${f(cMul)} + vec3(0.5);")
            }
            if (abs(brSplit) > 0.01f) {
                sb.appendLine("    rgb += vec3(${f(brSplit.toDouble() / 100.0 * 0.50)});")
            }
        } else if (extraCo > 0.01f) {
            val mul = 1.0 + (extraCo.toDouble() / 100.0) * 2.5
            sb.appendLine("    rgb = (rgb - vec3(0.5)) * ${f(mul)} + vec3(0.5);")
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

        if (hasHu) {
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

        if (hasSa || abs(vib) > 0.01f) {
            sb.appendLine("    float lSat = dot(rgb, vec3(0.2126, 0.7152, 0.0722));")
            if (hasSa) {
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
