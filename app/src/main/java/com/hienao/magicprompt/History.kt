package com.hienao.magicprompt

import android.content.Intent
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import coil3.compose.AsyncImage
import java.text.DateFormat
import java.util.Date

private fun Work.date() = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(time))

@Composable
fun History(vm: Studio, history: List<Work>, highlight: String?) {
    Column(Modifier.fillMaxSize()) {
        Header("作品与历史", vm)
        if (history.isEmpty()) Empty(Icons.Outlined.Collections, "还没有作品", "生成结果和失败记录会保存在这里。", "开始创作") { vm.tab = 1 }
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = gap) {
            items(history, key = { it.id }) { work ->
                Row(Modifier.fillMaxWidth().raised(highlight == work.id).clickable {
                    vm.activeWork = work.id; vm.detail = true
                }.padding(12.dp), gap, Alignment.CenterVertically) {
                    val file = work.results.firstOrNull()
                    if (file != null) AsyncImage(vm.archive.result(file), "作品预览",
                        Modifier.size(92.dp).clip(corner), contentScale = ContentScale.Crop)
                    else Icon(Icons.Outlined.History, null, Modifier.size(52.dp), colors.primary)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Hint(work.date())
                        Text(work.prompt, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Hint("${work.status}  ·  ${work.results.size}/${work.options.count}")
                        if (work.status == pending) LinearProgressIndicator()
                    }
                }
            }
        }
    }
}

@Composable
fun WorkPage(vm: Studio, work: Work, back: (() -> Unit)?) = key(work.id) {
    val context = LocalContext.current
    val archive = vm.archive
    val input = archive.original(work.id).takeIf { work.reference && it.exists() }
    val template = vm.catalog.items.find { it.id == work.template }
    val source = input ?: template?.picture(context)
    var remove by remember { mutableStateOf(false) }
    Column {
        Header("任务详情", vm, back, gear = false)
        Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), gap) {
            Heading(work.status)
            Hint(work.date() + "  ·  " + work.base)
            if (work.status == pending) LinearProgressIndicator(Modifier.fillMaxWidth())
            val p = work.options
            Hint("${p.model}  ·  ${p.size}  ·  ${p.quality}  ·  ${p.format}  ·  ${work.results.size}/${p.count} 张")
            if (source != null) Hint(if (input != null) "参考原图  /  生成结果" else "模板示意  /  生成结果")
            if (source != null && work.results.isEmpty()) Picture(vm, source)
            work.results.forEach { name ->
                val file = archive.result(name)
                Row(Modifier.fillMaxWidth(), gap) {
                    if (source != null) Box(Modifier.weight(1f)) { Picture(vm, source, .82f) }
                    Box(Modifier.weight(1f)) { Picture(vm, file, .82f) }
                }
                val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/${file.extension}")) {
                    if (it != null) vm.export(file, it)
                }
                Row {
                    TextButton({
                        if (Build.VERSION.SDK_INT >= 29) vm.export(file) else save.launch(name)
                    }) { Text(if (Build.VERSION.SDK_INT >= 29) "保存到相册" else "导出图片") }
                    TextButton({
                        val uri = FileProvider.getUriForFile(context, "${context.packageName}.exports", file)
                        val share = Intent(Intent.ACTION_SEND).setType("image/${file.extension}")
                            .putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        context.startActivity(Intent.createChooser(share, "分享作品"))
                    }) { Text("分享图片") }
                }
            }
            Panel {
                SelectionContainer { Text(work.prompt) }
                PromptActions(vm, work.prompt)
            }
            if (work.status != pending) {
                Hint("复用时将覆盖草稿，使用当前配置的服务。再次生成可能重新收费。")
                Action(if (work.status == complete) "复用参数与提示词" else "编辑后重试") {
                    vm.compose(work.prompt, work.template, work.reference, p, input)
                }
                Row {
                    TextButton({ vm.report = work.id }) { Text("举报或版权反馈") }
                    TextButton({ remove = true }) { Text("删除记录", color = colors.error) }
                }
            }
        }
    }
    if (remove) AlertDialog({ remove = false }, title = { Text("删除记录及本地原图与结果？") },
        confirmButton = { TextButton({ remove = false; vm.delete(work) }) { Text("删除") } },
        dismissButton = { TextButton({ remove = false }) { Text("取消") } })
}
