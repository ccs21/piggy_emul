package com.piggyemul.n3ds.banner

import android.opengl.GLES30
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import android.os.SystemClock
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 배너 모델을 GLES 3.0으로 그린다. 뼈 스키닝은 CPU에서(배너는 정점이 적다), 30fps로 제한.
 * 애니메이션이 없는 배너는 좌우로 천천히 흔든다.
 */
class BannerRenderer(private val bgImage: android.graphics.Bitmap?, private val bgColor: Int, private val onError: (String) -> Unit) : GLSurfaceView.Renderer {
    private var bgTex = 0
    private var bgProgram = 0
    private var bgVao = 0
    @Volatile private var pending: List<BModel>? = null
    @Volatile private var pendingSet = false
    private var model: List<BModel>? = null
    private var gpu: Scene? = null
    private var width = 1
    private var height = 1
    private var start = 0L
    private var lastFrame = 0L

    /** 다른 스레드에서 불러도 된다. null이면 지운다. 공통 모델 + 지역 모델을 같이 그린다. */
    fun setModel(m: List<BModel>?) {
        pending = m
        pendingSet = true
    }

    
    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        // 컨텍스트가 새로 생기면 예전 GL 객체는 무효
        gpu = null
        bgProgram = 0
        bgTex = 0
        if (model != null && !pendingSet) { pending = model; pendingSet = true }
        model = null
    }

    override fun onSurfaceChanged(gl: GL10?, w: Int, h: Int) {
        width = max(1, w); height = max(1, h)
        GLES30.glViewport(0, 0, width, height)
    }

    override fun onDrawFrame(gl: GL10?) {
        // 30fps로 제한(전기·발열 아끼기)
        val now = SystemClock.uptimeMillis()
        val wait = 33 - (now - lastFrame)
        if (wait in 1..33) try { Thread.sleep(wait) } catch (_: InterruptedException) {}
        lastFrame = SystemClock.uptimeMillis()

        if (pendingSet) {
            pendingSet = false
            gpu?.release()
            gpu = null
            model = pending
            pending = null
            model?.takeIf { it.isNotEmpty() }?.let {
                try {
                    gpu = Scene(it)
                } catch (e: Throwable) {
                    model = null
                    onError("gpu: $e")
                }
            }
            start = SystemClock.uptimeMillis()
        }
        GLES30.glDepthMask(true)
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT or GLES30.GL_DEPTH_BUFFER_BIT)
        background()
        val g = gpu ?: return
        try {
            g.draw((SystemClock.uptimeMillis() - start) / 1000f, width, height)
        } catch (e: Throwable) {
            gpu = null
            model = null
            onError("draw: $e")
        }
    }

    /** 바탕: 사용자가 만든 배경 그림을 화면에 꽉 차게(가운데 맞춰 잘라서). 그림이 없으면 단색. */
    private fun background() {
        val img = bgImage
        try {
            if (img == null) throw IllegalStateException("no image")
            if (bgProgram == 0) {
                bgProgram = link(BG_VS, BG_FS)
                val v = IntArray(1)
                GLES30.glGenVertexArrays(1, v, 0)
                bgVao = v[0]
                val t = IntArray(1)
                GLES30.glGenTextures(1, t, 0)
                bgTex = t[0]
                GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, bgTex)
                GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
                GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
                GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
                GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
                android.opengl.GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, img, 0)
            }
            GLES30.glUseProgram(bgProgram)
            // 가운데 맞춰 자르기: 화면과 그림의 가로세로 비율 차이만큼 uv를 줄인다
            val screen = width.toFloat() / height
            val pic = img.width.toFloat() / img.height
            val sx = if (screen < pic) screen / pic else 1f
            val sy = if (screen > pic) pic / screen else 1f
            GLES30.glUniform2f(GLES30.glGetUniformLocation(bgProgram, "u_scale"), sx, sy)
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, bgTex)
            GLES30.glUniform1i(GLES30.glGetUniformLocation(bgProgram, "u_tex"), 0)
            GLES30.glDisable(GLES30.GL_DEPTH_TEST)
            GLES30.glDisable(GLES30.GL_BLEND)
            GLES30.glDisable(GLES30.GL_CULL_FACE)
            GLES30.glDepthMask(false)
            GLES30.glBindVertexArray(bgVao)
            GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 3)
            GLES30.glBindVertexArray(0)
            GLES30.glDepthMask(true)
        } catch (e: Throwable) {
            GLES30.glClearColor((bgColor shr 16 and 0xFF) / 255f, (bgColor shr 8 and 0xFF) / 255f, (bgColor and 0xFF) / 255f, 1f)
            GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
        }
    }

    /** 같이 그리는 모델들(공통 + 지역): 카메라·흔들기·그리는 순서를 함께 정한다. */
    private inner class Scene(models: List<BModel>) {
        val parts = models.map { Gpu(it) }
        val animated = parts.any { it.animated }
        private var fitAspect = -1f
        private var dist = 1f
        private var near = 0.1f
        private var far = 10f
        private val lo = FloatArray(3)
        private val hi = FloatArray(3)
        val center = FloatArray(3)
        var halfW = 1f
        var halfH = 1f
        val items = parts.flatMap { g -> g.meshes.map { g to it } }.sortedWith(compareBy(
            { (g, mg) -> g.m.materials.getOrNull(mg.mesh.material)?.layer ?: 0 },
            { (_, mg) -> mg.mesh.priority }))

        init {
            val lo = FloatArray(3) { Float.MAX_VALUE }
            val hi = FloatArray(3) { -Float.MAX_VALUE }
            for (g in parts) for (a in 0..2) {
                lo[a] = minOf(lo[a], g.lo[a]); hi[a] = maxOf(hi[a], g.hi[a])
            }
            for (a in 0..2) { center[a] = (lo[a] + hi[a]) / 2; this.lo[a] = lo[a]; this.hi[a] = hi[a] }
            halfW = max(0.001f, (hi[0] - lo[0]) / 2)
            halfH = max(0.001f, (hi[1] - lo[1]) / 2)
        }

        fun draw(time: Float, w: Int, h: Int) {
            // 움직임 없는 배너: 중심을 축으로 좌우 ±25도 천천히 흔들기(한 바퀴 돌리면 뒷면에서 제목이 사라진다)
            val ang = if (animated) 0f else (25.0 * sin(time * 2 * Math.PI / 8.0)).toFloat()
            for (g in parts) g.pose(time, ang)
            val proj = FloatArray(16)
            val view = FloatArray(16)
            val modelM = FloatArray(16)
            val mv = FloatArray(16)
            val mvp = FloatArray(16)
            val aspect = w.toFloat() / h
            val fov = 30f
            if (aspect != fitAspect) fit(aspect)
            Matrix.perspectiveM(proj, 0, fov, aspect, near, far)
            Matrix.setLookAtM(view, 0, center[0], center[1], center[2] + dist, center[0], center[1], center[2], 0f, 1f, 0f)
            Matrix.setIdentityM(modelM, 0)
            if (ang != 0f) {
                Matrix.translateM(modelM, 0, center[0], center[1], center[2])
                Matrix.rotateM(modelM, 0, ang, 0f, 1f, 0f)
                Matrix.translateM(modelM, 0, -center[0], -center[1], -center[2])
            }
            Matrix.multiplyMM(mv, 0, view, 0, modelM, 0)
            Matrix.multiplyMM(mvp, 0, proj, 0, mv, 0)
            for ((g, mg) in items) {
                val mat = g.m.materials.getOrNull(mg.mesh.material) ?: continue
                val prog = g.programs.getOrPut(mg.mesh.material) { Program(mat) }
                val matIdx = mg.mesh.material
                val anim = g.m.matAnim
                prog.use(mat, mvp, mv, { u -> anim?.uvTransform(matIdx, u, time * FPS, mat.uvTransform[u]) ?: mat.uvTransform[u] }) { name -> g.textures[name] }
                mg.draw()
            }
            GLES30.glBindVertexArray(0)
        }


        /**
         * 카메라 거리: bbox 꼭짓점 8개를 (흔드는 배너는 0·±25도로 돌려서) 모두 화면 안에 넣는 거리.
         * 가까운 면·먼 면은 물체 앞뒤에 딱 맞춰 깊이 정밀도를 지킨다.
         */
        private fun fit(aspect: Float) {
            fitAspect = aspect
            val t = kotlin.math.tan(Math.toRadians(15.0)).toFloat()
            val angles = if (animated) listOf(0f) else listOf(0f, 25f, -25f)
            var d = 0f
            var r = 0f
            for (a in angles) {
                val c = kotlin.math.cos(Math.toRadians(a.toDouble())).toFloat()
                val sn = kotlin.math.sin(Math.toRadians(a.toDouble())).toFloat()
                for (k in 0 until 8) {
                    val x = (if (k and 1 == 0) lo[0] else hi[0]) - center[0]
                    val y = (if (k and 2 == 0) lo[1] else hi[1]) - center[1]
                    val z = (if (k and 4 == 0) lo[2] else hi[2]) - center[2]
                    val xr = c * x + sn * z
                    val zr = -sn * x + c * z
                    d = max(d, zr + max(kotlin.math.abs(y) / t, kotlin.math.abs(xr) / (t * aspect)) * 1.06f)
                    r = max(r, sqrt(xr * xr + y * y + zr * zr))
                }
            }
            r = max(r * 1.05f, 0.001f)
            dist = max(d, r * 1.1f)
            near = max(dist * 0.2f, dist - r)
            far = dist + r
        }

        fun release() = parts.forEach { it.release() }
    }

    /** 모델 하나의 GL 자원. */
    private inner class Gpu(val m: BModel) {
        val rest: Array<FloatArray> = BannerMath.restPose(m.bones)
        val skin = Array(m.bones.size) { FloatArray(16) }
        val meshes = m.meshes.map { MeshGpu(it) }
        val programs = HashMap<Int, Program>()
        val textures = HashMap<String, Int>()
        val lo = m.bboxMin
        val hi = m.bboxMax
        val animated = m.anim != null && m.bones.isNotEmpty()
        val billboard = m.bones.any { it.billboard != 0 }
        private var posed = false
        private var lastAng = Float.NaN

        init {
            pose(0f, 0f)
            for (mg in meshes) mg.upload()
            for ((name, t) in m.textures) textures[name] = texture(t)
        }

        /** 이번 프레임 자세. ang: 모델 흔들기 각도(도). 늘 카메라를 보는 뼈는 그만큼 되돌린다. */
        fun pose(time: Float, ang: Float) {
            if (posed && !animated && (!billboard || ang == lastAng)) return
            var world: Array<FloatArray> = m.anim?.let { a -> a.pose(time * FPS, m.bones) } ?: rest
            if (billboard && ang != 0f) {
                world = Array(world.size) { b ->
                    val wm = world[b]
                    if (m.bones[b].billboard == 0) wm else {
                        val r = FloatArray(16)
                        Matrix.setIdentityM(r, 0)
                        Matrix.translateM(r, 0, wm[12], wm[13], wm[14])
                        Matrix.rotateM(r, 0, -ang, 0f, 1f, 0f)
                        Matrix.translateM(r, 0, -wm[12], -wm[13], -wm[14])
                        FloatArray(16).also { Matrix.multiplyMM(it, 0, r, 0, wm, 0) }
                    }
                }
            }
            for (b in m.bones.indices) Matrix.multiplyMM(skin[b], 0, world[b], 0, m.bones[b].invWorld, 0)
            for (mg in meshes) mg.skin(world)
            if (posed) for (mg in meshes) mg.update()
            posed = true
            lastAng = ang
        }

        fun release() {
            for (mg in meshes) mg.release()
            for (p in programs.values) GLES30.glDeleteProgram(p.id)
            if (textures.isNotEmpty()) GLES30.glDeleteTextures(textures.size, textures.values.toIntArray(), 0)
        }

        private fun texture(t: BTexture): Int {
            val ids = IntArray(1)
            GLES30.glGenTextures(1, ids, 0)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, ids[0])
            val buf = ByteBuffer.allocateDirect(t.rgba.size).order(ByteOrder.nativeOrder())
            buf.put(t.rgba).position(0)
            GLES30.glPixelStorei(GLES30.GL_UNPACK_ALIGNMENT, 1)
            GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA, t.w, t.h, 0, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, buf)
            return ids[0]
        }

        /** 메시 하나: 위치·법선은 매 프레임 바뀔 수 있는 버퍼, 색·uv는 고정 버퍼. */
        inner class MeshGpu(val mesh: BMesh) {
            val count = mesh.pos.size / 3
            val outPos = FloatArray(count * 3)
            val outNrm = FloatArray(count * 3)
            val vao = IntArray(1)
            val vbo = IntArray(3)
            var dyn: FloatBuffer? = null

            fun skin(world: Array<FloatArray>) {
                val pos = mesh.pos
                val nrm = mesh.normal
                val idx = mesh.boneIdx
                val w = mesh.boneW
                val nb = skin.size
                val tmp = FloatArray(16)
                for (v in 0 until count) {
                    val mtx: FloatArray? = when {
                        mesh.skinning == 2 && idx != null && w != null -> {
                            java.util.Arrays.fill(tmp, 0f)
                            var any = false
                            for (k in 0..3) {
                                val wt = w[v * 4 + k]
                                val b = idx[v * 4 + k].toInt() and 0xFF
                                if (wt == 0f || b >= nb) continue
                                val s = skin[b]
                                for (e in 0..15) tmp[e] += s[e] * wt
                                any = true
                            }
                            if (any) tmp else null
                        }
                        mesh.skinning == 1 && idx != null -> (idx[v * 4].toInt() and 0xFF).takeIf { it < nb }?.let { world[it] }
                        mesh.fixedBone in 0 until nb -> world[mesh.fixedBone]
                        else -> null
                    }
                    val x = pos[v * 3]; val y = pos[v * 3 + 1]; val z = pos[v * 3 + 2]
                    if (mtx == null) {
                        outPos[v * 3] = x; outPos[v * 3 + 1] = y; outPos[v * 3 + 2] = z
                        if (nrm != null) { outNrm[v * 3] = nrm[v * 3]; outNrm[v * 3 + 1] = nrm[v * 3 + 1]; outNrm[v * 3 + 2] = nrm[v * 3 + 2] }
                        else { outNrm[v * 3 + 2] = 1f }
                        continue
                    }
                    outPos[v * 3] = mtx[0] * x + mtx[4] * y + mtx[8] * z + mtx[12]
                    outPos[v * 3 + 1] = mtx[1] * x + mtx[5] * y + mtx[9] * z + mtx[13]
                    outPos[v * 3 + 2] = mtx[2] * x + mtx[6] * y + mtx[10] * z + mtx[14]
                    if (nrm != null) {
                        val a = nrm[v * 3]; val b = nrm[v * 3 + 1]; val c = nrm[v * 3 + 2]
                        outNrm[v * 3] = mtx[0] * a + mtx[4] * b + mtx[8] * c
                        outNrm[v * 3 + 1] = mtx[1] * a + mtx[5] * b + mtx[9] * c
                        outNrm[v * 3 + 2] = mtx[2] * a + mtx[6] * b + mtx[10] * c
                    } else {
                        outNrm[v * 3] = 0f; outNrm[v * 3 + 1] = 0f; outNrm[v * 3 + 2] = 1f
                    }
                }
            }

            private fun fill() {
                val d = dyn ?: ByteBuffer.allocateDirect(count * 6 * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().also { dyn = it }
                d.position(0)
                for (v in 0 until count) {
                    d.put(outPos, v * 3, 3)
                    d.put(outNrm, v * 3, 3)
                }
                d.position(0)
            }

            fun upload() {
                GLES30.glGenVertexArrays(1, vao, 0)
                GLES30.glGenBuffers(3, vbo, 0)
                GLES30.glBindVertexArray(vao[0])
                fill()
                GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo[0])
                GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, count * 24, dyn, if (animated || billboard) GLES30.GL_DYNAMIC_DRAW else GLES30.GL_STATIC_DRAW)
                GLES30.glEnableVertexAttribArray(0)
                GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, 24, 0)
                GLES30.glEnableVertexAttribArray(1)
                GLES30.glVertexAttribPointer(1, 3, GLES30.GL_FLOAT, false, 24, 12)
                // 색(4) + uv 3개(2x3) = 10 floats
                val st = ByteBuffer.allocateDirect(count * 40).order(ByteOrder.nativeOrder()).asFloatBuffer()
                val col = mesh.color
                for (v in 0 until count) {
                    if (col != null && col.size >= (v + 1) * 4) st.put(col, v * 4, 4) else st.put(floatArrayOf(1f, 1f, 1f, 1f))
                    for (u in 0..2) {
                        val uv = mesh.uv.getOrNull(u)
                        if (uv != null && uv.size >= (v + 1) * 2) st.put(uv, v * 2, 2) else st.put(floatArrayOf(0f, 0f))
                    }
                }
                st.position(0)
                GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo[1])
                GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, count * 40, st, GLES30.GL_STATIC_DRAW)
                GLES30.glEnableVertexAttribArray(2)
                GLES30.glVertexAttribPointer(2, 4, GLES30.GL_FLOAT, false, 40, 0)
                for (u in 0..2) {
                    GLES30.glEnableVertexAttribArray(3 + u)
                    GLES30.glVertexAttribPointer(3 + u, 2, GLES30.GL_FLOAT, false, 40, 16 + u * 8)
                }
                val ib = ByteBuffer.allocateDirect(mesh.indices.size * 2).order(ByteOrder.nativeOrder()).asShortBuffer()
                ib.put(mesh.indices).position(0)
                GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, vbo[2])
                GLES30.glBufferData(GLES30.GL_ELEMENT_ARRAY_BUFFER, mesh.indices.size * 2, ib, GLES30.GL_STATIC_DRAW)
                GLES30.glBindVertexArray(0)
            }

            fun update() {
                fill()
                GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo[0])
                GLES30.glBufferSubData(GLES30.GL_ARRAY_BUFFER, 0, count * 24, dyn)
            }

            fun draw() {
                if (mesh.indices.isEmpty()) return
                GLES30.glBindVertexArray(vao[0])
                GLES30.glDrawElements(GLES30.GL_TRIANGLES, mesh.indices.size, GLES30.GL_UNSIGNED_SHORT, 0)
            }

            fun release() {
                GLES30.glDeleteVertexArrays(1, vao, 0)
                GLES30.glDeleteBuffers(3, vbo, 0)
            }
        }
    }

    /** 재질 하나의 셰이더 프로그램. */
    private inner class Program(mat: BMaterial) {
        val id: Int
        private val uMvp: Int
        private val uMv: Int
        private val uT: IntArray
        private val uSrc: Int
        private val uMap: Int
        private val uC: Int
        private val uTex: IntArray

        init {
            id = link(TevShader.VERTEX, TevShader.fragment(mat))
            uMvp = GLES30.glGetUniformLocation(id, "u_mvp")
            uMv = GLES30.glGetUniformLocation(id, "u_mv")
            uT = IntArray(3) { GLES30.glGetUniformLocation(id, "u_t$it") }
            uSrc = GLES30.glGetUniformLocation(id, "u_src")
            uMap = GLES30.glGetUniformLocation(id, "u_map")
            uC = GLES30.glGetUniformLocation(id, "u_c")
            uTex = IntArray(3) { GLES30.glGetUniformLocation(id, "u_tex$it") }
        }

        fun use(mat: BMaterial, mvp: FloatArray, mv: FloatArray, xf: (Int) -> FloatArray, tex: (String) -> Int?) {
            GLES30.glUseProgram(id)
            GLES30.glUniformMatrix4fv(uMvp, 1, false, mvp, 0)
            GLES30.glUniformMatrix4fv(uMv, 1, false, mv, 0)
            for (u in 0..2) {
                val t = (if (u < mat.uvTransform.size) xf(u) else null)?.takeIf { it.size >= 16 } ?: IDENTITY
                GLES30.glUniformMatrix4fv(uT[u], 1, false, t, 0)
            }
            val s = mat.uvSource
            GLES30.glUniform3i(uSrc, s.getOrElse(0) { 0 }, s.getOrElse(1) { 1 }, s.getOrElse(2) { 2 })
            val mp = mat.uvMapping
            GLES30.glUniform3i(uMap, mp.getOrElse(0) { 0 }, mp.getOrElse(1) { 0 }, mp.getOrElse(2) { 0 })
            if (mat.colors.size >= 44) GLES30.glUniform4fv(uC, 11, mat.colors, 0)
            for (u in 0..2) {
                GLES30.glActiveTexture(GLES30.GL_TEXTURE0 + u)
                val name = mat.tex.getOrNull(u)
                GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, name?.let(tex) ?: 0)
                if (name != null) {
                    GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, wrap(mat.wrapU.getOrElse(u) { 2 }))
                    GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, wrap(mat.wrapV.getOrElse(u) { 2 }))
                    val f = if (mat.linear.getOrElse(u) { true }) GLES30.GL_LINEAR else GLES30.GL_NEAREST
                    GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, f)
                    GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, f)
                }
                GLES30.glUniform1i(uTex[u], u)
            }
            val b = mat.blend
            // 방식 0 끔, 1·2 섞기, 3 논리 연산(지원 안 함 → 끔)
            if (b.size >= 7 && (b[0] == 1 || b[0] == 2)) {
                GLES30.glEnable(GLES30.GL_BLEND)
                val bc = mat.blendColor
                if (bc.size >= 4) GLES30.glBlendColor(bc[0], bc[1], bc[2], bc[3])
                GLES30.glBlendFuncSeparate(blendFunc(b[1]), blendFunc(b[2]), blendFunc(b[3]), blendFunc(b[4]))
                GLES30.glBlendEquationSeparate(blendEq(b[5]), blendEq(b[6]))
            } else GLES30.glDisable(GLES30.GL_BLEND)
            if (mat.depthTest) {
                GLES30.glEnable(GLES30.GL_DEPTH_TEST)
                GLES30.glDepthFunc(depthFunc(mat.depthFunc))
            } else GLES30.glDisable(GLES30.GL_DEPTH_TEST)
            // 0 앞면 버림, 1 뒷면 버림, 2 모두, 3 안 버림(앞면 = 반시계)
            when (mat.cull) {
                0 -> { GLES30.glEnable(GLES30.GL_CULL_FACE); GLES30.glCullFace(GLES30.GL_FRONT) }
                1 -> { GLES30.glEnable(GLES30.GL_CULL_FACE); GLES30.glCullFace(GLES30.GL_BACK) }
                2 -> { GLES30.glEnable(GLES30.GL_CULL_FACE); GLES30.glCullFace(GLES30.GL_FRONT_AND_BACK) }
                else -> GLES30.glDisable(GLES30.GL_CULL_FACE)
            }
            GLES30.glDepthMask(mat.depthWrite)
        }
    }

    private fun wrap(v: Int) = when (v) {
        0, 1 -> GLES30.GL_CLAMP_TO_EDGE
        3 -> GLES30.GL_MIRRORED_REPEAT
        else -> GLES30.GL_REPEAT
    }

    private fun blendFunc(v: Int) = when (v) {
        0 -> GLES30.GL_ZERO
        1 -> GLES30.GL_ONE
        2 -> GLES30.GL_SRC_COLOR
        3 -> GLES30.GL_ONE_MINUS_SRC_COLOR
        4 -> GLES30.GL_DST_COLOR
        5 -> GLES30.GL_ONE_MINUS_DST_COLOR
        6 -> GLES30.GL_SRC_ALPHA
        7 -> GLES30.GL_ONE_MINUS_SRC_ALPHA
        8 -> GLES30.GL_DST_ALPHA
        9 -> GLES30.GL_ONE_MINUS_DST_ALPHA
        10 -> GLES30.GL_CONSTANT_COLOR
        11 -> GLES30.GL_ONE_MINUS_CONSTANT_COLOR
        12 -> GLES30.GL_CONSTANT_ALPHA
        13 -> GLES30.GL_ONE_MINUS_CONSTANT_ALPHA
        14 -> GLES30.GL_SRC_ALPHA_SATURATE
        else -> GLES30.GL_ONE
    }

    private fun depthFunc(v: Int) = when (v) {
        0 -> GLES30.GL_NEVER
        1 -> GLES30.GL_ALWAYS
        2 -> GLES30.GL_EQUAL
        3 -> GLES30.GL_NOTEQUAL
        // LESS는 LEQUAL로: 같은 깊이에 겹쳐 그리는 판(후광 위 글자)이 사라지지 않게
        4 -> GLES30.GL_LEQUAL
        5 -> GLES30.GL_LEQUAL
        6 -> GLES30.GL_GREATER
        7 -> GLES30.GL_GEQUAL
        else -> GLES30.GL_LEQUAL
    }

    private fun blendEq(v: Int) = when (v) {
        1 -> GLES30.GL_FUNC_SUBTRACT
        2 -> GLES30.GL_FUNC_REVERSE_SUBTRACT
        3 -> GLES30.GL_MIN
        4 -> GLES30.GL_MAX
        else -> GLES30.GL_FUNC_ADD
    }

    private fun link(vs: String, fs: String): Int {
        fun compile(type: Int, src: String): Int {
            val s = GLES30.glCreateShader(type)
            GLES30.glShaderSource(s, src)
            GLES30.glCompileShader(s)
            val ok = IntArray(1)
            GLES30.glGetShaderiv(s, GLES30.GL_COMPILE_STATUS, ok, 0)
            if (ok[0] == 0) {
                val log = GLES30.glGetShaderInfoLog(s)
                GLES30.glDeleteShader(s)
                throw IllegalStateException("shader: $log\n$src")
            }
            return s
        }
        val v = compile(GLES30.GL_VERTEX_SHADER, vs)
        val f = compile(GLES30.GL_FRAGMENT_SHADER, fs)
        val p = GLES30.glCreateProgram()
        GLES30.glAttachShader(p, v)
        GLES30.glAttachShader(p, f)
        GLES30.glLinkProgram(p)
        GLES30.glDeleteShader(v)
        GLES30.glDeleteShader(f)
        val ok = IntArray(1)
        GLES30.glGetProgramiv(p, GLES30.GL_LINK_STATUS, ok, 0)
        if (ok[0] == 0) throw IllegalStateException("link: " + GLES30.glGetProgramInfoLog(p))
        return p
    }

    companion object {
        private const val BG_VS = """#version 300 es
uniform vec2 u_scale;
out vec2 v_uv;
void main() {
    vec2 p = vec2(gl_VertexID == 1 ? 3.0 : -1.0, gl_VertexID == 2 ? 3.0 : -1.0);
    // 그림은 윗줄부터 올라가므로 v를 뒤집는다
    v_uv = vec2(0.5 + p.x * 0.5 * u_scale.x, 0.5 - p.y * 0.5 * u_scale.y);
    gl_Position = vec4(p, 0.0, 1.0);
}
"""
        private const val BG_FS = """#version 300 es
precision mediump float;
uniform sampler2D u_tex;
in vec2 v_uv;
out vec4 o_color;
void main() { o_color = vec4(texture(u_tex, v_uv).rgb, 1.0); }
"""
        /** 배너 애니메이션은 60fps 기준 프레임 */
        private const val FPS = 60f
        private val IDENTITY = FloatArray(16).also { Matrix.setIdentityM(it, 0) }
    }
}
