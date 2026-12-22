package dev.rankedgym

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import org.json.JSONArray
import org.json.JSONObject

/** Loader for one pinned quantized GLB and two optional sidecars. No external files or server. */
internal object RigRenderAssets18 {
    const val SOURCE_SHA = "9744d3dffced835961104447d23a781ad469588289ce322d84d000e0d498326c"
    const val SOURCE_SIZE = 14_314_536
    const val VERTICES = 486_005
    const val MESHES = 634
    private const val OFFSET_JSON = 20
    private const val CHUNK_BIN = 0x004e4942
    private const val MAGIC = 0x46546c67
    private const val CHUNK_JSON = 0x4e4f534a

    data class Mesh(
        val name: String, val pos: Int, val normal: Int, val color: Int, val indices: Int,
        val count: Int, val vertices: Int, val group: Muscle?, val bone: Boolean,
        val center: RigVector18,
    )
    data class Model(val geometry: ByteBuffer, val meshes: List<Mesh>)
    data class Binding(val rig: Rig18, val weights: ByteBuffer, val meshOffsets: List<Int>, val sha256: String)
    data class SimplifiedMesh(val offset: Int, val count: Int)
    data class Simplified(val geometry: ByteBuffer, val mesh: Map<String, SimplifiedMesh>)

    private fun hash(data: ByteArray) =
        MessageDigest.getInstance("SHA-256").digest(data).joinToString("") { (it.toInt() and 255).toString(16).padStart(2, '0') }

    private fun direct(data: ByteArray, from: Int = 0): ByteBuffer =
        ByteBuffer.allocateDirect(data.size - from).order(ByteOrder.LITTLE_ENDIAN).apply {
            put(data, from, data.size - from)
            flip()
        }

    fun base(file: ByteArray): Model {
        require(file.size == SOURCE_SIZE && hash(file) == SOURCE_SHA) { "Unexpected original model" }
        val src = ByteBuffer.wrap(file).order(ByteOrder.LITTLE_ENDIAN)
        require(src.getInt(0) == MAGIC && src.getInt(4) == 2 && src.getInt(8) == file.size)
        val size = src.getInt(12)
        require(size > 0 && size % 4 == 0 && size <= file.size - 28 && src.getInt(16) == CHUNK_JSON)
        val binary = OFFSET_JSON + size + 8
        val binSize = file.size - binary
        require(src.getInt(binary - 8) == binSize && src.getInt(binary - 4) == CHUNK_BIN)
        val doc = JSONObject(String(file, OFFSET_JSON, size, Charsets.UTF_8))
        val nodes = doc.getJSONArray("nodes")
        val views = doc.getJSONArray("bufferViews")
        val access = doc.getJSONArray("accessors")
        val meshes = doc.getJSONArray("meshes")
        fun offset(a: Int, stride: Int): Int {
            val accessor = access.getJSONObject(a)
            val view = views.getJSONObject(accessor.getInt("bufferView"))
            val from = view.getInt("byteOffset") + accessor.optInt("byteOffset")
            val count = accessor.getInt("count")
            require(view.optInt("byteStride", stride) == stride && count > 0 &&
                from >= 0 && from.toLong() + count.toLong() * stride <= binSize)
            return from
        }
        val data = buildList {
            for (i in 0 until nodes.length()) {
                val n = nodes.getJSONObject(i)
                if (!n.has("mesh")) continue
                val p = meshes.getJSONObject(n.getInt("mesh")).getJSONArray("primitives").getJSONObject(0)
                val attr = p.getJSONObject("attributes")
                val a = attr.getInt("POSITION")
                val idx = p.getInt("indices")
                val pos = access.getJSONObject(a)
                val bone = n.getJSONObject("extras").getString("layer") == "skeleton"
                val name = n.getString("name")
                fun mid(j: Int) =
                    ((pos.getJSONArray("min").getDouble(j) + pos.getJSONArray("max").getDouble(j)) / 2).toFloat()
                val count = access.getJSONObject(idx).getInt("count")
                require(count % 3 == 0)
                add(Mesh(name, offset(a, 8), offset(attr.getInt("NORMAL"), 4),
                    offset(attr.getInt("COLOR_0"), 4), offset(idx, 2), count, pos.getInt("count"),
                    if (bone) null else BodyTaxonomy15.objectForMesh(name)?.group, bone,
                    RigVector18(mid(0), mid(1), mid(2))))
            }
        }
        require(data.size == MESHES && data.map { it.name }.toSet().size == MESHES && data.sumOf { it.vertices } == VERTICES)
        return Model(direct(file, binary), data)
    }

    fun binding(json: String, payload: ByteArray, meshes: List<Mesh>): Binding {
        val m = JSONObject(json)
        require(m.getString("id") == "ecorche-ranked-rig-v1" && m.getInt("version") == 1 &&
            m.getString("sourceSha256") == SOURCE_SHA && m.getInt("bytesPerVertex") == 4 &&
            payload.size == VERTICES * 4 && hash(payload) == m.getString("weightsSha256"))
        val j = m.getJSONArray("joints")
        require(j.length() == Rig18.JOINT_COUNT)
        val skeleton = Rig18(j.objects().mapIndexed { index, it ->
            require(it.getInt("index") == index)
            val p = it.getJSONArray("pivot")
            require(p.length() == 3)
            RigJoint18(it.getString("id"), it.getInt("parent"), p.getDouble(0).toFloat(),
                p.getDouble(1).toFloat(), p.getDouble(2).toFloat())
        })
        val rows = m.getJSONArray("meshVertexWeights").objects()
        require(rows.size == meshes.size)
        var cursor = 0
        val offsets = rows.zip(meshes).map { (row, mesh) ->
            require(row.getString("name") == mesh.name && row.getInt("offset") == cursor &&
                row.getInt("vertices") == mesh.vertices)
            cursor.also { cursor += 4 * mesh.vertices }
        }
        require(cursor == payload.size)
        for (i in payload.indices step 4) {
            val a = payload[i].toInt() and 255
            val b = payload[i + 1].toInt() and 255
            val x = payload[i + 2].toInt() and 255
            val y = payload[i + 3].toInt() and 255
            require(a < Rig18.JOINT_COUNT && b < Rig18.JOINT_COUNT && x + y == 255)
        }
        return Binding(skeleton, direct(payload), offsets, m.getString("weightsSha256"))
    }

    /** Far detail only. Every index references its original mesh's vertex stream and weights. */
    fun simplified(json: String, payload: ByteArray, meshes: List<Mesh>, weightsSha: String? = null): Simplified {
        val m = JSONObject(json)
        require(m.getString("id") == "ecorche-lod18-v1" && m.getInt("version") == 1 &&
            m.getString("sourceSha256") == SOURCE_SHA && hash(payload) == m.getString("sha256") &&
            payload.size % 2 == 0 && (weightsSha == null || m.getString("sourceWeightsSha256") == weightsSha))
        val base = meshes.associateBy { it.name }
        var cursor = 0
        val data = ByteBuffer.wrap(payload).order(ByteOrder.LITTLE_ENDIAN)
        val rows = m.getJSONArray("meshes").objects()
        val result = linkedMapOf<String, SimplifiedMesh>()
        for (row in rows) {
            val name = row.getString("name")
            val mesh = requireNotNull(base[name])
            val count = row.getInt("count")
            require(name !in result && row.getInt("offset") == cursor && count in 3 until mesh.count &&
                count % 3 == 0 && cursor.toLong() + 2L * count <= payload.size)
            result[name] = SimplifiedMesh(cursor, count)
            repeat(count) { require((data.getShort(cursor).toInt() and 65535) < mesh.vertices); cursor += 2 }
        }
        require(cursor == payload.size)
        return Simplified(direct(payload), result)
    }

    private fun JSONArray.objects() = (0 until length()).map { getJSONObject(it) }
}