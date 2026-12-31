package com.hienao.magicprompt

import okhttp3.*
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.InetAddress
import java.net.Proxy
import java.util.Base64
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

val models = listOf("gpt-image-2.6-flare", "gpt-image-2.6-sunburst", "gpt-image-2.5-sunburst")
const val official = "https://api.openai.com/v1"
const val repo = "https://github.com/hienao/MagicPrompt"
private const val MB = 1024 * 1024
const val imageLimit = 12 * MB

data class Options(
    val model: String = models.first(),
    val size: String = "1024x1536",
    val quality: String = "medium",
    val format: String = "png",
    val count: Int = 1
) {
    fun json(): JSONObject = JSONObject().put("model", model).put("size", size)
        .put("quality", quality).put("output_format", format).put("n", count)

    companion object {
        fun read(o: JSONObject) = Options(o.getString("model"), o.getString("size"),
            o.getString("quality"), o.getString("output_format"), o.getInt("n"))
    }
}

class Problem(val hint: String) : Exception()
fun Throwable.hint() = when (this) {
    is Problem -> hint
    is java.io.InterruptedIOException -> "请求超时，结果未知。请先核对用量"
    is javax.net.ssl.SSLException -> "无法验证 HTTPS 证书"
    else -> "操作未完成，请检查网络、文件和可用空间"
}

fun endpoint(input: String): String {
    val url = input.trim().toHttpUrl()
    require(url.isHttps && url.username.isEmpty() && url.password.isEmpty() &&
        url.query == null && url.fragment == null && '\\' !in input)
    return if (url.encodedPath == "/") "${url}v1" else url.toString().trimEnd('/')
}

fun InputStream.limited(limit: Int): ByteArray {
    val out = ByteArrayOutputStream()
    val buffer = ByteArray(16384)
    while (true) {
        val n = read(buffer)
        if (n < 0) break
        if (out.size() + n > limit) throw Problem("文件或响应过大，请减少数量或尺寸")
        out.write(buffer, 0, n)
    }
    return out.toByteArray()
}

fun InetAddress.isPublicAddress(): Boolean {
    if (isAnyLocalAddress || isLoopbackAddress || isSiteLocalAddress || isLinkLocalAddress ||
        isMulticastAddress) return false
    val a = address.map { it.toInt() and 255 }
    return if (a.size == 4) a[0] != 0 && !(a[0] == 100 && a[1] in 64..127) &&
        !(a[0] == 198 && a[1] in 18..19) && a[0] < 224
    else a[0] in 32..63 && !(a[0] == 32 && a[1] == 2)
}

fun safeDownload(link: String): HttpUrl {
    val url = link.toHttpUrl()
    require(url.isHttps && url.username.isEmpty() && url.password.isEmpty() && url.port == 443)
    return url
}

private fun client() = OkHttpClient.Builder()
    .followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false)
    .connectTimeout(15, TimeUnit.SECONDS).readTimeout(180, TimeUnit.SECONDS)
    .writeTimeout(45, TimeUnit.SECONDS).callTimeout(210, TimeUnit.SECONDS)
    // Reject follow-up POSTs, including a 503 with Retry-After: 0.
    .addNetworkInterceptor { chain ->
        val req = chain.request()
        if (req.tag(AtomicBoolean::class.java)?.getAndSet(true) == true)
            throw java.io.IOException("Repeated request")
        chain.proceed(req)
    }.build()

object Remote {
    val api by lazy { client() }
    private val assets by lazy {
        client().newBuilder().proxy(Proxy.NO_PROXY)
            .dns(object : Dns {
                override fun lookup(hostname: String) =
                    Dns.SYSTEM.lookup(hostname).also { list ->
                        if (!list.all { it.isPublicAddress() }) throw java.net.UnknownHostException()
                    }
            }).addNetworkInterceptor { chain ->
                if (chain.connection()?.route()?.socketAddress?.address?.isPublicAddress() != true)
                    throw java.io.IOException("Unsafe destination")
                chain.proceed(chain.request())
            }.callTimeout(40, TimeUnit.SECONDS).build()
    }
    fun download(link: String, max: Int = imageLimit): ByteArray =
        fetch(assets, Request.Builder().url(safeDownload(link)).build(), max)
}

private fun fetch(http: OkHttpClient, request: Request, max: Int) =
    http.newCall(request).execute().use { res ->
        if (!res.isSuccessful) throw Problem(when(res.code) {
            in 300..399 -> "已拒绝重定向，请直接填写最终地址"
            401, 403 -> "未授权，请检查密钥和模型权限"
            404 -> "找不到接口或模型，请核对 Base URL 和模型 ID"
            429 -> "请求过多或余额不足，请检查用量"
            400, 422 -> "请求被拒绝，请核对参数、参考图和内容规范"
            413 -> "上传文件太大"
            else -> "服务返回 HTTP ${res.code}，请稍后检查"
        })
        res.body.byteStream().limited(max)
    }

data class Upload(val bytes: ByteArray, val type: String)

class Images(
    address: String, private val token: String,
    private val http: OkHttpClient = Remote.api,
    private val download: (String) -> ByteArray = { Remote.download(it) }
) {
    val base = endpoint(address)
    private fun request(path: String, body: RequestBody? = null): JSONObject {
        val req = Request.Builder().url("$base/$path").header("Authorization", "Bearer $token")
            .apply { if (body != null) post(body).tag(AtomicBoolean::class.java, AtomicBoolean()) }.build()
        val raw = fetch(http, req, if (body == null) MB else 18 * MB)
        return try { JSONObject(raw.toString(Charsets.UTF_8)) }
        catch (_: Exception) { throw Problem("服务响应格式不兼容") }
    }

    fun test(model: String): String {
        val data = request("models").optJSONArray("data") ?: throw Problem("不支持模型列表")
        return if ((0 until data.length()).any { data.optJSONObject(it)?.optString("id") == model })
            "已连接，列表包含所选模型" else "已连接，列表中没有该模型，请核对权限"
    }

    fun generate(prompt: String, options: Options, input: Upload?, save: (ByteArray) -> Unit) {
        if (!allowed(prompt)) throw Problem("请修改提示词，避免不安全或侵权内容")
        val fields = options.json().put("prompt", prompt)
        val result = if (input == null) {
            request("images/generations", fields.toString().toRequestBody("application/json".toMediaType()))
        } else {
            val form = MultipartBody.Builder().setType(MultipartBody.FORM)
            fields.keys().forEach { form.addFormDataPart(it, fields.get(it).toString()) }
            form.addFormDataPart("image", "reference." + input.type.substringAfter('/'),
                input.bytes.toRequestBody(input.type.toMediaType()))
            request("images/edits", form.build())
        }
        val data = result.optJSONArray("data")
        if (data == null || data.length() !in 1..options.count) throw Problem("未返回有效图片，请核对用量")
        for (i in 0 until data.length()) {
            val item = data.getJSONObject(i)
            val encoded = item.optString("b64_json")
            val bytes = try {
                if (encoded.isNotBlank() && encoded != "null") Base64.getDecoder().decode(encoded)
                else download(safeDownload(item.getString("url")).toString())
            } catch (_: Exception) { throw Problem("无法安全读取返回图片，请核对用量") }
            if (bytes.isEmpty() || bytes.size > imageLimit) throw Problem("图片为空或过大")
            save(bytes)
        }
        if (data.length() < options.count) throw Problem("仅返回部分图片，请核对用量")
    }
}

private val risky = Regex("色情|裸照|裸体|露点|性侵|脱衣|偷拍|虐杀|血腥肢解|伪造证件|未成年.*性暗示|深度伪造|porn|nude|naked|undress|deepfake|gore|nsfw|csam|sexualiz|fakeid")
fun allowed(text: String) = text.isNotBlank() && text.length <= 16000 &&
    !risky.containsMatchIn(java.text.Normalizer.normalize(text, java.text.Normalizer.Form.NFKC)
        .lowercase().filter { it.isLetterOrDigit() })
