package com.fullcolors.player

import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

object MpvShaders {
    const val PARAM_STEM = "fc_param"
    const val PARAM_FILE = "fc_param.glsl"

    private fun f(v: Double): String = String.format(Locale.US, "%.5f", v)

    /**
     * Permanent GLSL hook using libplacebo / mpv //!PARAM uniforms for gpu-next.
     * Kept strictly free of literal newlines inside quoted strings.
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

//!PARAM fc_db
//!TYPE float
//!MINIMUM 0.0
//!MAXIMUM 2.0
0.0

//!PARAM fc_rr
//!TYPE float
//!MINIMUM -50.0
//!MAXIMUM 50.0
0.0

//!PARAM fc_gg
//!TYPE float
//!MINIMUM -50.0
//!MAXIMUM 50.0
0.0

//!PARAM fc_bb
//!TYPE float
//!MINIMUM -50.0
//!MAXIMUM 50.0
0.0

//!PARAM fc_sc
//!TYPE float
//!MINIMUM 0.0
//!MAXIMUM 1.0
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
    vec4 base = HOOKED_texOff(vec2(0.0, 0.0));
    if (fc_sp > 0.5) {
        if (abs(HOOKED_pos.x - 0.5) < max(HOOKED_pt.x * 1.5, 0.0014)) {
            return vec4(1.0, 1.0, 1.0, 1.0);
        }
        if (HOOKED_pos.x < 0.5) {
            return vec4(clamp(base.rgb, 0.0, 1.0), base.a);
        }
    }
    vec3 rgb = base.rgb;
    if (fc_dn > 0.5 || fc_db > 0.5) {
        float sig = (fc_dn >= 1.5 || fc_db >= 1.5) ? 0.052 : 0.022;
        float mixAmt = (fc_dn >= 1.5 || fc_db >= 1.5) ? 0.78 : 0.48;
        vec3 n = HOOKED_texOff(vec2(0.0, -1.0)).rgb;
        vec3 s = HOOKED_texOff(vec2(0.0,  1.0)).rgb;
        vec3 w = HOOKED_texOff(vec2(-1.0, 0.0)).rgb;
        vec3 e = HOOKED_texOff(vec2( 1.0, 0.0)).rgb;
        float wn = exp(-dot(n - rgb, n - rgb) / (sig * sig + 1e-5));
        float ws = exp(-dot(s - rgb, s - rgb) / (sig * sig + 1e-5));
        float ww = exp(-dot(w - rgb, w - rgb) / (sig * sig + 1e-5));
        float we = exp(-dot(e - rgb, e - rgb) / (sig * sig + 1e-5));
        vec3 avg = (rgb + n * wn + s * ws + w * ww + e * we) / (1.0 + wn + ws + ww + we);
        rgb = mix(rgb, avg, mixAmt);
    }
    if (fc_cs > 0.5 || fc_an > 0.5) {
        vec3 n = HOOKED_texOff(vec2(0.0, -1.0)).rgb;
        vec3 s = HOOKED_texOff(vec2(0.0,  1.0)).rgb;
        vec3 w = HOOKED_texOff(vec2(-1.0, 0.0)).rgb;
        vec3 e = HOOKED_texOff(vec2( 1.0, 0.0)).rgb;
        vec3 mn = min(rgb, min(min(n, s), min(w, e)));
        vec3 mx = max(rgb, max(max(n, s), max(w, e)));
        vec3 blur = (n + s + w + e) * 0.25;
        vec3 det = rgb - blur;
        if (fc_cs > 0.5) {
            float str = (fc_cs / 100.0) * 0.90;
            vec3 amp = sqrt(clamp(min(mn, 1.0 - mx) / max(mx, vec3(0.001)), 0.0, 1.0));
            rgb = clamp(rgb + det * amp * str, 0.0, 1.0);
        }
        if (fc_an > 0.5) {
            float edgeGain = (fc_an >= 1.5) ? 0.58 : 0.30;
            float lineDark = (fc_an >= 1.5) ? 0.26 : 0.13;
            vec3 lw = vec3(0.299, 0.587, 0.114);
            float lc = dot(rgb, lw);
            float lap = dot(blur, lw) - lc;
            rgb = clamp(rgb - vec3(max(0.0, lap) * lineDark) + det * edgeGain, 0.0, 1.0);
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
        rgb = (rgb - 0.5) * cMul + 0.5;
    }
    if (abs(fc_br) > 0.05) {
        rgb += vec3(fc_br / 100.0 * 0.50);
    }
    if (abs(fc_bk) > 0.05) {
        float b = (fc_bk / 100.0) * 0.35;
        rgb = (b >= 0.0)
            ? (rgb - vec3(b * 0.5)) / max(0.2, 1.0 - b * 0.5)
            : rgb + vec3((-b) * 0.35);
    }
    if (abs(fc_sd) > 0.05 || abs(fc_hi) > 0.05) {
        float lm = dot(clamp(rgb, 0.0, 1.0), vec3(0.2126, 0.7152, 0.0722));
        if (abs(fc_sd) > 0.05) rgb += vec3((fc_sd / 100.0) * 0.50 * (1.0 - lm) * (1.0 - lm));
        if (abs(fc_hi) > 0.05) rgb += vec3((fc_hi / 100.0) * 0.50 * lm * lm);
    }
    if (fc_sc > 0.5) {
        vec3 cl = clamp(rgb, 0.0, 1.0);
        rgb = mix(cl, cl * cl * (3.0 - 2.0 * cl), 0.55);
    }
    if (abs(fc_tm) > 0.05) {
        float t = (fc_tm / 100.0) * 0.35;
        rgb = vec3(rgb.r * (1.0 + t), rgb.g, rgb.b * max(0.0, 1.0 - t));
    }
    if (abs(fc_ti) > 0.05) {
        float ti = (fc_ti / 100.0) * 0.25;
        rgb = vec3(rgb.r * (1.0 + ti * 0.4), rgb.g * max(0.0, 1.0 - ti), rgb.b * (1.0 + ti * 0.4));
    }
    if (abs(fc_rr) > 0.05 || abs(fc_gg) > 0.05 || abs(fc_bb) > 0.05) {
        rgb *= vec3(1.0 + fc_rr / 100.0, 1.0 + fc_gg / 100.0, 1.0 + fc_bb / 100.0);
    }
    if (abs(fc_hu) > 0.05) {
        float rad = fc_hu * 0.0174532925;
        float cs = cos(rad);
        float sn = sin(rad);
        float k = 1.0 / 3.0;
        float m = 0.57735027 * sn;
        float a = cs + k * (1.0 - cs);
        float b1 = k * (1.0 - cs) - m;
        float c1 = k * (1.0 - cs) + m;
        rgb = vec3(
            rgb.r * a + rgb.g * b1 + rgb.b * c1,
            rgb.r * c1 + rgb.g * a + rgb.b * b1,
            rgb.r * b1 + rgb.g * c1 + rgb.b * a
        );
    }
    if (abs(fc_sa) > 0.05 || abs(fc_vb) > 0.05) {
        float lv = dot(rgb, vec3(0.2126, 0.7152, 0.0722));
        if (abs(fc_sa) > 0.05) {
            float sMul = (fc_sa <= 0.0) ? max(0.0, 1.0 + fc_sa / 100.0) : (1.0 + fc_sa / 100.0 * 1.5);
            rgb = mix(vec3(lv), rgb, sMul);
        }
        if (abs(fc_vb) > 0.05) {
            float vAmt = (fc_vb / 100.0) * 1.5;
            float mxv = max(rgb.r, max(rgb.g, rgb.b));
            float mnv = min(rgb.r, min(rgb.g, rgb.b));
            float st = mxv - mnv;
            rgb = mix(vec3(lv), rgb, 1.0 + vAmt * (1.0 - st));
        }
    }
    return vec4(clamp(rgb, 0.0, 1.0), base.a);
}
""".trimIndent() + "\n"
    }

    /**
     * Exact compiled GLSL shader for GL classic (vo=gpu).
     * Compiled ONLY on release/preset/toggle (never while dragging!).
     */
    fun build(
        extraCo: Float, sa: Float, hu: Float,
        temp: Float, tint: Float, vib: Float, shd: Float, hi: Float, blk: Float,
        cas: Int, anime: Int, denoise: Int, ver: Int,
        splitCmp: Boolean = false, brSplit: Float = 0f, coSplit: Float = 0f, gaSplit: Float = 0f,
        balR: Float = 0f, balG: Float = 0f, balB: Float = 0f,
        sCurve: Boolean = false, deblock: Int = 0
    ): String? {
        val hasSa = abs(sa) > 0.01f
        val hasHu = abs(hu) > 0.01f
        val hasExtra = extraCo > 0.01f || hasSa || hasHu
        val hasExt = abs(temp) > 0.01f || abs(tint) > 0.01f || abs(vib) > 0.01f ||
            abs(shd) > 0.01f || abs(hi) > 0.01f || abs(blk) > 0.01f
        val hasRgb = abs(balR) > 0.01f || abs(balG) > 0.01f || abs(balB) > 0.01f
        val hasCas = cas > 0
        val hasAnime = anime > 0
        val hasDenoise = denoise > 0
        val hasDeblock = deblock > 0
        val hasEqSplit = splitCmp && (abs(brSplit) > 0.01f || abs(coSplit) > 0.01f || abs(gaSplit) > 0.01f)
        if (!hasExtra && !hasExt && !hasRgb && !sCurve && !hasCas && !hasAnime && !hasDenoise && !hasDeblock && !hasEqSplit && !splitCmp) {
            return null
        }

        val sb = StringBuilder()
        sb.appendLine("//!HOOK OUTPUT")
        sb.appendLine("//!BIND HOOKED")
        sb.appendLine("//!DESC fc_out_$ver")
        sb.appendLine("vec4 hook() {")
        sb.appendLine("    vec4 base = HOOKED_texOff(vec2(0.0, 0.0));")
        if (splitCmp) {
            sb.appendLine("    if (abs(HOOKED_pos.x - 0.5) < max(HOOKED_pt.x * 1.5, 0.0014)) return vec4(1.0, 1.0, 1.0, 1.0);")
            sb.appendLine("    if (HOOKED_pos.x < 0.5) return vec4(clamp(base.rgb, 0.0, 1.0), base.a);")
        }
        sb.appendLine("    vec3 rgb = base.rgb;")

        if (hasDenoise || hasDeblock) {
            val strength = max(denoise, deblock)
            val sig = if (strength >= 2) 0.052 else 0.022
            val mixAmt = if (strength >= 2) 0.78 else 0.48
            sb.appendLine("    {")
            sb.appendLine("        vec3 n = HOOKED_texOff(vec2(0.0, -1.0)).rgb;")
            sb.appendLine("        vec3 s = HOOKED_texOff(vec2(0.0,  1.0)).rgb;")
            sb.appendLine("        vec3 w = HOOKED_texOff(vec2(-1.0, 0.0)).rgb;")
            sb.appendLine("        vec3 e = HOOKED_texOff(vec2( 1.0, 0.0)).rgb;")
            sb.appendLine("        float sig2 = ${f(sig * sig)} + 1e-5;")
            sb.appendLine("        float wn = exp(-dot(n - rgb, n - rgb) / sig2);")
            sb.appendLine("        float ws = exp(-dot(s - rgb, s - rgb) / sig2);")
            sb.appendLine("        float ww = exp(-dot(w - rgb, w - rgb) / sig2);")
            sb.appendLine("        float we = exp(-dot(e - rgb, e - rgb) / sig2);")
            sb.appendLine("        vec3 avg = (rgb + n * wn + s * ws + w * ww + e * we) / (1.0 + wn + ws + ww + we);")
            sb.appendLine("        rgb = mix(rgb, avg, ${f(mixAmt)});")
            sb.appendLine("    }")
        }

        if (hasCas || hasAnime) {
            sb.appendLine("    {")
            sb.appendLine("        vec3 n = HOOKED_texOff(vec2(0.0, -1.0)).rgb;")
            sb.appendLine("        vec3 s = HOOKED_texOff(vec2(0.0,  1.0)).rgb;")
            sb.appendLine("        vec3 w = HOOKED_texOff(vec2(-1.0, 0.0)).rgb;")
            sb.appendLine("        vec3 e = HOOKED_texOff(vec2( 1.0, 0.0)).rgb;")
            sb.appendLine("        vec3 mn = min(rgb, min(min(n, s), min(w, e)));")
            sb.appendLine("        vec3 mx = max(rgb, max(max(n, s), max(w, e)));")
            sb.appendLine("        vec3 blur = (n + s + w + e) * 0.25;")
            sb.appendLine("        vec3 det = rgb - blur;")
            if (hasCas) {
                val str = (cas / 100.0) * 0.90
                sb.appendLine("        vec3 amp = sqrt(clamp(min(mn, 1.0 - mx) / max(mx, vec3(0.001)), 0.0, 1.0));")
                sb.appendLine("        rgb = clamp(rgb + det * amp * ${f(str)}, 0.0, 1.0);")
            }
            if (hasAnime) {
                val edgeGain = if (anime >= 2) 0.58 else 0.30
                val lineDark = if (anime >= 2) 0.26 else 0.13
                sb.appendLine("        vec3 lw = vec3(0.299, 0.587, 0.114);")
                sb.appendLine("        float lap = dot(blur, lw) - dot(rgb, lw);")
                sb.appendLine("        rgb = clamp(rgb - vec3(max(0.0, lap) * ${f(lineDark)}) + det * ${f(edgeGain)}, 0.0, 1.0);")
            }
            sb.appendLine("    }")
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
                sb.appendLine("    rgb = (rgb - 0.5) * ${f(cMul)} + 0.5;")
            }
            if (abs(brSplit) > 0.01f) {
                sb.appendLine("    rgb += vec3(${f(brSplit.toDouble() / 100.0 * 0.50)});")
            }
        } else if (extraCo > 0.01f) {
            val mul = 1.0 + (extraCo.toDouble() / 100.0) * 2.5
            sb.appendLine("    rgb = (rgb - 0.5) * ${f(mul)} + 0.5;")
        }

        if (abs(blk) > 0.01f) {
            val b = (blk.toDouble() / 100.0) * 0.35
            sb.appendLine(
                if (b >= 0.0) "    rgb = (rgb - vec3(${f(b * 0.5)})) / ${f(Math.max(0.2, 1.0 - b * 0.5))};"
                else "    rgb += vec3(${f((-b) * 0.35)});"
            )
        }

        if (abs(shd) > 0.01f || abs(hi) > 0.01f) {
            sb.appendLine("    float lm = dot(clamp(rgb, 0.0, 1.0), vec3(0.2126, 0.7152, 0.0722));")
            if (abs(shd) > 0.01f) sb.appendLine("    rgb += vec3(${f((shd.toDouble() / 100.0) * 0.50)} * (1.0 - lm) * (1.0 - lm));")
            if (abs(hi) > 0.01f) sb.appendLine("    rgb += vec3(${f((hi.toDouble() / 100.0) * 0.50)} * lm * lm);")
        }

        if (sCurve) {
            sb.appendLine("    { vec3 cl = clamp(rgb, 0.0, 1.0); rgb = mix(cl, cl * cl * (3.0 - 2.0 * cl), 0.55); }")
        }

        if (abs(temp) > 0.01f) {
            val t = (temp.toDouble() / 100.0) * 0.35
            sb.appendLine("    rgb = vec3(rgb.r * ${f(1.0 + t)}, rgb.g, rgb.b * ${f(Math.max(0.0, 1.0 - t))});")
        }

        if (abs(tint) > 0.01f) {
            val ti = (tint.toDouble() / 100.0) * 0.25
            sb.appendLine("    rgb = vec3(rgb.r * ${f(1.0 + ti * 0.4)}, rgb.g * ${f(Math.max(0.0, 1.0 - ti))}, rgb.b * ${f(1.0 + ti * 0.4)});")
        }

        if (hasRgb) {
            sb.appendLine("    rgb *= vec3(${f(1.0 + balR / 100.0)}, ${f(1.0 + balG / 100.0)}, ${f(1.0 + balB / 100.0)});")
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
            sb.appendLine("    rgb = vec3(rgb.r * ${f(a)} + rgb.g * ${f(b1)} + rgb.b * ${f(c1)}, rgb.r * ${f(c1)} + rgb.g * ${f(a)} + rgb.b * ${f(b1)}, rgb.r * ${f(b1)} + rgb.g * ${f(c1)} + rgb.b * ${f(a)});")
        }

        if (hasSa || abs(vib) > 0.01f) {
            sb.appendLine("    float lv = dot(rgb, vec3(0.2126, 0.7152, 0.0722));")
            if (hasSa) {
                val sMul = if (sa <= 0f) (1.0 + sa.toDouble() / 100.0).coerceAtLeast(0.0) else 1.0 + (sa.toDouble() / 100.0) * 1.5
                sb.appendLine("    rgb = mix(vec3(lv), rgb, ${f(sMul)});")
            }
            if (abs(vib) > 0.01f) {
                val vAmt = (vib.toDouble() / 100.0) * 1.5
                sb.appendLine("    float st = max(rgb.r, max(rgb.g, rgb.b)) - min(rgb.r, min(rgb.g, rgb.b));")
                sb.appendLine("    rgb = mix(vec3(lv), rgb, 1.0 + ${f(vAmt)} * (1.0 - st));")
            }
        }

        sb.appendLine("    return vec4(clamp(rgb, 0.0, 1.0), base.a);")
        sb.appendLine("}")
        return sb.toString()
    }
}
