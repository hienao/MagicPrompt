package com.hienao.magicprompt

import androidx.core.content.edit
import android.app.Application
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.runtime.*
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

const val pending = "生成中"
const val complete = "已完成"

data class Work(
    val id: String, val time: Long, val template: String, val prompt: String,
    val base: String, val options: Options, val status: String = pending,
    val reference: Boolean = false, val results: List<String> = emptyList()
) {
    fun json() = options.json().put("id", id).put("time", time).put("template", template)
        .put("prompt", prompt).put("base", base).put("status", status)
        .put("reference", reference).put("results", JSONArray(results))
    companion object {
        fun read(o: JSONObject): Work {
            val files = o.getJSONArray("results")
            return Work(o.getString("id"), o.getLong("time"), o.getString("template"),
                o.getString("prompt"), o.getString("base"), Options.read(o), o.getString("status"),
                o.getBoolean("reference"), List(files.length()) { files.getString(it) })
        }
    }
}

class Archive(private val app: Context) {
    private val folder = File(app.filesDir, "history").apply { mkdirs() }
    private val results = File(app.filesDir, "results").apply { mkdirs() }
    private fun record(id: String) = File(folder, "$id.json")
    fun original(id: String) = File(folder, "$id.ref")
    fun result(name: String) = File(results, name)
    fun save(work: Work) = record(work.id).atomic(work.json().toString())
    fun load() = folder.listFiles().orEmpty().filter { it.extension == "json" }.mapNotNull {
        runCatching { Work.read(JSONObject(it.readText())) }.getOrNull()
    }.map {
        if (it.status == pending) it.copy(status = "上次任务中断，结果未知，请先核对用量").also(::save) else it
    }.sortedByDescending { it.time }

    fun delete(w: Work) {
        w.results.forEach { val f = result(it); check(!f.exists() || f.delete()) }
        original(w.id).delete()
        check(record(w.id).delete())
    }

    fun submit(initial: Work, input: File?, api: Images): Work {
        var work = initial
        save(work)
        try {
            val upload = input?.let {
                val bytes = it.inputStream().use { stream -> stream.limited(imageLimit) }
                val type = imageType(bytes)
                original(work.id).writeBytes(bytes)
                Upload(bytes, type)
            }
            api.generate(work.prompt, work.options, upload) { bytes ->
                val ext = imageType(bytes).substringAfter('/')
                val name = "${work.id}-${work.results.size}.$ext"
                result(name).writeBytes(bytes)
                work = work.copy(results = work.results + name)
                save(work)
            }
            work = work.copy(status = complete)
        } catch (e: Exception) {
            work = work.copy(status = e.hint())
        }
        save(work)
        return work
    }

    fun export(file: File, destination: Uri? = null): Uri {
        val resolver = app.contentResolver
        val uri = destination ?: if (android.os.Build.VERSION.SDK_INT >= 29) {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, "MagicPrompt-${file.name}")
                put(MediaStore.Images.Media.MIME_TYPE, "image/${file.extension}")
                put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/MagicPrompt")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            checkNotNull(resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values))
        } else error("Use document picker")
        try {
            checkNotNull(resolver.openOutputStream(uri)).use { out -> file.inputStream().use { it.copyTo(out) } }
            if (destination == null && android.os.Build.VERSION.SDK_INT >= 29) {
                resolver.update(uri, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
            }
            return uri
        } catch (e: Exception) {
            if (destination == null) resolver.delete(uri, null, null)
            throw e
        }
    }
}

class Studio(private val app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("studio", Context.MODE_PRIVATE)
    private val library = Library(app)
    private val vault = Vault(app)
    val archive = Archive(app)
    var config by mutableStateOf(vault.load())
    var catalog by mutableStateOf(Catalog(0, emptyList()))
    var jobs by mutableStateOf(emptyList<Work>())
    var favorites by mutableStateOf(prefs.getStringSet("favorites", emptySet()).orEmpty())
    var hidden by mutableStateOf(prefs.getStringSet("hidden", emptySet()).orEmpty())
    var tab by mutableIntStateOf(0)
    var detail by mutableStateOf(false)
    var selection by mutableStateOf("")
    var activeWork by mutableStateOf("")
    val grid = LazyStaggeredGridState()
    val favoriteGrid = LazyStaggeredGridState()
    val filters = mutableMapOf<Boolean, Triple<String, String, Boolean>>()
    var query by mutableStateOf("")
    var category by mutableStateOf("全部")
    var latest by mutableStateOf(false)
    var settings by mutableStateOf(false)
    var zoom by mutableStateOf<Any?>(null)
    var report by mutableStateOf("")
    var notice by mutableStateOf("")
    var loadingError by mutableStateOf(false)
    var busy by mutableStateOf(false)
    var updating by mutableStateOf(false)
    var configuring by mutableStateOf(false)
    var connectionStatus by mutableStateOf("")
    var draft by mutableStateOf(prefs.getString("draft", "").orEmpty())
    var from by mutableStateOf(prefs.getString("from", "").orEmpty())
    var needsImage by mutableStateOf(prefs.getBoolean("needs", false))
    var options by mutableStateOf(runCatching {
        Options.read(JSONObject(prefs.getString("options", "").orEmpty()))
    }.getOrDefault(config.options))
    var reference by mutableStateOf<File?>(null)
    var importing by mutableStateOf(false)
    val edits = mutableStateMapOf<String, String>()
    val professional = mutableStateMapOf<String, Boolean>()

    init { load() }
    fun load() {
        loadingError = false
        viewModelScope.launch {
            try {
                jobs = withContext(Dispatchers.IO) { archive.load() }
                catalog = withContext(Dispatchers.IO) { library.load() }
            } catch (_: Exception) { loadingError = true }
        }
    }
    fun update() {
        if (updating) return
        updating = true
        viewModelScope.launch {
            val old = catalog.version
            try {
                catalog = withContext(Dispatchers.IO) { library.update() }
                notice = if (old == catalog.version) "图库已是最新版本" else "已更新到 v${catalog.version}"
            } catch (_: Exception) { notice = "无法更新，仍可使用本地图库" }
            finally { updating = false }
        }
    }

    fun favorite(id: String) {
        favorites = if (id in favorites) favorites - id else favorites + id
        prefs.edit { putStringSet("favorites", favorites) }
    }
    fun flag(id: String, reason: String) {
        hidden = hidden + id
        prefs.edit { putStringSet("hidden", hidden); putString("reason-$id", reason) }
        if (id in favorites) favorite(id)
        detail = false
        selection = ""
        activeWork = ""
        report = ""
        notice = "已在本机记录并隐藏，尚未发送给维护者"
    }
    fun resetFlags() {
        prefs.edit {
            remove("hidden")
            hidden.forEach { remove("reason-$it") }
        }
        hidden = emptySet()
    }
    fun configure(base: String, input: String, params: Options, test: Boolean, clear: Boolean = false) {
        if (configuring) return
        configuring = true
        val saved = config
        viewModelScope.launch {
            try {
                val destination = runCatching { endpoint(base) }.getOrNull()
                    ?: throw Problem("请填写 HTTPS 地址，不含账号、查询参数或片段")
                if (params.model.isBlank()) throw Problem("请输入模型 ID")
                val next = withContext(Dispatchers.IO) {
                    val token = if (clear) "" else credentialFor(saved, destination, input) { vault.read(saved.base) }
                    if (test) {
                        if (token.isBlank()) throw Problem("请先填写此地址的密钥")
                        Images(destination, token).test(params.model)
                    } else vault.save(destination, params, token)
                }
                if (next is Connection) {
                    config = next
                    if (!clear) options = params
                    rememberDraft()
                    settings = false
                    notice = if (clear) "已移除密钥" else "已保存服务配置"
                } else connectionStatus = next.toString()
            } catch (e: Exception) { connectionStatus = e.hint() }
            finally { configuring = false }
        }
    }
    fun rememberDraft() {
        prefs.edit {
            putString("draft", draft)
            putString("from", from)
            putBoolean("needs", needsImage)
            putString("options", options.json().toString())
        }
    }

    fun compose(text: String, id: String = "", needs: Boolean = false,
                params: Options = config.options, input: File? = null) {
        draft = text
        from = id
        needsImage = needs
        releasePhoto()
        reference = input
        options = params
        rememberDraft()
        tab = 1
        detail = false
    }
    private var selectionVersion = 0

    fun releasePhoto() {
        selectionVersion++
        reference?.takeIf { it.parentFile == app.cacheDir && it.name.startsWith("photo-") }?.delete()
        reference = null
    }

    override fun onCleared() {
        releasePhoto()
    }

    fun pick(uri: Uri) {
        val version = ++selectionVersion
        importing = true
        viewModelScope.launch {
            try {
                val selected = withContext(Dispatchers.IO) {
                    val bytes = checkNotNull(app.contentResolver.openInputStream(uri)).use { it.limited(imageLimit) }
                    imageType(bytes)
                    File.createTempFile("photo-", ".img", app.cacheDir).apply { writeBytes(bytes) }
                }
                if (selectionVersion == version) {
                    releasePhoto()
                    reference = selected
                } else selected.delete()
            } catch (e: Exception) { notice = e.hint() }
            finally { importing = false }
        }
    }

    fun generate() {
        if (busy || importing) return
        if (!config.secured) { settings = true; return }
        if (!allowed(draft)) { notice = "请检查内容规范和提示词长度"; return }
        val input = reference
        if (input == null && needsImage) { notice = "请先选择参考图"; return }
        val initial = Work(UUID.randomUUID().toString(), System.currentTimeMillis(), from,
            draft, config.base, options, reference = input != null)
        busy = true
        jobs = listOf(initial) + jobs
        activeWork = initial.id
        viewModelScope.launch {
            val done = try {
                withContext(Dispatchers.IO) {
                    val token = try {
                        vault.read(initial.base)
                    } catch (e: Problem) {
                        return@withContext initial.copy(status = e.hint()).also(archive::save)
                    }
                    archive.submit(initial, input, Images(initial.base, token))
                }
            } catch (e: Exception) { initial.copy(status = e.hint()) }
            jobs = jobs.map { if (it.id == done.id) done else it }
            busy = false
            notice = if (done.status == complete) "生成完成，可在作品中查看" else done.status
        }
    }
    fun delete(w: Work) {
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { archive.delete(w) }
                if (reference == archive.original(w.id)) reference = null
                jobs = jobs - w
                detail = false
                activeWork = ""
            } catch (e: Exception) { notice = e.hint() }
        }
    }
    fun export(file: File, uri: Uri? = null) {
        viewModelScope.launch {
            notice = try {
                withContext(Dispatchers.IO) { archive.export(file, uri) }
                if (uri == null) "已保存到相册" else "已导出"
            } catch (e: Exception) { e.hint() }
        }
    }
}
