# Clash Mi 流量统计（安卓独立 APK）

纯本机、零 VPS 依赖、仅 ~41 KB 的原生安卓流量监控应用，直接读取本机 Clash Mi 的 External Controller API（`http://127.0.0.1:9090/connections`），将数据持久化到手机本地 SQLite，**重启 Clash Mi / 重载配置 / 重启手机都不会清零**。

## 主要功能

- **精确防漏记**：按连接 `id` 做增量跟踪，并与 Mihomo 内核全局 `uploadTotal` / `downloadTotal` 对齐；不到 1 秒就结束的短连接流量归入 `(短连接/未捕获)`，总流量不丢。
- **链式代理细分**：按完整代理链路 `chains`（例如 `落地节点 → 前置VPS → PROXY`）统计每条链路的上传 / 下载 / 总量，同时与直连 (`DIRECT`) 分开计算。
- **Top 20 域名排行**：查看哪些域名/IP 最消耗代理流量。
- **30 天柱状图**：支持点击任意一天的柱子查看当天代理与直连明细。
- **周期切换**：`今日` / `近 7 天` / `近 30 天` / `全部`。
- **后台常驻通知 + 开机自启**：通知栏实时显示今日/本月代理流量、实时速率和活跃连接数，带“停止监控”按钮。
- **可选月度配额进度条**：在设置里填入本月流量配额（GB，填 `0` 不显示），自动显示已用占比与剩余量。
- **兼容 Android 8.0 – Android 16**（`minSdk 26`，`targetSdk 35`）。

## 安装与使用

1. 将 [ClashMiTrafficMeter.apk](ClashMiTrafficMeter.apk) 传到安卓手机并安装（如提示未知来源，允许安装即可）。
2. 确保 **Clash Mi** 配置中开启了 External Controller（Clash Mi 默认一般已开启）：
   ```yaml
   external-controller: 127.0.0.1:9090
   secret: "" # 如果设置了密钥，请在 App 的“设置”中填写相同的 Secret
   ```
3. 打开 **ClashMi 流量** App，允许通知权限：
   - 点右上角 **设置** → **测试连接 Clash Mi** 确认连上；
   - 强烈建议点 **加入电池优化白名单（防杀后台）**（小米/华为/OPPO/vivo 等国产系统还建议在后台任务卡片里“加锁”）。
4. 之后保持 Clash Mi 和本应用后台运行即可持续记账。

## 链式代理说明

本 App 统计的是**你手机端 Clash Mi 实际收发的流量**。
如果你的链路是 `手机 → 前置 VPS → 落地机`：
- 手机显示下载 `1 GB` 时，前置 VPS 因为要**接收 + 转发**，在双向计费 VPS 厂商面板上大约会消耗 **`2 GB`**（直连流量 `DIRECT` 不走 VPS，不会算进代理总流量）。

## 自行重新编译

```bash
bash build_apk.sh
```
使用环境中的 Android SDK CLI（`aapt2` + `javac` + `d8` + `zipalign` + `apksigner`）离线构建，输出 `ClashMiTrafficMeter.apk`。
