# MagicPrompt · Android 1.0

在手机或平板上发现图片提示词，改写模板，用自己的图像服务生成作品。中文界面，支持浅色、深色和分屏。浏览、搜索、收藏、填词和复制都可以离线完成，无需登录。

<p align="center">
  <img width="22%" src="app/src/main/assets/art/mp1.webp" alt="夏日柑橘海报">
  <img width="22%" src="app/src/main/assets/art/mp2.webp" alt="山谷旅行画报">
  <img width="22%" src="app/src/main/assets/art/mp3.webp" alt="行星壁纸">
  <img width="22%" src="app/src/main/assets/art/mp4.webp" alt="精油瓶广告">
</p>

## 快速上手

1. **发现** 按精选顺序或逆入库顺序浏览，按分类筛选或搜索主题、画面描述和原作作者。小窗口双列，600 dp 起多列，840 dp 起显示侧导航与双栏。点图片可查看详情和双指缩放。
2. **改写** 在简单模式填写变量，留空使用默认值。专业模式可直接修改带有 `{{字段|默认值}}` 的原文。展开最终提示词后可复制、分享或进入创作。使用新模板会替换当前创作草稿。
3. **创作** 在设置中填入服务地址和自己的密钥。核对模型、尺寸、质量、格式与数量。带有「需参考图」标识的模板需要从系统选择器添加一张已获授权的图片，其他模板也可选图。生成前会显示接收方、内容和计费提醒。
4. **收藏与作品** 点亮爱心收藏。作品页可查看任务状态、实际请求参数、提示词、原图和结果，支持大图对照、复用、编辑后重试、分享和删除。Android 10 起可保存至相册，旧系统用系统文件选择器导出。删除本地记录不会撤回已导出、已分享或服务商留存的副本。

## 配置与费用

优先使用自管 HTTPS 网关与可撤销、有限额的令牌。OpenAI [密钥安全建议](https://help.openai.com/en/articles/5112595-best-practices-for-api-key-safety)建议将长期密钥留在服务端。直连模式把用户输入的密钥保存在设备上，即使加密也存在被提取风险。

| 配置 | 说明 |
| --- | --- |
| Base URL | 官方地址为 `https://api.openai.com/v1`。根地址自动补 `/v1`，网关可保留完整版本前缀。请勿输入具体接口、查询参数、账号或密钥。 |
| 模型 | 提供 `gpt-image-2.6-flare`、`gpt-image-2.6-sunburst`、`gpt-image-2.5-sunburst` 预设，可直接填写网关实际支持的 ID。可用性、权限和费用以服务商为准。参见 [OpenAI 图像指南](https://developers.openai.com/api/docs/guides/image-generation) 与 [Flare 模型说明](https://developers.openai.com/api/docs/models/gpt-image-2.6-flare)。 |
| 连接测试 | 只用密钥发起 `GET /models`，不会提交生成任务。部分网关不支持模型列表。列表可用也不代表已开通生成权限。 |
| 图片 | `1024x1024`、`1024x1536`、`1536x1024` 或自动尺寸，质量 low / medium / high / auto，PNG / JPEG / WebP，每次 1–4 张。模板会按示意图比例建议尺寸。 |
| 接口 | 文生图使用 JSON 请求 `POST /images/generations`。有参考图时以 multipart 的 `image` 字段调用 `POST /images/edits`。兼容服务需支持模型、提示词、尺寸、质量、output_format、n 和 data 数组。 |

设备通过网络把最终提示词、参数、密钥与所选参考图原文件发给配置的服务。请先清除图片中的位置等敏感元数据。支持 `b64_json` 或公网 HTTPS 443 图片地址，图床可能看到访问 IP。图床与内容更新使用独立、无密钥的请求。拒绝重定向。单图上限 12 MiB、3200 万像素、单边 8192 像素，生成响应上限 18 MiB。

请在生成时保持应用运行。请求超时、进程中断或只收到部分图片时，服务商可能已收费。应用不会自动重发生成请求。请先核对服务商用量，再手动重试。

## 内容与来源

内置 **300 条可填模板**，其中 42 条需要参考图。覆盖人像、电商、海报、社媒、插画、摄影、品牌、壁纸、空间、图表、UI 和国风。配图表达构图与风格，不能作为特定模型的实测结果或生成承诺。

- 分类和变量思路参考 [awesome-gpt-image-2](https://github.com/freestylefly/awesome-gpt-image-2)。未打包该项目收录的第三方图片或提示词原文。
- 27 张设计示意由本项目制作。273 张艺术参考图通过 [克利夫兰艺术博物馆开放 API](https://openaccess-api.clevelandart.org/) 筛选，馆方标记为 [CC0](https://www.clevelandart.org/open-access)，已转为 WebP。每条的原作名、创作者和馆方链接见详情及 [离线索引](app/src/main/assets/catalog.json)。中文标题和提示词是为创作编写的视觉描述，可能对原作进行再想象。
- 馆藏开放不代表博物馆背书，也不授予商标、肖像等其他权利。使用、分享或商用前请核对所需授权。本仓库未对其余代码和自制内容另授开放许可。

Coil 按显示尺寸解码并缓存本地图像。设置中的手动更新访问 [版本索引](https://raw.githubusercontent.com/hienao/MagicPrompt/main/content/index.json)，无须传送用户内容。维护流程见 [内容更新说明](content/README.md)。

## 数据、内容安全与反馈

密钥以 Android Keystore 的 AES-GCM 密钥加密，绑定完整服务地址并置于不备份目录。切换服务需重新配置密钥。应用禁用备份和设备迁移，未集成分析或网络日志。草稿、收藏、举报标记、历史和生成使用的参考图存储在应用私有区域。草稿文字和参数可在重启后恢复，未提交的参考图可能需重新选择。复制、导出、分享和外部链接会把相关内容交给系统或其他应用。

禁止侵权、冒充欺诈、色情或暴力内容。发送前有本地关键词检查和用户确认，无法可靠判断所有语义或输入输出图像，须结合服务商内容审核。模板和作品详情可在应用内举报并隐藏，在设置中可以恢复。**本地举报不会送达维护者。** 需要联系维护者时，可自行在 [GitHub Issues](https://github.com/hienao/MagicPrompt/issues) 提交公开问题或版权反馈，只提供必要的公开条目编号和说明，请勿提交密钥、隐私信息或私人图片。

面向商店发行前，需要配置实际的私密举报与版权接收渠道、处理流程及内容审核服务，完善隐私政策、数据披露和正式签名。

## 构建与验证

使用 JDK 21、Android SDK 37 和支持 AGP 9.5 的 Android Studio，最低 Android 8.0（API 26）。配置 `ANDROID_HOME` 或在未跟踪的 `local.properties` 中设置 `sdk.dir`。

```sh
./gradlew assembleDebug testDebugUnitTest lintDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

在专用模拟器上运行 `./gradlew connectedDebugAndroidTest` 可验证 Keystore、参考图模拟响应、相册导出、历史恢复和删除。测试使用本地模拟接口，不需要真实密钥。调试包只供本地测试。
