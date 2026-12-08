# BaseusPods

为小米 **HyperOS（Android 15+ / HyperOS 3 & 4）** 设备提供系统级 **倍思 Baseus Bass BC1 Lite**（及同系列 V2 SPP 协议倍思耳机）控制的 LSPosed/Xposed 模块，基于 [OppoPods](https://github.com/1812z/OppoPods) 架构改造。

## 已适配功能（基于 `beisi.apk` 协议逆向）

- **蓝牙协议层**：
  - 标准 Classic Bluetooth SPP UUID：`00001101-0000-1000-8000-00805F9B34FB`
  - Baseus V2 帧封装与解包：`78 9C <len:2BE> 02 [<type:1> <payloadLen:1>] <payload> <CRC16:2BE>`（256 项查表 CRC-16 与官方 App `HeadPhoneCrcUtil` 逐字节一致）
  - 支持流式粘包/拆包及单帧多 TLV 解码（`BA01` -> `789C000A020101FF<CRC>`）
- **耳机功能**：
  - **实时电量**：左耳 / 右耳（`BA02` -> `AA02<L>00<R>01`）+ 充电盒（`BA27` -> `AA27<Case>`）
  - **游戏模式 / 低延迟**：查询 `BA23` / 设置 `BA2400` / `BA2401`（支持连接自动开启）
  - **双设备智能连接**：查询 `BA96` / 设置 `BA9700` / `BA9701`
  - **LDAC / Hi-Res 高音质**：查询 `BA74` / 设置 `BA7500` / `BA7501`
  - **12 组倍思官方 EQ 音效**：查询 `BA30` / 设置 `BA31<00..0B>`（Baseus 经典 / 超重低音 / 影院音效 / HiFi 现场 / 清澈人声 / DJ 音效 / 流行 / 爵士 / 古典 / 高音增强 / 原声 / 摇滚经典）
  - **空间音效**：查询 `BA42` / 设置 `BA4300` / `BA4301`
  - **查找耳机**：发声/停止 `BA100001` / `BA100000`
  - **RFCOMM 调试页**：可直接输入 `BAxx` 逻辑指令自动封装 `789C`+CRC16 发送并查看实时原始/解码日志
- **小米 HyperOS 原生集成**：
  - **超级岛**（Focus Island）电量与连接状态显示
  - **融合设备中心**（`com.milink.service`）卡片与控制
  - **系统蓝牙通知 / 连接弹窗 / 蓝牙详情页**电量注入
  - **状态栏耳机图标常驻保护**

## 构建方式

### 方式一：本地 Gradle / Android Studio
需要 JDK 22（编译）与 Android SDK（`compileSdk = 37`, `minSdk = 35`）：
```bash
./gradlew :app:assembleRelease
```
（如需跳过签名测试，可构建 `./gradlew :app:assembleDebug`。）

### 方式二：GitHub Actions 云端构建
仓库已内置 `.github/workflows/build.yml`，推送到 GitHub 后在 **Actions → Build Release APK → Run workflow** 即可一键生成 `BaseusPods-*-release.apk`。

## 使用方法
1. 安装构建好的 `BaseusPods` APK
2. 在 **LSPosed**（API >= 101）中启用模块，勾选推荐作用域：
   - `com.android.bluetooth`
   - `com.milink.service`
   - `com.xiaomi.bluetooth`
   - `com.android.settings`
3. 在模块右上角一键重启作用域（或重启手机）
4. 连接 **Baseus Bass BC1 Lite** 蓝牙耳机即可自动接入 HyperOS 原生体验
