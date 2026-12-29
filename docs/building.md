# 构建、升级与界面检查

## 准备

使用 JDK 21，设置 `ANDROID_HOME` 或在 `local.properties` 中指定 `sdk.dir`。通过 Android Studio 或 Android SDK Command-line Tools 安装对应平台。

```sh
sdkmanager "platforms;android-37.1" "build-tools;36.0.0" "platform-tools"
```

## 通过公开源码构建

需要 Bash 和 Git。下面的准备脚本只读取三个公开仓库，将固定版本检出到已忽略的 `.oneui/`。首次构建会编译 SESL 和 One UI Design，以后可增量构建。源码模式无需 GitHub Packages 凭据。

```sh
./tools/prepare-oneui.sh
./gradlew :app:testDebugUnitTest :app:assemblePreview
adb install -r app/build/outputs/apk/preview/app-preview.apk
```

[准备脚本](../tools/prepare-oneui.sh) 固定 SESL AndroidX、SESL Material 和 One UI Design 的提交。[构建脚本](../gradle/oneui-source.gradle) 只接入所需库模块，使用上游源文件、资源与版本目录。GitMark 排除了同名的普通 AndroidX 和 Material 组件，避免重复打包。相机和扫码库仅参与 One UI Design 的编译。

One UI Design 的源码构建与上游一样使用 Refine 4.4.0 处理三星平台接口。`design/stub` 只在编译时参与，运行时调用设备提供的对应接口。

已检出源码时，可以使用 `-PoneuiSources=/absolute/path` 指向包含 `androidx/`、`material/` 和 `design/` 的目录。脚本遇到已有的其他版本会退出并保留原文件。

## 使用已发布的依赖

已有 GitHub Packages 读取权限时，也可在没有 `.oneui/` 的工作副本中设置环境变量 `ONEUI_MAVEN_USER` 和 `ONEUI_MAVEN_TOKEN`，通过 GitHub Packages 获取 `io.github.tribalfs:oneui-design:0.9.20+oneui8`。令牌只供构建工具读取，不要写入仓库。常规源码构建可跳过这一步。

## 包名与迁移

| 构建 | 应用 ID | 安装方式 |
| --- | --- | --- |
| Preview | `com.example.gitmark.test` | 试用包使用与正式版相同的代码优化和资源压缩，使用本机 Android 调试签名。可以与旧版并存，存储相互独立。 |
| Debug | `com.example.gitmark.test` | 使用 `./gradlew :app:assembleDebug` 构建可调试版本。与同一密钥签名的 Preview 互相覆盖，保留试用数据。 |
| Release | `com.example.gitmark` | 运行 `./gradlew :app:assembleRelease` 生成未签名包。从 1.1.0 开始，正式版使用 GitMark 专用发布证书。 |

Debug 和 Preview 共用 `src/main` 下的试用名称与三星主题元数据。正式版在 `src/release` 下覆盖这两个资源。不同电脑默认生成的调试签名不同，本地编译的试用包只有在签名一致时才能直接覆盖安装。

GitHub 上的 Flutter 版 [0.0.1](https://github.com/Bengerthelorf/gitmark/releases/tag/0.0.1) 使用 Android 调试签名，系统显示的应用版本为 1.0.0。升级到 1.1.0 前请先记下最近仓库和分支，再卸载旧版。卸载会删除应用数据，重新安装后无法自动导入。

自行构建且保留原签名、原包名的用户可以覆盖升级。首次启动会读取 `FlutterSharedPreferences` 里的最近仓库和分支偏好。只导入可识别的公开 GitHub 地址。迁移只进行一次，清空历史后不会重新导入。独立的试用包无法访问原包的偏好文件。

## 校验正式版

从 [GitHub Release](https://github.com/Bengerthelorf/gitmark/releases/tag/v1.1.0) 下载 APK 和 `SHA256SUMS` 到同一目录。以下命令使用 Android SDK Build Tools 中的 `apksigner` 检查签名。

```sh
sha256sum -c SHA256SUMS
apksigner verify --verbose --print-certs GitMark-1.1.0.apk
```

GitMark 正式签名证书的 SHA-256 指纹为 `f0b2be6afe7c4a9b61f0b6af57e2956d4a1778ee67c68530ef9afd9d1e41b8c8`。每个版本的 APK 文件校验值会随文件内容变化。后续覆盖安装需要保留正式签名，私钥不随源码或 APK 分发。

## 测试与截图

常规单元测试包含链接、目录、接口响应、Markdown、数据迁移和原生页面。测试使用本地响应，不消耗 GitHub API 额度。Gradle 和 Robolectric 首次运行需要下载依赖和 Android 运行时。

下面的可选命令使用 curl 和 Python 3 录制公开仓库数据，随后在 Robolectric 的原生图形模式下运行页面，保存 Activity 及底部面板的图像。产物在 `build/screens/`。录制文件不进入 APK。

```sh
./tools/prepare-preview.sh
./gradlew :app:testDebugUnitTest --tests 'com.snaix.gitmark.UiTest' \
  -Dgitmark.fixtures="$PWD/build/preview" \
  -Dgitmark.screens="$PWD/build/screens"
```

真机确认时，建议检查三星调色板、状态栏和导航栏对比度、键盘遮挡、下拉展开与滚动手感。使用下面的命令可以验证分享入口。

```sh
adb shell am start -a android.intent.action.SEND -t text/plain \
  --es android.intent.extra.TEXT https://github.com/Bengerthelorf/pikpak-droid/blob/master/README.md \
  -n com.example.gitmark.test/com.snaix.gitmark.MainActivity
```
