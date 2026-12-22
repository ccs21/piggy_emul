package com.piggyemul.n3ds.banner

/** bbox는 월드 좌표. 애니메이션이 있으면 한 바퀴 동안 움직이는 범위를 모두 포함한다. */
class BModel(
    val meshes: List<BMesh>, val materials: List<BMaterial>, val textures: Map<String, BTexture>,
    val bones: List<BBone>, val anim: BSkelAnim?, val bboxMin: FloatArray, val bboxMax: FloatArray,
    /** 텍스처가 흐르는 애니메이션. 없으면 null */
    val matAnim: BMatAnim?
)

/**
 * uv는 파일 값 그대로라 v=0이 그림의 아래쪽이다. BTexture는 윗줄부터 담기므로
 * uvTransform을 적용한 다음 (u, 1 - v)로 읽어야 한다.
 * skinning: 0 없음(fixedBone의 월드), 1 정점마다 뼈 하나(월드만), 2 여러 뼈(월드 x invWorld)
 */
class BMesh(
    val material: Int, val priority: Int, val pos: FloatArray, val normal: FloatArray?, val color: FloatArray?,
    val uv: Array<FloatArray?>, val boneIdx: ByteArray?, val boneW: FloatArray?, val skinning: Int,
    val indices: ShortArray, val fixedBone: Int
)

class BMaterial(
    val name: String, val tex: Array<String?>, val wrapU: IntArray, val wrapV: IntArray, val linear: BooleanArray,
    val uvTransform: Array<FloatArray>, val colors: FloatArray, val tev: IntArray, val bufferColor: FloatArray,
    val alphaTest: IntArray,
    /** [방식, srcRGB, dstRGB, srcA, dstA, eqRGB, eqA]. 방식 0 끔, 1·2 섞기, 3 논리 연산. 나머지는 PICA 값 */
    val blend: IntArray,
    val depthTest: Boolean, val depthWrite: Boolean,
    /** 0 앞면 버림, 1 뒷면 버림, 2 모두 버림, 3 버리지 않음. 앞면은 반시계 방향(GL 기본) */
    val cull: Int,
    /** 유닛별 uv 번호 */
    val uvSource: IntArray,
    /** 유닛별 0 uv, 1 큐브 반사, 2 구 반사(1·2는 시점 공간 법선으로 uv를 만든다), 3 투영 */
    val uvMapping: IntArray,
    val blendColor: FloatArray,
    /** 0 never 1 always 2 == 3 != 4 < 5 <= 6 > 7 >= */
    val depthFunc: Int,
    /** 0 불투명, 1 반투명, 2 빼기, 3 더하기. 이 순서로, 같으면 priority 순서로 그린다. */
    val layer: Int,
    /** 조명을 쓰는 재질인지 */
    val fragLight: Boolean
)

class BTexture(val w: Int, val h: Int, val rgba: ByteArray)

/** invWorld는 4x4 열 우선. billboard는 0이면 없음, 그 밖에는 늘 카메라를 보는 뼈다. */
class BBone(
    val name: String, val parent: Int, val s: FloatArray, val r: FloatArray, val t: FloatArray,
    val invWorld: FloatArray, val billboard: Int
)

abstract class BSkelAnim(val frames: Float, val loop: Boolean) {
    /** 뼈별 월드 행렬 4x4 열 우선 */
    abstract fun pose(frame: Float, bones: List<BBone>): Array<FloatArray>
}
