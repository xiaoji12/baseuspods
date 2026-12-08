# Baseuspods

<p align="center">
  <strong>超轻量级小米 HyperOS 原生倍思耳机（Baseus Bass BC1 Lite）LSPosed 模块</strong><br>
  包名 <code>com.xiaoji.baseuspods</code> · 版本 <code>v1.0.0</code> · 体积 <strong>&lt; 300 KB</strong> · 适用 <strong>HyperOS 3 / 4（Android 15+）</strong>
</p>

---

## ✨ 功能特性

### 🎧 耳机控制（与倍思官方 App 能力对齐）
- **左右耳实时电量**：读取左/右耳电量与充电状态（已移除 BC1 Lite 硬件不支持的充电仓电量与降噪/通透冗余项）
- **音效控制**
  - **空间音效**：支持 `正常` / `音乐` / `影院` 三档切换
  - **EQ 模式**：内置倍思官方 12 组 EQ 预设（Baseus 经典、超重低音、影院音效、HiFi 现场、清澈人声、DJ 音效、流行、爵士、古典、高音增强、原声、摇滚经典），完整下发多段 Biquad 滤波器系数，并自动处理与空间音效的互斥切换
- **设备双连**：一键开关双设备同时连接
- **手势设置**：独立自定义左/右耳 `单击`、`双击`、`三击`、`长按` 操作
- **耳机查找**：带防误触提示音确认的播放/停止查找功能
- **自定义图片**：内置倍思 BC1 透明 WebP 渲染图，支持替换为自定义耳机盒/左耳/右耳图片

### 📱 小米 HyperOS 原生集成
- **超级岛（Focus Island）**：连接与电量变动弹出左右耳电量超级岛（支持模块样式 / 系统样式 / 关闭）
- **融合设备中心（MiLink）**：在融合设备中心显示耳机电量、空间音效与查找耳机卡片
- **焦点通知 & 连接弹窗**：锁屏/通知栏实时电量焦点通知，支持点击弹窗快捷切换空间音效
- **状态栏耳机图标常驻**：拦截系统对 `wireless_headset` 图标的隐藏行为

### ⚡ 极致轻量
- 纯 Android 15 原生深浅自适应 View 界面，无 Compose / Filament / 协程 / 序列化等重型依赖
- 全量 R8 混淆与资源裁剪，已签名 Release APK 仅 **~293 KB**

---

## 📥 下载与安装

前往 [**Releases**](https://github.com/xiaoji12/baseuspods/releases/latest) 下载 `Baseuspods-1.0.0-release.apk`。

### 激活步骤
1. 安装 `Baseuspods-1.0.0-release.apk`
2. 打开 **LSPosed**（需 API ≥ 101），启用 **Baseuspods** 并确认勾选以下 3 个作用域：
   - `com.android.bluetooth`（蓝牙服务）
   - `com.milink.service`（融合设备中心）
   - `com.xiaomi.bluetooth`（小米蓝牙/焦点通知）
3. 重启上述作用域（或直接重启手机）
4. 连接 **Baseus Bass BC1 Lite** 即可体验系统级集成与 App 内全部控制

> 若从旧包名测试版升级，请先卸载旧版再安装 `v1.0.0` 并重新在 LSPosed 中启用。

---

## 🔌 协议说明

本模块基于经典蓝牙 SPP（UUID `00001101-0000-1000-8000-00805F9B34FB`）与倍思 V2 帧协议（`78 9C` 帧头 + CRC-16/MODBUS 校验）通信：

| 功能 | 查询指令 | 控制指令 | 响应 |
| :--- | :--- | :--- | :--- |
| 左右耳电量 | `BA02` | — | `AA02<L>00<R>01` |
| 空间音效 | `BA42` | `BA4300`（正常）/ `BA4301`（音乐）/ `BA4302`（影院） | `AA42<mode>` / `AA43<ack>` |
| EQ 模式 | `BA30` | `BA31<00..0B><7~8段 Biquad 小端系数>` | `AA30<id>` / `AA31<ack>` |
| 设备双连 | `BA96` | `BA9700`（关）/ `BA9701`（开） | `AA96<00\|01>` / `AA97<ack>` |
| 手势设置 | `BA21<type>` | `BA22<type><L\|FF><R\|FF>` | `AA21<type><L><R>` |
| 耳机查找 | — | `BA100001`（播放）/ `BA100000`（停止） | `AA10<ack>` |

---

## 🛠️ 编译构建

项目已配置 GitHub Actions 自动编译、运行单元测试并输出签名 APK（详见 [build.yml](.github/workflows/build.yml)）。本地编译需 JDK 22+ 与 Android SDK：

```bash
./gradlew :app:testDebugUnitTest :app:assembleRelease
```

---

## 🙏 致谢

- [OppoPods](https://github.com/1812z/OppoPods) — 小米 HyperOS 蓝牙与融合设备中心接入方案参考
- [HyperFocusApi](https://github.com/xzakota/HyperFocusApi) — HyperOS 焦点通知 / 超级岛 API
- [libxposed](https://github.com/libxposed/api) — 现代 Xposed API
