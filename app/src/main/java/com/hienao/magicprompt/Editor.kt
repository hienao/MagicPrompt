package com.hienao.magicprompt

import android.view.WindowManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

@Composable
private fun Parameters(options: Options, choose: (Options) -> Unit) {
    Heading("生成参数")
    Hint("尺寸")
    Choices(listOf("1024x1024","1024x1536","1536x1024","auto"), options.size) { choose(options.copy(size = it)) }
    Hint("质量")
    Choices(listOf("low","medium","high","auto"), options.quality) { choose(options.copy(quality = it)) }
    Hint("图片格式")
    Choices(listOf("png","jpeg","webp"), options.format) { choose(options.copy(format = it)) }
    Hint("图片数量")
    Choices(listOf("1","2","3","4"), options.count.toString()) { choose(options.copy(count = it.toInt())) }
}

@Composable
fun Settings(vm: Studio) {
    val context = LocalContext.current
    val window = (context as? MainActivity)?.window
    DisposableEffect(window) {
        window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose { window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
    }
    var base by remember { mutableStateOf(vm.config.base) }
    var key by remember { mutableStateOf("") }
    var params by remember { mutableStateOf(vm.config.options) }
    val configured = vm.config.secured && base == vm.config.base
    val enabled = !vm.configuring
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        Header("设置", vm, { if (enabled) vm.settings = false }, gear = false)
        Column(Modifier.widthIn(max = 640.dp).verticalScroll(rememberScrollState()).padding(16.dp), gap) {
            Panel {
                Heading("图像服务")
                Hint("推荐使用自管网关和限额令牌。客户端密钥即使加密仍有泄露风险，请勿使用高权限长期密钥。浏览和复制无需配置。")
                Choices(listOf("OpenAI 官方", "兼容服务"), if (base == official) "OpenAI 官方" else "兼容服务") {
                    if (enabled) {
                        base = if (it == "兼容服务") "" else official
                        key = ""; vm.connectionStatus = ""
                    }
                }
                Field(base, "Base URL", enabled = enabled) { base = it.trim(); key = ""; vm.connectionStatus = "" }
                Hint("输入 HTTPS 地址，包含版本路径。根地址会补 /v1。更改地址后请重新输入密钥。")
                Field(key, if (configured) "已保存密钥 · 留空沿用" else "API Key",
                    secret = true, enabled = enabled) { key = it; vm.connectionStatus = "" }
                Field(params.model, "模型 ID", enabled = enabled) {
                    params = params.copy(model = it.trim()); vm.connectionStatus = ""
                }
                Choices(models, params.model) {
                    if (enabled) { params = params.copy(model = it); vm.connectionStatus = "" }
                }
                if (vm.connectionStatus.isNotBlank()) Text(vm.connectionStatus, color = colors.primary)
                Hint("测试仅向上述地址发送密钥并读取 GET /models，不生成图片。兼容服务的计费和支持范围由服务商决定。")
                Row {
                    TextButton({ vm.configure(base, key, params, true) }, enabled = enabled) { Text("测试连接") }
                    if (vm.config.secured) TextButton({
                        vm.configure(vm.config.base, "", vm.config.options, false, clear = true)
                    }, enabled = enabled) { Text("移除已存密钥") }
                }
                if (!enabled) LinearProgressIndicator(Modifier.fillMaxWidth())
                Action("保存配置", enabled) { vm.configure(base, key, params, false) }
            }
            Panel { Parameters(params) { if (enabled) params = it } }
            Panel {
                Heading("离线图库  ·  v${vm.catalog.version}")
                Hint("内置与增量内容共 ${vm.catalog.items.size} 条。手动检查将访问 GitHub 的公开索引，仅下载更新内容。")
                TextButton(vm::update, enabled = !vm.updating) { Text(if (vm.updating) "正在检查…" else "检查内容更新") }
                Hint("提示词及设计示意由 MagicPrompt 制作。克利夫兰艺术博物馆的开放馆藏按 CC0 提供，无背书关系。使用人像、品牌前请另行确认相关权利。")
                TextButton({ context.openLink("$repo#readme") }) { Text("来源、许可与使用说明") }
            }
            Panel {
                Heading("隐私与反馈")
                Hint("提示词、结果和使用过的参考图仅在本机保存历史。确认生成后将直传服务商，结果链接可能由第三方图床提供。参考图可能含定位等元数据，请先自行清理。")
                Hint("禁止色情、暴力、冒充欺诈和侵权内容。本地关键词检查并不全面，请选择提供内容审核的服务。")
                TextButton({ vm.report = "app" }) { Text("举报或版权反馈") }
                if (vm.hidden.isNotEmpty()) TextButton(vm::resetFlags) { Text("清除本机举报并恢复隐藏内容（${vm.hidden.size}）") }
            }
        }
    }
}

@Composable
fun Report(vm: Studio) {
    val context = LocalContext.current
    var reason by remember { mutableStateOf("不安全内容") }
    AlertDialog(onDismissRequest = { vm.report = "" }, title = { Text("举报或版权反馈") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), gap) {
                Choices(listOf("不安全内容","版权问题","其他"), reason) { reason = it }
                Text("尚未配置私密举报接收端。本机举报只记录原因并隐藏条目。也可自行在 GitHub 提交公开反馈，请勿附带密钥、个人信息或私人作品。")
                if (vm.report.startsWith("mp") || vm.report.startsWith("cm")) Hint("条目编号　${vm.report}")
                TextButton({ context.openLink("$repo/issues/new") }) { Text("前往 GitHub 公开反馈") }
            }
        }, confirmButton = {
            if (vm.report != "app") TextButton({ vm.flag(vm.report, reason) }) { Text("本机举报并隐藏") }
        }, dismissButton = { TextButton({ vm.report = "" }) { Text("关闭") } })
}

@Composable
fun Editor(vm: Studio) {
    var confirm by remember { mutableStateOf(false) }
    var reset by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(PickVisualMedia()) { if (it != null) vm.pick(it) }
    val params = vm.options
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        Header("创作", vm)
        Column(Modifier.weight(1f).widthIn(max = 680.dp).verticalScroll(rememberScrollState()).padding(16.dp, 6.dp), gap) {
            Panel {
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                    Heading(vm.catalog.items.find { it.id == vm.from }?.title ?: "自由创作")
                    TextButton({ reset = true }) { Text("清空草稿") }
                }
                Field(vm.draft, "最终提示词", 5) { vm.draft = it.take(16000); vm.rememberDraft() }
                if (vm.draft.isNotBlank()) PromptActions(vm, vm.draft)
                vm.reference?.let { Picture(vm, it, 2f) }
                Row {
                    OutlinedButton({
                        picker.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly))
                    }, enabled = !vm.importing) {
                        Text(when {
                            vm.importing -> "读取中…"
                            vm.reference != null -> "更换参考图"
                            vm.needsImage -> "选择参考图（必需）"
                            else -> "添加参考图"
                        })
                    }
                    if (vm.reference != null) TextButton({ vm.releasePhoto() }) { Text("移除") }
                }
                Hint("仅上传已获授权的 PNG、JPEG 或 WebP，最大 12 MB。原文件可能包含位置等元数据。")
            }
            Panel {
                Field(params.model, "模型 ID") { vm.options = params.copy(model = it.trim()); vm.rememberDraft() }
                Parameters(params) { vm.options = it; vm.rememberDraft() }
            }
            Hint("设备直连 ${vm.config.base}。生成可能收费，请保持应用运行。请勿生成色情、血腥、冒充或侵权内容。")
            if (vm.jobs.isNotEmpty()) TextButton({ vm.tab = 3; vm.detail = true }) { Text("查看最近任务和结果") }
        }
        Column(Modifier.widthIn(max = 680.dp).padding(16.dp, 8.dp), gap) {
            if (vm.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            Action(when {
                vm.busy -> "生成中 · 可在作品中查看"
                !vm.config.secured -> "配置图像服务"
                else -> "生成 ${params.count} 张　·　${params.size}"
            }, !vm.busy && !vm.importing) {
                when {
                    !vm.config.secured -> vm.settings = true
                    params.model.isBlank() -> vm.notice = "模型 ID 不能为空"
                    vm.draft.isBlank() -> vm.notice = "请填写提示词"
                    !allowed(vm.draft) -> vm.notice = "内容可能不安全，请修改后再试"
                    vm.needsImage && vm.reference == null -> vm.notice = "此模板需要参考图"
                    else -> confirm = true
                }
            }
        }
    }
    if (reset) AlertDialog({ reset = false }, title = { Text("清空当前草稿？") },
        confirmButton = { TextButton({ vm.compose(""); reset = false }) { Text("清空") } },
        dismissButton = { TextButton({ reset = false }) { Text("取消") } })
    if (confirm) AlertDialog({ confirm = false }, title = { Text("发送前确认") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), gap) {
            Heading(vm.config.base)
            Text("${params.model} · ${params.size} · ${params.quality} · ${params.format} · ${params.count} 张")
            Text(if (vm.reference != null) "发送密钥、参数、提示词和一张参考图原文件（可能含定位等元数据）。"
                else "发送密钥、参数和下方提示词。")
            Text("联网生成可能按量收费。结果链接可能访问第三方图床，超时不会自动重发。确认你有上传与使用权，内容符合服务商规范。")
            SelectionContainer { Text(vm.draft) }
        }
    }, confirmButton = { TextButton({ confirm = false; vm.generate() }) { Text("确认并生成") } },
        dismissButton = { TextButton({ confirm = false }) { Text("取消") } })
}
