<div align="center">

<img src="app/src/main/res/mipmap-xxxhdpi/ic_launcher.png" width="80" alt="GitMark">

# GitMark

在 Android 手机上读 GitHub 项目文档。粘贴仓库、目录或 Markdown 链接，打开后可以直接读到指定章节。

**[下载 1.1.0 APK](https://github.com/Bengerthelorf/gitmark/releases/download/v1.1.0/GitMark-1.1.0.apk)** · [版本说明](https://github.com/Bengerthelorf/gitmark/releases/tag/v1.1.0) · [SHA-256 校验值](https://github.com/Bengerthelorf/gitmark/releases/download/v1.1.0/SHA256SUMS)

[English](docs/README.en.md) · [界面规范](docs/design.md) · [构建与测试](docs/building.md)

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="screenshot/home-dark.webp">
  <img src="screenshot/home.webp" width="32%" alt="首页的链接入口、离线指南和示例仓库">
</picture>
<picture>
  <source media="(prefers-color-scheme: dark)" srcset="screenshot/repository-dark.webp">
  <img src="screenshot/repository.webp" width="32%" alt="仓库页中的分支、README 和文件夹">
</picture>
<picture>
  <source media="(prefers-color-scheme: dark)" srcset="screenshot/reader-dark.webp">
  <img src="screenshot/reader.webp" width="32%" alt="阅读器中的项目图标、三列图片和章节">
</picture>

Android 8.0 及以上 · 简体中文、繁體中文、English

</div>

> [!IMPORTANT]
> **从 Flutter 版升级**　旧版 `0.0.1` 的 APK 使用调试签名，Android 无法直接覆盖安装。请先记下需要保留的仓库和分支，再卸载旧版并安装 1.1.0。卸载会清除旧版的本地记录。独立安装的 GitMark Test 可以保留。

## 打开项目

从浏览器分享链接给 GitMark，或在首页粘贴链接。第一次打开也可以先读内置的离线指南。

| 想打开 | 输入示例 |
| --- | --- |
| 公开仓库 | `Bengerthelorf/pikpak-droid` |
| 项目首页的 README 章节 | [快速上手](https://github.com/Bengerthelorf/pikpak-droid#快速上手) |
| 指定分支中的目录 | [master 分支的 docs](https://github.com/Bengerthelorf/pikpak-droid/tree/master/docs) |
| Markdown 的某一节 | [界面规范中的「列表和弹窗」](https://github.com/Bengerthelorf/pikpak-droid/blob/master/docs/design.md#列表和弹窗) |

- **找文档**　README 排在前面。点分支名称切换分支，点搜索图标按文件名或路径查找当前分支中的 Markdown。进入子目录后可从路径栏回到任意上级。
- **读正文**　轻点底部「目录」跳到章节。行内链接和图片根据文档所在的分支与路径解析。表格和代码块可横向滚动，支持复制代码、预览图片、行内和独立数学公式。
- **接着看**　首页保留上次读到的文档，点右上角书签收藏。不同分支的阅读位置独立保存。在「设置」清除历史会保留书签。
- **调整排版**　轻点「Aa」调整字号、主题与图片加载。可以单独指定应用语言。启用三星 One UI 调色板时应用跟随系统，其他 Android 12 及以上设备可以选择壁纸配色。

## 数据与限制

GitMark 访问 GitHub 公开 API、原始文件和头像服务。无需账号，受 GitHub 的匿名请求额度限制。只在使用者点击「粘贴」时读取剪贴板。最近 10 个仓库、最近 30 篇文档的位置、书签和设置保存在本机。重新打开在线文档需要网络。

图片可能来自第三方 HTTPS 站点。关闭「加载图片」会关闭头像和文档图片的自动请求，仍可逐张点击加载。单篇文档最大 4 MiB，单张图片最大 12 MiB。文件搜索基于 GitHub 返回的文件树，遇到不完整的索引会提示。普通文件和外部网页交给系统打开。

## 原生 Android 版

这一版使用 Kotlin、Android Views、SESL 8 和 One UI Design。项目界面参考 [PikPak-Droid 的规范](https://github.com/Bengerthelorf/pikpak-droid/blob/master/docs/design.md)。旧 Flutter 版本保留在 Git 历史中。

准备 JDK 21、Android SDK Platform 37.1 和 Build Tools 36.0.0 后运行以下命令。

```sh
./tools/prepare-oneui.sh
./gradlew :app:assemblePreview :app:testDebugUnitTest
```

试用包输出到 `app/build/outputs/apk/preview/app-preview.apk`，包名为 `com.example.gitmark.test`，可与正式版并排安装。日常开发可改用 `:app:assembleDebug`。详见[构建、签名与截图复现](docs/building.md)。

## 许可

GitMark 沿用原仓库声明的 MIT 许可。第三方组件归各自作者所有，详情见[开源许可](app/src/main/res/raw/notices.txt)。截图中的示例项目是 [PikPak-Droid](https://github.com/Bengerthelorf/pikpak-droid)。
