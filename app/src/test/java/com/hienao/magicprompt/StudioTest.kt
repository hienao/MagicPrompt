package com.hienao.magicprompt

import okhttp3.*
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.net.InetAddress
import java.net.SocketTimeoutException

class StudioTest {
    private val assets = File("src/main/assets")
    private fun seed() = JSONObject(File(assets, "catalog.json").readText())
    private val requests = mutableListOf<Request>()
    private fun mock(payload: String, status: Int = 200) = OkHttpClient.Builder().addInterceptor {
        requests += it.request()
        Response.Builder().request(it.request()).protocol(Protocol.HTTP_1_1)
            .message("stub").code(status).body(payload.toResponseBody()).build()
    }.build()
    private fun Request.content() = Buffer().also { body!!.writeTo(it) }.readUtf8()

    @Test fun variablesAreLiteral() {
        val raw = "{{主题|茶}}，{{主题|茶}}，{{色|红}}"
        assertEquals(2, variables(raw).size)
        assertEquals("$1，$1，红", render(raw, mapOf("主题" to "$1", "色" to " ")))
        assertEquals("{{x}}", render("{{x}}", emptyMap()))
    }

    @Test fun completeOfflineCatalog() {
        val catalog = Catalog.read(seed())
        assertEquals(300, catalog.items.size)
        assertEquals(12, catalog.items.map { it.category }.distinct().size)
        assertEquals(300, catalog.items.map { it.title }.distinct().size)
        assertEquals(300, catalog.items.map { it.prompt }.distinct().size)
        assertEquals(300, File(assets, "art").listFiles()!!.size)
        assertTrue(catalog.items.count { it.fields.isNotEmpty() } >= 50)
        assertTrue(catalog.items.any { it.ref })
        for (item in catalog.items) {
            if (item.id.startsWith("cm")) {
                assertTrue(item.credit.contains("CC0"))
                assertTrue(item.source.startsWith("https://clevelandart.org/art/"))
            } else assertEquals(repo, item.source)
            assertFalse(render(item.prompt, emptyMap()).contains("{{"))
            val file = File(assets, "art/${item.id}.webp")
            assertTrue(file.length() > 500)
            assertEquals("WEBP", file.readBytes().copyOfRange(8, 12).decodeToString())
        }
    }

    @Test fun deltaRequiresExactVersionAndValidPaths() {
        val doc = seed()
        val patch = JSONObject("""{"from":1,"remove":["mp1"],"upsert":[]}""")
        val new = patch(doc, patch)
        assertEquals(299, Catalog.read(new).items.size)
        assertThrows(IllegalArgumentException::class.java) { patch(new, patch) }
        val change = JSONObject(doc.getJSONArray("items").getJSONObject(0).toString())
            .put("id", "../bad").put("hash", "a".repeat(64))
        patch.put("upsert", JSONArray().put(change))
        assertThrows(IllegalArgumentException::class.java) { Catalog.read(patch(doc, patch)) }
        change.put("id","a2")
        assertEquals(300, Catalog.read(patch(doc, patch)).items.size)
    }

    @Test fun noImplicitCredentialTransfer() {
        val c = Connection(official, secured = true)
        assertEquals("value", credentialFor(c, "$official/", "") { "value" })
        for (url in listOf("https://example.org", "$official/proxy", "https://api.openai.com:444/v1")) {
            assertEquals("", credentialFor(c, url, "") { error("read old key") })
        }
        listOf("http://example.org", "https://name@example.org", "https://example.org?a", "https://example.org#x")
            .forEach { assertThrows(IllegalArgumentException::class.java) { endpoint(it) } }
        assertFalse(Remote.api.retryOnConnectionFailure)
        assertFalse(Remote.api.followRedirects)
        assertFalse(Remote.api.followSslRedirects)
    }

    @Test fun modelsProbeDoesNotGenerate() {
        val m = Options().model
        val api = Images("https://example.org", "dummy", mock("""{"data":[{"id":"$m"}]}"""))
        assertTrue(api.test(m).contains("包含"))
        assertEquals("GET", requests.single().method)
        assertEquals("/v1/models", requests.single().url.encodedPath)
        assertNull(requests.single().body)
    }

    @Test fun jsonGenerationAndBase64() {
        val options = Options("custom", "auto", "low", "jpeg", 1)
        val api = Images(official, "dummy", mock("""{"data":[{"b64_json":"YWJj"}]}"""))
        api.generate("风景", options, null) { assertEquals("abc", it.decodeToString()) }
        val request = requests.single()
        assertEquals("/v1/images/generations", request.url.encodedPath)
        assertEquals("Bearer dummy", request.header("Authorization"))
        assertEquals(options, Options.read(JSONObject(request.content())))
        assertFalse(request.content().contains("dummy"))
    }

    @Test fun multipartAndIsolatedDownload() {
        var downloaded = ""
        val api = Images("https://example.org/proxy", "dummy",
            mock("""{"data":[{"url":"https://cdn.example.org/a?sig=1"}]}""")) {
            downloaded = it; byteArrayOf(1)
        }
        api.generate("图案", Options(), Upload(byteArrayOf(2), "image/png")) {}
        val req = requests.single()
        assertEquals("/proxy/images/edits", req.url.encodedPath)
        assertTrue(req.content().contains("name=\"image\""))
        assertTrue(req.content().contains("reference.png"))
        assertEquals("https://cdn.example.org/a?sig=1", downloaded)
    }

    @Test fun rejectsUnsafeAndLocalResults() {
        listOf("http://example.org", "file:///etc/passwd", "https://u@cdn.org", "https://cdn.org:80")
            .forEach { assertThrows(IllegalArgumentException::class.java) { safeDownload(it) } }
        listOf("::1", "127.0.0.1", "10.0.0.1", "100.64.1.1", "169.254.169.254", "fd00::1")
            .forEach { assertFalse(InetAddress.getByName(it).isPublicAddress()) }
        assertTrue(InetAddress.getByName("8.8.8.8").isPublicAddress())
        assertThrows(Problem::class.java) { byteArrayOf(1,2).inputStream().limited(1) }
    }

    @Test fun errorsHideServerText() {
        for (code in listOf(200,302,400,401,403,404,429,500,503)) {
            val api = Images(official, "dummy", mock("private server details", code))
            val err = assertThrows(Problem::class.java) { api.generate("山", Options(), null) {} }
            assertFalse(err.hint.contains("private"))
        }
        assertEquals(9, requests.size)
        assertTrue(SocketTimeoutException().hint().contains("超时"))
    }

    @Test fun safetyBeforeRequest() {
        val api = Images(official, "dummy", mock("{}"))
        listOf("", "脱 衣", "deep-fake", "ＰＯＲＮ").forEach {
            assertThrows(Problem::class.java) { api.generate(it, Options(), null) {} }
        }
        assertTrue(requests.isEmpty())
    }

    @Test fun historyRoundTrip() {
        val work = Work("id", 100L, "mp1", "花", official, Options(count = 2),
            "仅返回部分图片", true, listOf("id-0.png"))
        assertEquals(work, Work.read(work.json()))
        assertFalse(work.json().has("key"))
    }
}
