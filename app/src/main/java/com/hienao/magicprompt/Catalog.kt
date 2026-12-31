package com.hienao.magicprompt

import android.content.Context
import android.graphics.BitmapFactory
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

private val slot = Regex("""\{\{([^{}|]+)\|([^{}|]+)\}\}""")
fun variables(raw: String) = slot.findAll(raw).associate { it.groupValues[1] to it.groupValues[2] }
fun render(raw: String, values: Map<String, String>) =
    slot.replace(raw) { values[it.groupValues[1]]?.takeIf(String::isNotBlank) ?: it.groupValues[2] }

data class Template(val id: String, val title: String, val category: String, val note: String,
                    val prompt: String, val ref: Boolean, val ratio: Float, val credit: String,
                    val source: String, val hash: String) {
    val fields = variables(prompt)
    fun picture(context: Context): Any = if (hash.isEmpty()) "file:///android_asset/art/$id.webp"
        else File(context.filesDir, "$hash.webp")
}

fun JSONArray.objects() = List(length()) { getJSONObject(it) }
data class Catalog(val version: Int, val items: List<Template>) {
    companion object {
        fun read(doc: JSONObject): Catalog {
            val rows = doc.getJSONArray("items").objects().map { o ->
                Template(o.getString("id"), o.getString("title"), o.getString("category"),
                    o.getString("note"), o.getString("prompt"), o.getBoolean("ref"),
                    o.getDouble("ratio").toFloat(), o.getString("credit"), o.getString("source"),
                    o.optString("hash")).also {
                    require(it.id.matches(Regex("[a-z0-9_-]{1,64}")) && it.title.isNotBlank() &&
                        it.ratio in 0.25f..4f && allowed(it.prompt) && it.fields.size <= 20 &&
                        it.source.startsWith("https://") && it.credit.isNotBlank() &&
                        (it.hash.isEmpty() || it.hash.matches(Regex("[a-f0-9]{64}"))))
                }
            }
            require(rows.isNotEmpty() && rows.size == rows.distinctBy { it.id }.size)
            return Catalog(doc.getInt("version"), rows)
        }
    }
}

fun patch(doc: JSONObject, delta: JSONObject): JSONObject {
    require(delta.getInt("from") == doc.getInt("version"))
    val index = doc.getJSONArray("items").objects().associateBy { it.getString("id") }.toMutableMap()
    val remove = delta.getJSONArray("remove")
    repeat(remove.length()) { index.remove(remove.getString(it)) }
    val changes = delta.getJSONArray("upsert").objects()
    require(changes.size <= 50)
    changes.forEach { require(it.getString("hash").isNotEmpty()); index[it.getString("id")] = it }
    return JSONObject().put("version", doc.getInt("version") + 1)
        .put("items", JSONArray(index.values.toList()))
}

fun imageType(bytes: ByteArray): String {
    val info = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, info)
    if (info.outWidth !in 1..8192 || info.outHeight !in 1..8192 ||
        info.outWidth.toLong() * info.outHeight > 32_000_000 ||
        info.outMimeType !in setOf("image/png", "image/webp", "image/jpeg"))
        throw Problem("请使用有效的 PNG、JPEG 或 WebP 图片（不超过 12 MB 和 3200 万像素）")
    return info.outMimeType
}

fun File.atomic(text: String) {
    val tmp = File(parentFile, "$name.tmp")
    tmp.writeText(text)
    check(tmp.renameTo(this))
}

class Library(private val app: Context) {
    private val current = File(app.filesDir, "library.json")
    private val root = "https://raw.githubusercontent.com/hienao/MagicPrompt/main/content"
    private fun seed() = JSONObject(app.assets.open("catalog.json").bufferedReader().use { it.readText() })
    private fun document(): JSONObject {
        val initial = seed()
        return runCatching {
            JSONObject(current.readText()).takeIf { it.getInt("version") > initial.getInt("version") }
                ?.also { Catalog.read(it) }
        }.getOrNull() ?: initial
    }
    fun load() = Catalog.read(document())

    fun update(): Catalog {
        fun read(name: String) = JSONObject(Remote.download("$root/$name.json", 1024 * 1024)
            .toString(Charsets.UTF_8))
        val doc = document()
        val version = doc.getInt("version")
        val latest = read("index").getInt("version")
        if (latest <= version) return Catalog.read(doc)
        require(latest - version <= 100)
        val final = (version + 1..latest).fold(doc) { acc, n -> patch(acc, read("v$n")) }
        val catalog = Catalog.read(final)
        catalog.items.filter { it.hash.isNotBlank() }.forEach { item ->
            val destination = item.picture(app) as File
            if (!destination.exists()) {
                val bytes = Remote.download("$root/art/${item.hash}.webp", 1024 * 1024)
                val hash = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
                require(hash == item.hash && imageType(bytes) == "image/webp")
                val tmp = File(app.filesDir, "incoming")
                tmp.writeBytes(bytes)
                check(tmp.renameTo(destination))
            }
        }
        current.atomic(final.toString())
        return catalog
    }
}
