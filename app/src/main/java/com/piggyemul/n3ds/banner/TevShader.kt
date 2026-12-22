package com.piggyemul.n3ds.banner

/** PICA 텍스처 결합기(TEV) 6단계를 GLSL ES 3.0 프래그먼트 셰이더로 옮긴다(SPICA FragmentShaderGenerator 참고, 퍼블릭 도메인). */
object TevShader {
    const val VERTEX = """#version 300 es
layout(location = 0) in vec3 a_pos;
layout(location = 1) in vec3 a_nrm;
layout(location = 2) in vec4 a_col;
layout(location = 3) in vec2 a_uv0;
layout(location = 4) in vec2 a_uv1;
layout(location = 5) in vec2 a_uv2;
uniform mat4 u_mvp;
uniform mat4 u_mv;
uniform mat4 u_t0;
uniform mat4 u_t1;
uniform mat4 u_t2;
uniform ivec3 u_src;
uniform ivec3 u_map;
out vec4 v_col;
out vec2 v_uv0;
out vec2 v_uv1;
out vec2 v_uv2;
out vec3 v_nrm;
out vec3 v_view;
vec2 pick(int i) { return i == 1 ? a_uv1 : (i == 2 ? a_uv2 : a_uv0); }
void main() {
    gl_Position = u_mvp * vec4(a_pos, 1.0);
    v_col = a_col;
    v_nrm = mat3(u_mv) * a_nrm;
    // 반사 매핑(1·2): 시점 공간 법선으로 uv를 만든다
    vec2 env = normalize(v_nrm).xy * 0.5 + 0.5;
    v_uv0 = (u_t0 * vec4(u_map.x == 1 || u_map.x == 2 ? env : pick(u_src.x), 0.0, 1.0)).xy;
    v_uv1 = (u_t1 * vec4(u_map.y == 1 || u_map.y == 2 ? env : pick(u_src.y), 0.0, 1.0)).xy;
    v_uv2 = (u_t2 * vec4(u_map.z == 1 || u_map.z == 2 ? env : pick(u_src.z), 0.0, 1.0)).xy;
    v_view = (u_mv * vec4(a_pos, 1.0)).xyz;
}
"""

    private fun f(v: Float) = String.format(java.util.Locale.US, "%.5f", v)

    fun fragment(m: BMaterial): String {
        val sb = StringBuilder()
        sb.append("#version 300 es\nprecision mediump float;\n")
        sb.append("uniform sampler2D u_tex0;\nuniform sampler2D u_tex1;\nuniform sampler2D u_tex2;\n")
        sb.append("uniform vec4 u_c[11];\n")
        sb.append("in vec4 v_col;\nin vec2 v_uv0;\nin vec2 v_uv1;\nin vec2 v_uv2;\nin vec3 v_nrm;\nin vec3 v_view;\nout vec4 o_color;\n")
        sb.append("void main() {\n")
        // 단순 조명: 화면 위 앞쪽에서 비추는 흰 빛 하나(LUT 없이, 19개 배너로 확인한 값)
        sb.append("\tvec3 N = normalize(v_nrm);\n\tvec3 L = normalize(vec3(0.3, 0.45, 0.84));\n")
        sb.append("\tfloat ln = max(dot(N, L), 0.0);\n")
        sb.append("\tvec4 FragPri = clamp(vec4(u_c[0].rgb + u_c[1].rgb * 0.4 + u_c[2].rgb * 0.75 * ln, 1.0), 0.0, 1.0);\n")
        sb.append("\tvec4 FragSec = vec4(0.0, 0.0, 0.0, 1.0);\n")
        for (u in 0..2) sb.append("\tvec4 Tex$u = texture(u_tex$u, vec2(v_uv$u.x, 1.0 - v_uv$u.y));\n")
        val bc = m.bufferColor
        sb.append("\tvec4 Buf = vec4(${f(bc[0])}, ${f(bc[1])}, ${f(bc[2])}, ${f(bc[3])});\n")
        sb.append("\tvec4 Prev = v_col;\n\tvec4 Out = v_col;\n")
        for (st in 0 until 6) {
            val o = st * 11
            if (o + 10 >= m.tev.size) break
            val srcC = m.tev[o]; val srcA = m.tev[o + 1]; val opC = m.tev[o + 2]; val opA = m.tev[o + 3]
            val combC = m.tev[o + 4]; val combA = m.tev[o + 5]; val scC = m.tev[o + 6]; val scA = m.tev[o + 7]
            val bufC = m.tev[o + 8]; val bufA = m.tev[o + 9]; val k = m.tev[o + 10]
            val cArgs = Array(3) { i -> colorArg(srcC shr (i * 4) and 0xF, opC shr (i * 4) and 0xF, k) }
            val aArgs = Array(3) { i -> alphaArg(srcA shr (i * 4) and 0xF, opA shr (i * 4) and 0xF, k) }
            sb.append("\t// stage $st\n")
            sb.append("\tOut.rgb = ").append(combineRgb(combC, cArgs)).append(";\n")
            sb.append("\tOut.a = ").append(combineA(combA, aArgs)).append(";\n")
            if (scC == 1) sb.append("\tOut.rgb = min(Out.rgb * 2.0, 1.0);\n") else if (scC == 2) sb.append("\tOut.rgb = min(Out.rgb * 4.0, 1.0);\n")
            if (scA == 1) sb.append("\tOut.a = min(Out.a * 2.0, 1.0);\n") else if (scA == 2) sb.append("\tOut.a = min(Out.a * 4.0, 1.0);\n")
            // 버퍼는 한 단계 늦게 반영된다(PICA 동작)
            if (bufC != 0) sb.append("\tBuf.rgb = Prev.rgb;\n")
            if (bufA != 0) sb.append("\tBuf.a = Prev.a;\n")
            sb.append("\tPrev = Out;\n")
        }
        val at = m.alphaTest
        if (at.size >= 3 && at[0] != 0) {
            val ref = f(at[2] / 255f)
            when (at[1]) {
                0 -> sb.append("\tdiscard;\n")
                2 -> sb.append("\tif (Out.a != $ref) discard;\n")
                3 -> sb.append("\tif (Out.a == $ref) discard;\n")
                4 -> sb.append("\tif (Out.a >= $ref) discard;\n")
                5 -> sb.append("\tif (Out.a > $ref) discard;\n")
                6 -> sb.append("\tif (Out.a <= $ref) discard;\n")
                7 -> sb.append("\tif (Out.a < $ref) discard;\n")
            }
        }
        sb.append("\to_color = Out;\n}\n")
        return sb.toString()
    }

    private fun source(s: Int, k: Int) = when (s) {
        0 -> "v_col"
        1 -> "FragPri"
        2 -> "FragSec"
        3 -> "Tex0"
        4 -> "Tex1"
        5 -> "Tex2"
        13 -> "Buf"
        // 0..5: const0..5, 6 이상: emission부터 센 재질 색
        14 -> if (k in 0..5) "u_c[${5 + k}]" else "u_c[${(k - 6).coerceIn(0, 4)}]"
        15 -> "Prev"
        else -> "v_col"
    }

    private fun colorArg(src: Int, op: Int, k: Int): String {
        val s = source(src, k)
        val v = when (op and 1.inv()) {
            2 -> "$s.aaa"
            4 -> "$s.rrr"
            8 -> "$s.ggg"
            12 -> "$s.bbb"
            else -> "$s.rgb"
        }
        return if (op and 1 != 0) "(vec3(1.0) - $v)" else v
    }

    private fun alphaArg(src: Int, op: Int, k: Int): String {
        val s = source(src, k)
        val v = when (op and 1.inv()) {
            2 -> "$s.r"
            4 -> "$s.g"
            6 -> "$s.b"
            else -> "$s.a"
        }
        return if (op and 1 != 0) "(1.0 - $v)" else v
    }

    private fun combineRgb(mode: Int, a: Array<String>) = when (mode) {
        0 -> a[0]
        1 -> "${a[0]} * ${a[1]}"
        2 -> "min(${a[0]} + ${a[1]}, 1.0)"
        3 -> "clamp(${a[0]} + ${a[1]} - 0.5, 0.0, 1.0)"
        4 -> "mix(${a[1]}, ${a[0]}, ${a[2]})"
        5 -> "max(${a[0]} - ${a[1]}, 0.0)"
        6, 7 -> "vec3(clamp(4.0 * dot(${a[0]} - 0.5, ${a[1]} - 0.5), 0.0, 1.0))"
        8 -> "min(${a[0]} * ${a[1]} + ${a[2]}, 1.0)"
        9 -> "min(${a[0]} + ${a[1]}, 1.0) * ${a[2]}"
        else -> a[0]
    }

    private fun combineA(mode: Int, a: Array<String>) = when (mode) {
        0 -> a[0]
        1 -> "${a[0]} * ${a[1]}"
        2 -> "min(${a[0]} + ${a[1]}, 1.0)"
        3 -> "clamp(${a[0]} + ${a[1]} - 0.5, 0.0, 1.0)"
        4 -> "mix(${a[1]}, ${a[0]}, ${a[2]})"
        5 -> "max(${a[0]} - ${a[1]}, 0.0)"
        6, 7 -> "clamp(4.0 * (${a[0]} - 0.5) * (${a[1]} - 0.5), 0.0, 1.0)"
        8 -> "min(${a[0]} * ${a[1]} + ${a[2]}, 1.0)"
        9 -> "min(${a[0]} + ${a[1]}, 1.0) * ${a[2]}"
        else -> a[0]
    }
}
