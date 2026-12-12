# IRIDIS 手机 proot 环境构建指南

## 按顺序执行的操作

### 步骤 1：克隆项目
```
git clone https://github.com/WWRJ3321/IRIDIS.git IRIDIS
```
用途：获取 IRIDIS 开源安卓项目源码，所有后续构建工作的基础。

### 步骤 2：创建缺失的 man 目录
```
mkdir -p /usr/share/man/man1
```
用途：proot 环境缺少 `/usr/share/man/man1` 目录，JDK 安装时 dpkg 需要此目录创建符号链接，否则配置会失败。

### 步骤 3：安装 JDK 17
```
apt-get update
apt-get install -y openjdk-17-jdk
dpkg --configure -a
```
用途：Java 编译与运行环境，Gradle 构建和 Kotlin 代码编译的基础。

### 步骤 4：安装 Android SDK 命令行工具
```
mkdir -p /root/android-sdk/cmdline-tools
wget https://dl.google.com/android/repository/commandlinetools-linux-11076708_latest.zip -O /root/android-sdk/cmdline-tools/cmdline-tools.zip
python3 -c "import zipfile; zipfile.ZipFile('/root/android-sdk/cmdline-tools/cmdline-tools.zip').extractall('/root/android-sdk/cmdline-tools')"
mv /root/android-sdk/cmdline-tools/cmdline-tools /root/android-sdk/cmdline-tools/latest
chmod +x /root/android-sdk/cmdline-tools/latest/bin/*
```
用途：下载并解压 Android SDK 命令行工具，提供 `sdkmanager` 命令。

### 步骤 5：安装 Android SDK 组件
```
export ANDROID_HOME=/root/android-sdk
export ANDROID_SDK_ROOT=/root/android-sdk
export JAVA_HOME=/usr/lib/jvm/java-17-openjdk-arm64
export PATH=$JAVA_HOME/bin:$ANDROID_HOME/cmdline-tools/latest/bin:$PATH
sdkmanager "platforms;android-36" "build-tools;35.0.0"
yes | sdkmanager --licenses
```
用途：安装 Android 平台 36（编译 API 框架）和 build-tools 35.0.0（编译 Android 资源文件，如布局、字符串、图片等），并接受 SDK 许可协议。

### 步骤 6：下载并安装 NDK r30 (arm64-host)
**原因**：IRIDIS full flavor 的 MNN 预编译库是用 NDK r30 编译的，必须使用同一版本的 NDK 链接，否则会出现 `__hash_memory` 未定义错误。Google 官方不提供 arm64-host 版本的 NDK，只能从第三方获取。

```
wget https://github.com/HomuHomu833/android-ndk-custom/releases/download/r30/android-ndk-r30-aarch64-linux-android.tar.xz -O /root/android-ndk-r30.tar.xz
apt-get install -y xz-utils
mkdir -p /root/android-ndk-r30
tar -xJf /root/android-ndk-r30.tar.xz -C /root/android-ndk-r30 --strip-components=1
```
用途：提供 arm64 架构的 C/C++ 交叉编译工具链，用于编译 llama.cpp、MNN 等原生代码，生成 `.so` 库文件。

### 步骤 7：下载并安装 arm64 aapt2 (2.20)
**原因**：Google 官方 build-tools 中的 aapt2 只有 x86_64 版本，无法在 arm64 手机上运行，需要 arm64 原生版本。

```
wget https://github.com/lzhiyong/android-sdk-tools/releases/download/36.0.0/android-sdk-tools-static-aarch64.zip -O /root/android-sdk-tools-36-arm64.zip
python3 -c "import zipfile; zipfile.ZipFile('/root/android-sdk-tools-36-arm64.zip').extractall('/root/android-sdk-tools-36-arm64')"
chmod +x /root/android-sdk-tools-36-arm64/build-tools/aapt2
```
用途：Android 资源打包工具，将布局、字符串、图片等资源编译进 APK。

### 步骤 8：安装 CMake
```
apt-get install -y cmake
```
用途：原生代码构建系统，调用 NDK 编译 C/C++ 代码。

### 步骤 9：运行 fetch-deps.sh 下载项目依赖
```
cd /root/workspace/IRIDIS
sh scripts/fetch-deps.sh
```
用途：项目脚本，下载 llama.cpp、sherpa-onnx、MNN 等第三方原生依赖，供 CMake 编译使用。

### 步骤 10：下载 QNN API headers
- 说明：QNN API headers 用于生图功能（libiris_imagegen.so），需要完整的 include 目录（含 QnnCommon.h 等依赖头文件）。

```
wget -q https://github.com/qualcomm/geniex-qairt-plugin/archive/HEAD.zip -O /root/qnn-head.zip
python3 -c "import zipfile; zipfile.ZipFile('/root/qnn-head.zip').extractall('/tmp/qnn-head-extract')"
rm -rf /root/workspace/IRIDIS/third_party/qnn-api
mkdir -p /root/workspace/IRIDIS/third_party/qnn-api
cp -r /tmp/qnn-head-extract/geniex-qairt-plugin-*/qnn-api/include /root/workspace/IRIDIS/third_party/qnn-api/include
```
用途：生图功能所需的完整 QNN C API 头文件目录，供 CMake 编译 libiris_imagegen.so。

### 步骤 11：运行单元测试
```
./gradlew testFullDebugUnitTest
```
用途：验证 JVM 层代码编译正确，Gradle 环境和依赖配置是否就绪。结果：1727 通过，4 失败，3 跳过（失败与 headless 环境无显示屏相关，不影响构建环境）。

### 步骤 12：构建 APK
```
cd /root/workspace/IRIDIS
export ANDROID_HOME=/root/android-sdk
export ANDROID_SDK_ROOT=/root/android-sdk
export JAVA_HOME=/usr/lib/jvm/java-17-openjdk-arm64
export PATH=$JAVA_HOME/bin:$ANDROID_HOME/cmdline-tools/latest/bin:$PATH
./gradlew assembleFullDebug
```
用途：编译原生库（llama.cpp、MNN、QNN）并打包生成 Full Debug APK，输出到 `app/build/outputs/apk/full/debug/app-full-debug.apk`。

---

## 修改或新建的文件

| 文件路径 | 操作 | 内容 |
|---------|------|------|
| `/root/workspace/IRIDIS/local.properties` | 新建 | `sdk.dir=/root/android-sdk`, `ndk.path=/root/android-ndk-r30`, `cmake.dir=/usr` |
| `/root/.gradle/gradle.properties` | 新建 | `org.gradle.jvmargs=-Xmx2560m`, `kotlin.compiler.execution.strategy=in-process`, `android.aapt2FromMavenOverride=/root/android-sdk-tools-36-arm64/build-tools/aapt2` |
| `/root/workspace/IRIDIS/third_party/qnn-api/include/QnnInterface.h` | 新建 | QNN 接口头文件 |
| `/root/workspace/IRIDIS/third_party/qnn-api/include/System/QnnSystemInterface.h` | 新建 | QNN 系统接口头文件 |

---

## 已安装的命令工具

| 命令 | 实际执行命令 | 用途 |
|------|-------------|------|
| `java` / `javac` | `apt-get install -y openjdk-17-jdk` | Java 编译与运行环境 |
| `sdkmanager` | `mkdir -p /root/android-sdk/cmdline-tools && wget https://dl.google.com/android/repository/commandlinetools-linux-11076708_latest.zip -O /root/android-sdk/cmdline-tools/cmdline-tools.zip && python3 -c "import zipfile; zipfile.ZipFile('/root/android-sdk/cmdline-tools/cmdline-tools.zip').extractall('/root/android-sdk/cmdline-tools')" && mv /root/android-sdk/cmdline-tools/cmdline-tools /root/android-sdk/cmdline-tools/latest && chmod +x /root/android-sdk/cmdline-tools/latest/bin/*` | Android SDK 组件管理 |
| `cmake` | `apt-get install -y cmake` | 原生代码构建系统 |
| `tar` (xz 支持) | `apt-get install -y xz-utils` | 解压 NDK tar.xz 包 |
| `unzip` | `apt-get install -y unzip` | 解压 zip 格式文件 |
| `file` | `apt-get install -y file` | 检查二进制文件类型 |
| `readelf` | `apt-get install -y binutils` | 检查二进制文件架构 |
| `aapt2` | `wget https://github.com/lzhiyong/android-sdk-tools/releases/download/36.0.0/android-sdk-tools-static-aarch64.zip -O /root/android-sdk-tools-36-arm64.zip && python3 -c "import zipfile; zipfile.ZipFile('/root/android-sdk-tools-36-arm64.zip').extractall('/root/android-sdk-tools-36-arm64')" && chmod +x /root/android-sdk-tools-36-arm64/build-tools/aapt2` | Android 资源打包工具（arm64 版本） |
| `ndk-build` | `wget https://github.com/HomuHomu833/android-ndk-custom/releases/download/r30/android-ndk-r30-aarch64-linux-android.tar.xz -O /root/android-ndk-r30.tar.xz && apt-get install -y xz-utils && mkdir -p /root/android-ndk-r30 && tar -xJf /root/android-ndk-r30.tar.xz -C /root/android-ndk-r30 --strip-components=1` | Android 原生构建工具 |
| `ninja` | `apt-get install -y ninja-build` | CMake 构建所需的构建系统 |

---

## 依赖的第三方来源链接

| 项目 | 链接 | 用途 |
|------|------|------|
| android-ndk-custom (arm64-host r30) | https://github.com/HomuHomu833/android-ndk-custom | arm64 架构的 NDK r30，用于在手机上编译原生代码 |
| android-sdk-tools (arm64 aapt2 2.20) | https://github.com/lzhiyong/android-sdk-tools | arm64 架构的 aapt2，用于在手机上打包 Android 资源 |

---

## 安全警告

NDK 和 aapt2 均来自第三方 GitHub 仓库，非 Google 官方发布，未经过官方签名验证。建议在正式使用前自行审查下载的二进制文件。