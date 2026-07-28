# ROKID2 （已归档）

Rokid 眼镜 CUSTOMAPP 与 Android 手机 App 的局域网照片回传项目。**2026-07-28 阶段性交付。**

当前核心链路：眼镜物理按键拍照，眼镜端保留原始 JPEG，通过局域网直接上传到自研手机 App，手机校验并运行 ML Kit 条码/OCR 识别，匹配设备库，结果回传眼镜显示。运行时不经过 Rokid App，也不依赖 CXR。

## 当前架构

眼镜端：物理按键 -> CameraX JPEG（质量 100） -> photoId + SHA-256 -> UDP 自动发现 -> TCP 上传与 .pending 离线队列 -> 手机确认后清除待传标记。

手机端：connectedDevice 前台服务 -> UDP 8766 自动发现 -> TCP 8765 接收照片 -> ML Kit 条码/OCR 识别 -> 设备库匹配（EquipmentRepository） -> JPEG、SHA-256、photoId 校验 -> MediaStore 写入 Pictures/ROKID2 -> 照片历史、详情、分享和删除 -> 识别结果回传眼镜。

## 模块

- app：手机端 Android App，applicationId 为 com.example.rokidscan，源码 namespace 为 com.workbuddy.rokid2。
- glasses：眼镜端 CUSTOMAPP，包名为 com.workbuddy.rokid2.glasses。
- 手机端和眼镜端最低支持 Android API 31。

## 已实现功能

### 眼镜端

- 接管镜腿物理拍照键，使用 CameraX 拍摄质量为 100 的原始 JPEG。
- 原图保存在眼镜应用专属 Pictures/original 目录。
- UDP 自动发现手机，手机 IP 变化时无需编辑或重新打包 APK。
- .pending 持久化待传队列，支持手机未启动、断网、上传超时和眼镜 App 重启后的恢复。
- 使用 photoId 和 SHA-256 确认上传完整性。
- 阶段1 结果显示：解析手机响应中的 result 字段，在镜片显示绿色维保结果卡片（设备名 / 位置 / 维保 / 下次维保 / 未关闭故障）。

### 手机端

- 前台服务持续监听照片上传和自动发现。
- TCP 8765 接收照片，UDP 8766 响应眼镜发现。
- **阶段2：收到照片后运行 ML Kit 条码扫描 + 中文 OCR，查 EquipmentRepository 设备库，结果回传眼镜。**
- 校验 JPEG、photoId 和 SHA-256，重复上传幂等处理。
- 新照片通过 Android MediaStore 保存到：内部存储/Pictures/ROKID2。
- 保存过程不重新编码、不压缩，系统相册 JPEG 与眼镜发送字节一致。
- "接收"页显示服务状态、局域网地址、发现端口、相册位置和最近照片。
- "照片"页支持日期筛选、状态筛选、缩略图、详情、系统分享和确认删除。
- 新上传照片显示为"已校验"；升级前私有目录照片显示为"历史导入"。
- 手机界面使用固定绿色、金色和中性色主题。

## CXR 状态

CXR 已从手机端完整移除，包括 SDK 依赖、授权流程、会话控制器、调试拍照入口、模拟维保界面和专用 Application。当前照片回传链路不依赖 CXR，也不依赖 Rokid App。

Rokid App 仅用于向眼镜导入或覆盖安装 CUSTOMAPP APK。

## 传输协议

上传路径：POST /api/v1/glasses/photos。

必需请求头：Content-Type=image/jpeg、X-Upload-Token=rokid-scan、X-Filename、X-Photo-Id、X-Image-Sha256、X-Captured-At、X-Device-Id。

成功响应：{"photoId":"...","saved":true,"sha256":"...","duplicate":false,"result":{...}}（result 为可选字段，见下）。

双向结果回传（阶段1已实现）：HTTP 请求-响应模式天然双向，手机在保存照片后于响应 JSON 中附加 `result` 字段，包含模拟维保查询结果（device / maintenance）。眼镜端解析后在镜片显示绿色结果卡片：设备名、位置、维保状态、下次维保、未关闭故障。当前 result 为 Mock 数据，后续阶段将替换为真实识别 SDK 与企业 CMDB/EAM 返回。

- 首次成功上传：HTTP 201。
- 相同 photoId + SHA-256 重试：HTTP 200，duplicate=true。
- 相同 photoId 但内容不同：HTTP 409。
- SHA-256 不一致：HTTP 422，手机不保存照片。

自动发现：眼镜广播 ROKID2_DISCOVER_V1|rokid-scan；手机响应 ROKID2_PHONE_V1|http://手机IP:8765/api/v1/glasses/photos|rokid-scan。

眼镜与手机必须位于同一局域网；企业或访客 Wi-Fi 需要允许客户端互访和 UDP 广播。

## 构建与部署

构建命令：

    .\gradlew.bat :app:assembleDebug :glasses:assembleDebug --offline

构建产物：

- 手机：app/build/outputs/apk/debug/app-debug.apk
- 眼镜：glasses/build/outputs/apk/debug/glasses-debug.apk

部署步骤：

1. 手机安装 app-debug.apk，首次启动并允许通知权限。
2. 确认手机 App 保持运行，前台通知显示照片接收状态。
3. 将 glasses-debug.apk 导入手机的 Rokid App，再导入或覆盖更新到眼镜。
4. 打开眼镜端 CUSTOMAPP，确认自动发现手机地址。
5. 按下镜腿物理键拍照，等待眼镜显示上传成功和 SHA-256 确认。
6. 在手机 App 的“照片”页确认照片标记为“已校验”，并在系统相册 Pictures/ROKID2 中查看。

ADB 检查和覆盖安装：

    adb devices -l
    adb -s <serial> install -r app/build/outputs/apk/debug/app-debug.apk

USB ADB 偶尔会重新枚举，遇到 device not found 时重新执行 adb devices -l；无线 ADB 通常更稳定。

## 交付约定

- 手机端（app）源码有改动：自动 assembleDebug 并用 adb 覆盖安装到测试机 Honor LYN-AN00（序列号 AKAD6R4716002061），无需每次征求确认。
- 眼镜端（glasses）源码有改动：自动 assembleDebug，adb 推送 `N-Glasses-debug.apk` 到手机 `/sdcard/Download/ROKID2/`（N 从 1 起每次递增，删旧编号版），提醒用户在手机文件管理器侧载到眼镜。
- adb 路径：C:/Users/Lenovo/AppData/Local/Android/Sdk/platform-tools/adb.exe；离线构建用 `.\gradlew.bat --offline`。
- 项目无 git 仓库，删除源码前先备份到 `_techdebt_backup_<date>/`。

## 验证结果

- 手机端和眼镜端双模块离线构建成功。
- 手机 TCP 8765 和 UDP 8766 正常监听。
- 上传照片已验证系统相册路径和发送端 SHA-256 一致。
- 幂等重试不会生成重复文件。
- 错误 SHA-256 会返回 HTTP 422 且不保存文件。
- 照片详情、Android 系统分享面板、删除确认和筛选功能已在真机验证。
- 删除测试照片后，App 历史和系统相册同步减少。

完整部署协议和验收清单见 CUSTOMAPP_DEPLOY.md。

## 开发阶段进度

硬约束：绕开 Rokid App。因此排除 CXR-L SDK（需 Rokid App 建立 CXR 会话）与灵珠平台智能体（需「Rokid AI」App 连接眼镜分发）。选定路线：CUSTOMAPP 眼镜端独立 APK + 手机 App 局域网直传 + 第三方识别 SDK（条码/OCR），手机做识别与业务，结果回传眼镜显示。

| 阶段 | 状态 | 核心任务 |
|---|---|---|
| 技术债清理 | ✅ 完成 | 统一 app namespace 为 com.workbuddy.rokid2（applicationId 保留 com.example.rokidscan）；删除死代码模板与孤立 reusable-code/；新增 ProtocolConstantsTest 与 CI 骨架 |
| 阶段1 双向通信 | ✅ 完成 | 手机响应附加 Mock 维保查询结果，眼镜解析显示结果卡片 |
| 阶段2 识别 SDK | ✅ 完成 | Google ML Kit standalone 条码+中文OCR，10台模拟设备库条码匹配 |
| 阶段3 维保查询 | ⏳ 待做 | Mock API（10 台模拟设备/3 类模板）→ 企业 CMDB/EAM |
| 阶段4 巡检流程 | ⏳ 待做 | 巡检模板、判定、拍照关联、离线同步 |

首个 Demo 目标：10 台模拟设备 + 服务器/交换机/UPS 三类巡检模板，跑通“拍标签 → 识别 → 查维保 → 眼镜显示 → 巡检判定 → 异常留证”。

当前仓库优先保证“物理键拍照 -> 原始 JPEG -> 自研 App 相册”的稳定链路，并已在阶段1扩展手机→眼镜结果回传。后续可增加在线状态、上传诊断、照片批量操作、二维码/条码、OCR、设备台账、巡检流程和 Release 正式包。

## 交接

新对话请先读取 NEXT_CHAT_HANDOFF.md 和 CUSTOMAPP_DEPLOY.md，再基于当前 CUSTOMAPP + 局域网直传架构继续开发。