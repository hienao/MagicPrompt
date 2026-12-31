package com.hienao.magicprompt

import android.content.ContextWrapper
import androidx.test.platform.app.InstrumentationRegistry
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.util.Base64
import java.util.UUID

class StorageTest {
    private val target = InstrumentationRegistry.getInstrumentation().targetContext
    private val box = File(target.cacheDir, UUID.randomUUID().toString()).apply { mkdirs() }
    private val isolated = object : ContextWrapper(target) {
        override fun getFilesDir() = box
        override fun getNoBackupFilesDir() = box
    }

    @After fun clean() { box.deleteRecursively() }

    @Test fun keystoreBindsCiphertextToProvider() {
        val token = UUID.randomUUID().toString()
        val vault = Vault(isolated)
        vault.save(official, Options(), token)
        val record = File(box, "provider")
        assertFalse(record.readText().contains(token))
        assertEquals(token, Vault(isolated).read(official))
        val alternate = "https://example.org/v1"
        val o = org.json.JSONObject(record.readText()).put("base", alternate)
        record.writeText(o.toString())
        assertThrows(Problem::class.java) { vault.read(alternate) }
        assertFalse(vault.save(alternate, Options(), "").secured)
    }

    @Test fun onDeviceCatalogAndEditRoundTrip() {
        val template = Library(isolated).load().items.first()
        val bytes = target.assets.open("art/${template.id}.webp").use { it.readBytes() }
        val encoded = Base64.getEncoder().encodeToString(bytes)
        val mock = OkHttpClient.Builder().addInterceptor {
            assertEquals("/v1/images/edits", it.request().url.encodedPath)
            Response.Builder().request(it.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body("""{"data":[{"b64_json":"$encoded"}]}""".toResponseBody()).build()
        }.build()
        val input = File(box, "input").apply { writeBytes(bytes) }
        val archive = Archive(isolated)
        val work = Work("local", 10, template.id, render(template.prompt, emptyMap()), official, Options(), reference = true)
        val saved = archive.submit(work, input, Images(official, "fixture", mock))
        assertEquals(complete, saved.status)
        assertEquals(saved, Archive(isolated).load().single())
        assertArrayEquals(bytes, archive.original(work.id).readBytes())
        val file = archive.result(saved.results.single())
        assertArrayEquals(bytes, file.readBytes())
        if (android.os.Build.VERSION.SDK_INT >= 29) {
            val exported = archive.export(file)
            try {
                assertArrayEquals(bytes, target.contentResolver.openInputStream(exported)!!.use { it.readBytes() })
            } finally {
                target.contentResolver.delete(exported, null, null)
            }
        }
        archive.delete(saved)
        assertFalse(file.exists())
        assertFalse(archive.original(work.id).exists())
        assertTrue(archive.load().isEmpty())
    }

    @Test fun interruptedJobIsNeverResubmitted() {
        val archive = Archive(isolated)
        archive.save(Work("interrupted", 0, "", "树", official, Options()))
        val recovered = archive.load().single()
        assertTrue(recovered.status.contains("中断"))
        assertEquals(recovered, Archive(isolated).load().single())
    }
}
