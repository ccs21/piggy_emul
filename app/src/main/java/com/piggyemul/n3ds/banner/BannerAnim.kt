package com.piggyemul.n3ds.banner

import kotlin.math.cos
import kotlin.math.sin

/** 값 하나의 시간 곡선. mode 0 계단, 1 직선, 2 에르미트 */
class BCurve(private val mode: Int, private val time: FloatArray, private val value: FloatArray,
             private val slopeIn: FloatArray, private val slopeOut: FloatArray) {
    val lastFrame: Float get() = time.last()

    fun at(f: Float): Float {
        val n = time.size
        if (f <= time[0]) return value[0]
        if (f >= time[n - 1]) return value[n - 1]
        var a = 0
        var b = n - 1
        while (b - a > 1) { val m = (a + b) ushr 1; if (time[m] <= f) a = m else b = m }
        val d = time[b] - time[a]
        if (mode == 0 || d <= 0f) return value[a]
        val u = (f - time[a]) / d
        if (mode == 1) return value[a] + (value[b] - value[a]) * u
        val u2 = u * u
        val u3 = u2 * u
        return (2 * u3 - 3 * u2 + 1) * value[a] + (u3 - 2 * u2 + u) * d * slopeOut[a] +
            (3 * u2 - 2 * u3) * value[b] + (u3 - u2) * d * slopeIn[b]
    }
}

/** tracks: 뼈 이름 → 곡선 9개(크기 xyz, 회전 xyz, 이동 xyz). 없는 항목은 null이고 뼈의 기본값을 쓴다. */
class BannerAnim(frames: Float, loop: Boolean, val tracks: Map<String, Array<BCurve?>>) : BSkelAnim(frames, loop) {
    /** 뼈별 월드 행렬(4x4 열 우선). bones는 부모가 자식보다 앞에 있어야 한다(Cgfx.parse가 보장). */
    override fun pose(frame: Float, bones: List<BBone>): Array<FloatArray> {
        val f = when {
            frames <= 0f -> 0f
            loop -> ((frame % frames) + frames) % frames
            else -> frame.coerceIn(0f, frames)
        }
        val v = FloatArray(9)
        return BannerMath.chain(bones) { b ->
            val tr = tracks[b.name]
            for (i in 0 until 9) v[i] = tr?.get(i)?.at(f) ?: when (i / 3) { 0 -> b.s[i]; 1 -> b.r[i - 3]; else -> b.t[i - 6] }
            v
        }
    }
}

class BUvTrack(val material: Int, val unit: Int, val scaleU: Float, val scaleV: Float, val baseU: Float, val baseV: Float,
               val u: BCurve?, val v: BCurve?)

/** 재질의 텍스처 이동 애니메이션 */
class BMatAnim(val frames: Float, val loop: Boolean, val tracks: List<BUvTrack>) {
    /** 그 재질·유닛에 움직임이 있으면 새 4x4 행렬, 없으면 base를 그대로 돌려준다. base는 BMaterial.uvTransform[unit] */
    fun uvTransform(material: Int, unit: Int, frame: Float, base: FloatArray): FloatArray {
        val t = tracks.firstOrNull { it.material == material && it.unit == unit } ?: return base
        val f = if (frames <= 0f) 0f else if (loop) ((frame % frames) + frames) % frames else frame.coerceIn(0f, frames)
        val m = base.copyOf()
        t.u?.let { m[12] -= t.scaleU * (it.at(f) - t.baseU) }
        t.v?.let { m[13] -= t.scaleV * (it.at(f) - t.baseV) }
        return m
    }
}

object BannerMath {
    /** 애니메이션이 없을 때의 기본 자세 */
    fun restPose(bones: List<BBone>): Array<FloatArray> = chain(bones) { b -> b.s + b.r + b.t }

    fun chain(bones: List<BBone>, srt: (BBone) -> FloatArray): Array<FloatArray> {
        val out = ArrayList<FloatArray>(bones.size)
        for (b in bones) {
            val m = local(srt(b))
            out.add(if (b.parent in out.indices) mul(out[b.parent], m) else m)
        }
        return out.toTypedArray()
    }

    /** T · Rz · Ry · Rx · S */
    fun local(v: FloatArray): FloatArray {
        val cx = cos(v[3]); val sx = sin(v[3])
        val cy = cos(v[4]); val sy = sin(v[4])
        val cz = cos(v[5]); val sz = sin(v[5])
        return floatArrayOf(
            cz * cy * v[0], sz * cy * v[0], -sy * v[0], 0f,
            (cz * sy * sx - sz * cx) * v[1], (sz * sy * sx + cz * cx) * v[1], cy * sx * v[1], 0f,
            (cz * sy * cx + sz * sx) * v[2], (sz * sy * cx - cz * sx) * v[2], cy * cx * v[2], 0f,
            v[6], v[7], v[8], 1f
        )
    }

    fun mul(a: FloatArray, b: FloatArray): FloatArray {
        val o = FloatArray(16)
        for (c in 0 until 4) for (r in 0 until 4) {
            var x = 0f
            for (k in 0 until 4) x += a[k * 4 + r] * b[c * 4 + k]
            o[c * 4 + r] = x
        }
        return o
    }
}
