# 桌面时钟

一款使用 Kotlin 和 Jetpack Compose 编写的 Android 横屏全屏时钟。

## 功能

- 全屏显示当前时间，并根据屏幕尺寸自适应排版
- 支持 12 小时制和 24 小时制
- 支持通过 SNTP 网络校时，并在 UDP 不可用时回退到 HTTPS
- 可显示同步状态和时差
- 支持 Android 6.0（API 23）及以上版本

## 构建

需要安装 Android Studio 或配置好 Android SDK。

Windows:

```powershell
.\gradlew.bat test
```

macOS / Linux:

```sh
./gradlew test
```

在 Android Studio 中打开项目后，也可以直接运行 `app` 配置。

## 许可证

本项目采用 [MIT License](LICENSE)。
