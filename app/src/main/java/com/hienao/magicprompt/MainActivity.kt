package com.hienao.magicprompt

import android.content.Intent
import androidx.core.net.toUri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.scene.Scene
import androidx.navigation3.scene.SceneStrategy
import androidx.navigation3.scene.SceneStrategyScope
import androidx.navigation3.ui.NavDisplay
import coil3.compose.AsyncImage

class MainActivity : ComponentActivity() {
    private val vm by viewModels<Studio>()
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { MaterialTheme(colorScheme = if (isSystemInDarkTheme()) night else day) { App(vm) } }
    }
}

private val day = lightColorScheme(
    background = Color(0xFFE9EEF5), surface = Color(0xFFF1F4F8), surfaceVariant = Color(0xFFE3E8F0),
    onSurface = Color(0xFF24344B), onSurfaceVariant = Color(0xFF5A6B83), primary = Color(0xFF1D63C1),
    primaryContainer = Color(0xFFDCE8FA), secondary = Color(0xFF2A7FFF), onSecondary = Color(0xFF051830)
)
private val night = darkColorScheme(
    background = Color(0xFF101925), surface = Color(0xFF1D2939), surfaceVariant = Color(0xFF263447),
    onSurface = Color(0xFFEAF1FC), onSurfaceVariant = Color(0xFFA8BBD5), primary = Color(0xFFA8C9FF),
    primaryContainer = Color(0xFF203F69), secondary = Color(0xFF78ACFF), onSecondary = Color(0xFF051830)
)
val colors @Composable get() = MaterialTheme.colorScheme
val corner = RoundedCornerShape(16.dp)
val large = RoundedCornerShape(24.dp)
val gap = Arrangement.spacedBy(12.dp)

@Composable
fun Modifier.raised(active: Boolean = false): Modifier {
    val dark = isSystemInDarkTheme()
    return dropShadow(large, Shadow(8.dp, color = if (dark) Color(0x55000000) else Color(0x429AAFC8),
        offset = DpOffset(3.dp, 5.dp)))
        .dropShadow(large, Shadow(6.dp, color = if (dark) Color(0x12FFFFFF) else Color(0xEEFFFFFF),
            offset = DpOffset((-3).dp, (-3).dp)))
        .clip(large).background(colors.surface)
        .then(if (active) Modifier.border(2.dp, colors.secondary, large) else Modifier)
}

@Composable
fun Heading(text: String) = Text(text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
@Composable
fun Hint(text: String) = Text(text, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
@Composable
fun Panel(content: @Composable ColumnScope.() -> Unit) =
    Column(Modifier.fillMaxWidth().raised().padding(16.dp), gap, content = content)

@Composable
fun Action(label: String, enabled: Boolean = true, click: () -> Unit) {
    Button(click, Modifier.fillMaxWidth().heightIn(min = 52.dp), enabled = enabled, shape = corner,
        colors = ButtonDefaults.buttonColors(containerColor = colors.secondary, contentColor = colors.onSecondary)) {
        Text(label, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun Field(value: String, label: String, lines: Int = 1, secret: Boolean = false,
          icon: ImageVector? = null, enabled: Boolean = true, change: (String) -> Unit) {
    TextField(value, change, Modifier.fillMaxWidth(), enabled = enabled, singleLine = lines == 1,
        minLines = lines, maxLines = if (lines == 1) 1 else 16,
        label = if (icon == null) ({ Text(label) }) else null,
        placeholder = { Text(label) }, shape = corner,
        leadingIcon = icon?.let { { Icon(it, null) } },
        trailingIcon = if (icon != null && value.isNotEmpty()) ({
            IconButton({ change("") }) { Icon(Icons.Outlined.Close, "清空") }
        }) else null,
        visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = if (secret) KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false)
            else KeyboardOptions.Default,
        colors = TextFieldDefaults.colors(focusedContainerColor = colors.surfaceVariant,
            unfocusedContainerColor = colors.surfaceVariant, focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent))
}

@Composable
fun Choices(items: List<String>, selected: String, choose: (String) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(4.dp)) {
        items.forEach { option ->
            val active = option == selected
            Box(Modifier.clip(corner).background(if (active) colors.primaryContainer else Color.Transparent)
                .clickable { choose(option) }.padding(horizontal = 13.dp, vertical = 10.dp)) {
                Text(option, color = if (active) colors.primary else colors.onSurfaceVariant,
                    style = MaterialTheme.typography.labelLarge, fontWeight = if (active) FontWeight.Bold else FontWeight.Medium)
            }
        }
    }
}

@Composable
fun Header(title: String, vm: Studio, back: (() -> Unit)? = null, brand: Boolean = false, gear: Boolean = true) {
    Box(Modifier.fillMaxWidth().height(60.dp), contentAlignment = Alignment.Center) {
        Row(Modifier.padding(horizontal = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            if (brand) Icon(Icons.Outlined.AutoAwesome, null, Modifier.padding(end = 7.dp), colors.primary)
            Text(title, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (back != null) IconButton(back, Modifier.align(Alignment.CenterStart)) {
            Icon(Icons.AutoMirrored.Outlined.ArrowBack, "返回")
        }
        if (gear) IconButton({ vm.connectionStatus = ""; vm.settings = true }, Modifier.align(Alignment.CenterEnd)) {
            Icon(Icons.Outlined.Settings, "设置")
        }
    }
}

@Composable
fun Empty(icon: ImageVector, title: String, note: String, button: String, click: () -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        Arrangement.spacedBy(12.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
        Icon(icon, null, Modifier.size(56.dp), colors.primary)
        Heading(title)
        Hint(note)
        TextButton(click) { Text(button) }
    }
}

@Composable
private fun Destination(index: Int, vm: Studio, expanded: Boolean, modifier: Modifier) {
    val selected = vm.tab == index
    val tint = if (selected) colors.primary else colors.onSurfaceVariant
    Column(modifier.clip(corner).clickable {
        vm.tab = index
        vm.detail = false
    }.padding(vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(56.dp, 32.dp).clip(corner)
            .background(if (selected) colors.primaryContainer else Color.Transparent), Alignment.Center) {
            Icon(listOf(Icons.Outlined.Dashboard, Icons.Outlined.Edit, Icons.Outlined.FavoriteBorder,
                Icons.Outlined.Collections)[index], null, tint = tint)
        }
        Text(listOf("发现","创作","收藏","作品")[index], color = tint,
            style = if (expanded) MaterialTheme.typography.labelLarge else MaterialTheme.typography.labelMedium)
    }
}

private object Split : SceneStrategy<String> {
    override fun SceneStrategyScope<String>.calculateScene(entries: List<NavEntry<String>>): Scene<String>? {
        if (entries.size != 2) return null
        val pair = entries
        return object : Scene<String> {
            override val key = "studio"
            override val previousEntries = emptyList<NavEntry<String>>()
            override val entries = pair
            override val content: @Composable () -> Unit = {
                Row(Modifier.fillMaxSize()) {
                    Box(Modifier.weight(1.08f)) { pair[0].Content() }
                    VerticalDivider(color = colors.onSurfaceVariant.copy(alpha = .15f))
                    Box(Modifier.weight(1f)) { pair[1].Content() }
                }
            }
        }
    }
}

@Composable
fun App(vm: Studio) {
    val context = LocalContext.current
    LaunchedEffect(vm.notice) {
        if (vm.notice.isNotEmpty()) {
            Toast.makeText(context, vm.notice, Toast.LENGTH_LONG).show()
            vm.notice = ""
        }
    }
    Surface(Modifier.fillMaxSize(), color = colors.background, contentColor = colors.onSurface) {
        BoxWithConstraints(Modifier.safeDrawingPadding().imePadding()) {
            val wide = maxWidth >= 840.dp
            val show = vm.detail || vm.tab == 1
            val back: () -> Unit = { vm.detail = false; if (vm.tab == 1) vm.tab = 0 }
            if (vm.settings) {
                BackHandler { if (!vm.configuring) vm.settings = false }
                Settings(vm)
            } else {
                Row {
                    if (wide) Column(Modifier.width(80.dp).fillMaxHeight().verticalScroll(rememberScrollState())
                        .padding(top = 14.dp), Arrangement.spacedBy(16.dp), Alignment.CenterHorizontally) {
                        Icon(Icons.Outlined.AutoAwesome, "MagicPrompt", tint = colors.primary)
                        repeat(4) { Destination(it, vm, true, Modifier.fillMaxWidth()) }
                    }
                    Column(Modifier.weight(1f)) {
                        Box(Modifier.weight(1f)) {
                            val stack = buildList {
                                add("library")
                                if (wide || show) add("page")
                            }
                            key(wide) { NavDisplay(backStack = stack, onBack = back,
                                sceneStrategies = if (wide) listOf(Split) else emptyList(),
                                entryProvider = { route -> NavEntry(route) {
                                    StudioPane(vm, route, wide, back)
                                } }) }
                        }
                        if (!wide && !vm.detail) Row(Modifier.fillMaxWidth().background(colors.surface).padding(4.dp)) {
                            repeat(4) { Destination(it, vm, false, Modifier.weight(1f)) }
                        }
                    }
                }
            }
            if (vm.report.isNotBlank()) Report(vm)
            vm.zoom?.let { Zoom(it) { vm.zoom = null } }
        }
    }
}

@Composable
private fun StudioPane(vm: Studio, route: String, wide: Boolean, back: () -> Unit) {
    val work = vm.tab == 3
    val templates = remember(vm.catalog, vm.query, vm.category, vm.latest, vm.tab, vm.favorites, vm.hidden) {
        vm.catalog.items.filter { item ->
            item.id !in vm.hidden && (vm.tab != 2 || item.id in vm.favorites) &&
                (vm.category == "全部" || item.category == vm.category) &&
                listOf(item.title, item.prompt, item.category, item.credit).any { it.contains(vm.query.trim(), true) }
        }.let { if (vm.latest) it.reversed() else it }
    }
    val selected = templates.find { it.id == vm.selection } ?: templates.firstOrNull()
    val history = vm.jobs.filterNot { it.id in vm.hidden }
    val current = history.find { it.id == vm.activeWork } ?: history.firstOrNull()
    when {
        route == "library" && work -> History(vm, history, if (wide) current?.id else null)
        route == "library" -> Gallery(vm, templates, if (wide) selected?.id else null)
        vm.tab == 1 -> Editor(vm)
        work && current != null -> WorkPage(vm, current, if (wide) null else back)
        !work && selected != null -> TemplatePage(vm, selected, if (wide) null else back)
        else -> Empty(Icons.Outlined.Collections, "暂无内容","可从发现开始创作", "浏览图库") {
            vm.tab = 0; vm.detail = false; vm.category = "全部"; vm.query = ""
        }
    }
}

@Composable
fun Zoom(image: Any, close: () -> Unit) {
    Dialog(close, DialogProperties(usePlatformDefaultWidth = false)) {
        var scale by remember { mutableFloatStateOf(1f) }
        var offset by remember { mutableStateOf(Offset.Zero) }
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            AsyncImage(image, "双指缩放", Modifier.fillMaxSize().pointerInput(Unit) {
                detectTransformGestures { _, pan, zoom, _ ->
                    scale = (scale * zoom).coerceIn(1f, 6f)
                    val dx = size.width * (scale - 1) / 2
                    val dy = size.height * (scale - 1) / 2
                    offset = Offset((offset.x + pan.x).coerceIn(-dx, dx), (offset.y + pan.y).coerceIn(-dy, dy))
                }
            }.graphicsLayer(scaleX = scale, scaleY = scale, translationX = offset.x, translationY = offset.y),
                contentScale = ContentScale.Fit)
            IconButton(close, Modifier.align(Alignment.TopEnd)) { Icon(Icons.Outlined.Close, "关闭", tint = Color.White) }
        }
    }
}

fun android.content.Context.openLink(url: String) {
    runCatching { startActivity(Intent(Intent.ACTION_VIEW, url.toUri())) }
        .onFailure { Toast.makeText(this, "没有可用的浏览器", Toast.LENGTH_SHORT).show() }
}
