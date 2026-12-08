# Baseuspods

为小米 **HyperOS（Android 15+ / HyperOS 3 & 4）** 设备提供系统级 **倍思 Baseus Bass BC1 Lite** 耳机控制的 LSPosed/Xposed 模块，参考 [OppoPods](https://github.com/1812z/OppoPods) 与原道 `HyperOriG` 精简打造。

## 已适配功能（与倍思官方 App 界面对齐）

- **左耳 / 右耳实时电量**：`BA02` → `AA02<L>00<R>01`（已移除 BC1 Lite 不支持的充电仓电量显示）
- **音效控制**：
  - **空间音效**：正常 / 音乐 / 影院（查 `BA42` / 设 `BA4300` / `BA4301` / `BA4302`）
  - **EQ 模式**：12 组倍思官方 EQ 预设（查 `BA30` / 设 `BA31<00..0B>`）
- **其他**：
  - **设备双连**：可同时连接两个蓝牙设备（查 `BA96` / 设 `BA9700` / `BA9701`）
  - **手势设置**：左/右耳单击、双击、三击、长按（查 `BA21` / 设 `BA22`）
  - **耳机查找**：发声 `BA100001` / 停止 `BA100000`
  - **自定义图片**：内置倍思 BC1 官方透明渲染图，支持自定义替换
- **极简界面**：已全面移除降噪 / 通透、充电仓电量、游戏模式、LDAC 等 BC1 Lite 官方页面未展示的冗余项

## 小米 HyperOS 原生集成
- **超级岛**（Focus Island）左右耳电量与连接提示
- **融合设备中心**（`com.milink.service`）卡片与控制
- **系统蓝牙通知 / 连接弹窗 / 状态栏耳机图标保护**

## 安装与使用
1. 安装 CI 产出的已签名 `Baseuspods-*-release.apk`
2. 在 **LSPosed**（API >= 101）中启用 **Baseuspods**，勾选作用域：
   - `com.android.bluetooth`
   - `com.milink.service`
   - `com.xiaomi.bluetooth`
3. 重启作用域（或重启手机）后连接 **Baseus Bass BC1 Lite** 即可使用
