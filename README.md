# Baseuspods

超轻量级小米 **HyperOS（Android 15+）** 原生 **倍思 Baseus Bass BC1 Lite** 耳机 LSPosed 模块。

- 包名：`com.xiaoji.baseuspods`
- 版本：`1.0.0`
- 体积：**极简原生 View 架构（移除 Compose / Filament 3D / Miuix / 序列化 / 协程与所有 OPPO 冗余代码），签名 APK 压至 1 MB 以内**

## 已适配功能（与倍思官方 App 界面对齐）

- **左耳 / 右耳实时电量**：`BA02` → `AA02<L>00<R>01`（无不支持的充电仓电量与降噪入口）
- **音效控制**：
  - **空间音效**：正常 / 音乐 / 影院（查 `BA42` / 设 `BA4300` / `BA4301` / `BA4302`）
  - **EQ 模式**：12 组倍思官方 EQ 预设，按 BC1 Lite V2 协议下发完整多段 Biquad 滤波器系数（`BA31<id><bands>`），并自动处理与空间音效的互斥切换
- **其他**：
  - **设备双连**：可同时连接两个蓝牙设备（`BA96` / `BA9700` / `BA9701`）
  - **手势设置**：左/右耳单击、双击、三击、长按（`BA21` / `BA22`）
  - **耳机查找**：发声 `BA100001` / 停止 `BA100000`
  - **自定义图片**：内置倍思 BC1 官方透明 WebP 渲染图，支持自定义替换

## 小米 HyperOS 原生集成
- **超级岛**（Focus Island）左右耳电量与连接提示
- **融合设备中心**（`com.milink.service`）电量、空间音效与查找卡片
- **系统蓝牙焦点通知 / 连接弹窗 / 状态栏耳机图标常驻**

## 安装与使用
1. 安装 `Baseuspods-1.0.0-release.apk`
2. 在 **LSPosed**（API >= 101）中启用 **Baseuspods**，勾选作用域：
   - `com.android.bluetooth`
   - `com.milink.service`
   - `com.xiaomi.bluetooth`
3. 重启作用域（或重启手机）后连接 **Baseus Bass BC1 Lite** 即可使用
