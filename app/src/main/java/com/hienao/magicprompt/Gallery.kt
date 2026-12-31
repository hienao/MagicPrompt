package com.hienao.magicprompt

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.staggeredgrid.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage

@Composable
fun Gallery(vm: Studio, items: List<Template>, highlight: String?) {
    val favorites = vm.tab == 2
    val state = if (favorites) vm.favoriteGrid else vm.grid
    val filter = Triple(vm.category, vm.query, vm.latest)
    LaunchedEffect(filter, favorites) {
        if (vm.filters[favorites] != filter) state.scrollToItem(0)
        vm.filters[favorites] = filter
    }
    val categories = listOf("全部") + vm.catalog.items.map { it.category }.distinct()
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val short = maxHeight < 480.dp && maxWidth >= 490.dp
        val narrow = maxWidth < 360.dp
        Column(Modifier.fillMaxSize()) {
            if (short) {
                Row(Modifier.padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) {
                        Field(vm.query, "搜索灵感", icon = Icons.Outlined.Search) { vm.query = it }
                    }
                    Choices(listOf("精选","最新"), if (vm.latest) "最新" else "精选") { vm.latest = it == "最新" }
                    IconButton({ vm.settings = true }) { Icon(Icons.Outlined.Settings, "设置") }
                }
            } else {
                Header(if (favorites) "我的收藏" else "MagicPrompt", vm, brand = !favorites)
                Column(Modifier.padding(horizontal = 16.dp)) {
                    Field(vm.query, "搜索风格、主题或提示词", icon = Icons.Outlined.Search) { vm.query = it }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        listOf("精选", "最新").forEachIndexed { i, name ->
                            TextButton({ vm.latest = i == 1 }) {
                                val active = vm.latest == (i == 1)
                                Text(name, fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                                    color = if (active) colors.primary else colors.onSurfaceVariant)
                            }
                        }
                        Spacer(Modifier.weight(1f))
                        Hint("${items.size} 个灵感")
                    }
                }
            }
            Box(Modifier.padding(horizontal = 16.dp)) {
                Choices(categories, vm.category) { vm.category = it }
            }
            when {
                vm.loadingError -> Empty(Icons.Outlined.Refresh, "图库读取失败", "请检查设备存储空间", "重试", vm::load)
                vm.catalog.version == 0 -> LinearProgressIndicator(Modifier.fillMaxWidth())
                items.isEmpty() -> Empty(if (favorites) Icons.Outlined.FavoriteBorder else Icons.Outlined.Search,
                    if (favorites && vm.favorites.isEmpty()) "尚未收藏灵感" else "没有找到匹配的灵感",
                    "试试别的主题，或在发现里点亮爱心。", "浏览全部") {
                    vm.query = ""; vm.category = "全部"; vm.tab = 0
                }
                else -> BoxWithConstraints {
                    val columns = if (maxWidth < 600.dp) 2 else maxOf(3, maxWidth.value.toInt() / 188)
                    LazyVerticalStaggeredGrid(StaggeredGridCells.Fixed(columns), state = state,
                        contentPadding = PaddingValues(16.dp), horizontalArrangement = gap,
                        verticalItemSpacing = 12.dp) {
                        items(items, key = { it.id }) { item ->
                            Column(Modifier.raised(highlight == item.id).clickable {
                                vm.selection = item.id
                                if (vm.tab == 1) vm.tab = 0
                                vm.detail = true
                            }) {
                                Box {
                                    AsyncImage(item.picture(LocalContext.current), item.title,
                                        Modifier.fillMaxWidth().aspectRatio(item.ratio.coerceIn(.60f, 1.48f))
                                            .background(colors.surfaceVariant), contentScale = ContentScale.Crop)
                                    if (item.ref) Text("需参考图", Modifier.align(Alignment.BottomStart).padding(8.dp)
                                        .clip(corner).background(Color(0xAA142033)).padding(8.dp, 4.dp),
                                        color = Color.White, style = MaterialTheme.typography.labelSmall)
                                }
                                Row(Modifier.padding(start = 12.dp, top = 8.dp, bottom = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(item.title, fontWeight = FontWeight.Bold, maxLines = 2,
                                            style = if (narrow) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyMedium,
                                            overflow = TextOverflow.Ellipsis)
                                        Hint(item.category + when {
                                            item.fields.isEmpty() -> ""
                                            narrow -> " · 模板"
                                            else -> " · 可填模板"
                                        })
                                    }
                                    Favorite(vm, item.id)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Favorite(vm: Studio, id: String) {
    val on = id in vm.favorites
    IconButton({ vm.favorite(id) }) {
        Icon(if (on) Icons.Outlined.Favorite else Icons.Outlined.FavoriteBorder,
            if (on) "取消收藏" else "收藏此模板", tint = if (on) Color(0xFFE35665) else colors.onSurfaceVariant)
    }
}

@Composable
fun Picture(vm: Studio, model: Any, ratio: Float = 1.15f) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        Box(Modifier.fillMaxWidth().height(minOf(320.dp, maxWidth / ratio.coerceIn(.8f, 2f)))
            .clip(large).background(colors.surfaceVariant).clickable { vm.zoom = model }) {
            AsyncImage(model, "查看大图", Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
            Icon(Icons.Outlined.ZoomIn, null, Modifier.align(Alignment.BottomEnd).padding(10.dp)
                .clip(corner).background(Color(0x80111D33)).padding(6.dp), Color.White)
        }
    }
}

@Composable
fun PromptActions(vm: Studio, prompt: String, id: String = "") {
    val context = LocalContext.current
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceEvenly) {
        TextButton({
            context.getSystemService(ClipboardManager::class.java)
                .setPrimaryClip(ClipData.newPlainText("MagicPrompt", prompt))
            vm.notice = "已复制提示词"
        }) { Icon(Icons.Outlined.ContentCopy, null); Text(" 复制") }
        TextButton({
            val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, prompt)
            context.startActivity(Intent.createChooser(send, "分享提示词"))
        }) { Icon(Icons.Outlined.Share, null); Text(" 分享") }
        if (id.isNotBlank()) Favorite(vm, id)
    }
}

@Composable
fun TemplatePage(vm: Studio, item: Template, back: (() -> Unit)?) = key(item.id) {
    val context = LocalContext.current
    val pro = vm.professional[item.id] ?: item.fields.isEmpty()
    val raw = vm.edits[item.id] ?: item.prompt
    val values = item.fields.mapValues { (field, default) -> vm.edits[item.id + ":" + field] ?: default }
    val final = render(raw, values)
    var expanded by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        Header(item.title, vm, back, gear = back != null)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp, 4.dp), gap) {
            Picture(vm, item.picture(context), item.ratio)
            Hint("${item.category}  ·  ${if (item.ref) "需上传参考图" else "文生图"}  ·  示意图，非模型实测")
            Text(item.note)
            Panel {
                if (item.fields.isNotEmpty()) Choices(listOf("简单填词","专业编辑"), if (pro) "专业编辑" else "简单填词") {
                    vm.professional[item.id] = it == "专业编辑"
                }
                if (pro) {
                    Field(raw, "提示词原文", 5) { vm.edits[item.id] = it }
                    Hint("保留双花括号可继续填词，也可直接改写原文。")
                } else values.forEach { (field, value) ->
                    Field(value, field, if (value.length > 18 || field == "画面") 2 else 1) {
                        vm.edits[item.id + ":" + field] = it
                    }
                }
                if (item.id == "mp1" && !pro) {
                    val lime = values["底色"] == "#D0ED98"
                    TextButton({
                        vm.edits["mp1:主题"] = if (lime) "黄柠檬与两片墨绿叶" else "青柠与两片深绿叶"
                        vm.edits["mp1:底色"] = if (lime) "#f34b2c" else "#D0ED98"
                        expanded = true
                    }) { Text(if (lime) "恢复橙红色" else "切换到青柠绿") }
                }
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                    TextButton({ expanded = !expanded }) {
                        Text(if (expanded) "收起最终提示词" else "查看最终提示词")
                    }
                    TextButton({
                        vm.edits.remove(item.id)
                        item.fields.keys.forEach { vm.edits.remove(item.id + ":" + it) }
                    }) { Text("重置") }
                }
                if (expanded) SelectionContainer { Text(final) }
                PromptActions(vm, final, item.id)
            }
            Hint(item.credit + "\n提示词 · MagicPrompt 编写")
            Row {
                TextButton({ context.openLink(item.source) }) { Text("查看来源") }
                TextButton({ vm.report = item.id }) { Text("举报或版权反馈") }
            }
        }
        Box(Modifier.padding(16.dp, 8.dp)) {
            Action("使用模板创作", final.isNotBlank()) {
                val size = when {
                    item.ratio < .89f -> "1024x1536"
                    item.ratio > 1.12f -> "1536x1024"
                    else -> "1024x1024"
                }
                vm.compose(final, item.id, item.ref, vm.config.options.copy(size = size))
            }
        }
    }
}
