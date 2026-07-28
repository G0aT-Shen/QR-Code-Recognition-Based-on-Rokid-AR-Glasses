# ROKID2 项目交接摘要

更新时间：2026-07-28（项目阶段性交付归档）

## 项目目标

通过 Rokid 眼镜镜腿物理按键拍照，将眼镜 CameraX 生成的原始 JPEG 直接回传到自研 Android 手机 App，不经过 Rokid App 的照片接收链路。

Rokid App 当前只用于向眼镜导入或覆盖安装眼镜端 CUSTOMAPP APK。运行时拍照、传输、校验和保存均由自研眼镜 APK 与手机 APK 完成。

## 当前模块

- `app`：手机端 Android App，`namespace` 已统一为 `com.workbuddy.rokid2`（与源码包一致）；`applicationId` 仍为 `com.example.rokidscan` 以保留覆盖安装与历史数据。
- `glasses`：眼镜端 CUSTOMAPP，包名 `com.workbuddy.rokid2.glasses`。
- 手机端与眼镜端均要求 Android 12（API 31）或更高。

## 已完成能力

### 眼镜端

- 接管镜腿物理按键。
- 使用 CameraX 拍摄 JPEG，质量参数为 100。
- 原始照片保留在眼镜应用专属 `Pictures/original` 目录。
- 使用 UDP 自动发现手机，不需要在眼镜端编辑 IP。
- 使用持久化 `.pending` 队列处理手机离线、网络中断和上传超时。
- 每张照片带唯一 `photoId`、拍摄时间、设备 ID 和 SHA-256。
- 只有手机确认 `saved=true` 且返回的 SHA-256 一致后，才清除待传标记。

### 手机端

- 前台服务持续运行，退到后台后仍可接收照片。
- TCP `8765` 接收 JPEG 上传。
- UDP `8766` 响应眼镜自动发现。
- 校验 JPEG、`photoId` 和 SHA-256。
- 相同 `photoId + SHA-256` 重试时幂等确认，不生成重复照片。
- 新照片通过 MediaStore 保存到系统相册：

      内部存储/Pictures/ROKID2

- 保存时不重新编码、不压缩，系统相册 JPEG 与眼镜发送字节完全一致。
- 照片页支持日期筛选、完整性筛选、缩略图、详情、系统分享和确认删除。
- 升级前的私有目录照片显示为“历史导入”；新上传且校验通过的照片显示为“已校验”。

## 手机界面现状

手机 App 已完成界面重构：

- “接收”页按接收状态、连接信息、最近照片组织。
- 显示当前手机接收地址、UDP 发现端口和相册位置。
- 启动后自动加载已有的最新照片，不必等待下一次上传。
- “照片”页使用“时间”和“状态”两组筛选。
- 卡片、空状态、照片详情和删除确认已统一样式。
- 使用固定绿色、金色和中性色主题，不再使用默认紫色动态取色。

## CXR 状态

手机端 CXR 已完整删除，包括：

- `com.rokid.cxr:client-l:1.0.4` 依赖。
- CXR 授权、会话、拍照和物理键调试入口。
- `CxrSessionController`。
- 模拟维保自定义眼镜界面。
- CXR 专用 `Rokid2Application`。
- Rokid Maven 仓库配置。

当前运行时链路不依赖 CXR，也不依赖 Rokid App。

## 传输协议

眼镜上传请求：

    POST /api/v1/glasses/photos
    Content-Type: image/jpeg
    X-Upload-Token: rokid-scan
    X-Filename: ROKID_yyyyMMdd_HHmmss_SSS.jpg
    X-Photo-Id: UUID
    X-Image-Sha256: 64 位十六进制 SHA-256
    X-Captured-At: ISO-8601
    X-Device-Id: Android ID

成功响应：

    {"photoId":"...","saved":true,"sha256":"...","duplicate":false}

状态约定：

- 首次成功上传：HTTP 201。
- 幂等重试成功：HTTP 200，`duplicate=true`。
- 相同 photoId 但内容不同：HTTP 409。
- SHA-256 不一致：HTTP 422，不保存照片。

自动发现：

    眼镜广播：ROKID2_DISCOVER_V1|rokid-scan
    手机响应：ROKID2_PHONE_V1|http://手机IP:8765/api/v1/glasses/photos|rokid-scan

## 构建产物

手机 APK：

    E:/workbuddy/ROKID2/app/build/outputs/apk/debug/app-debug.apk

眼镜 APK：

    E:/workbuddy/ROKID2/glasses/build/outputs/apk/debug/glasses-debug.apk

眼镜版本：`1.2`，`versionCode 3`。

离线构建命令：

    .\gradlew.bat :app:assembleDebug :glasses:assembleDebug --offline

## 已完成验证

- 手机 APK 和眼镜 APK 双模块离线构建成功。
- 手机端 TCP `8765` 处于 LISTEN 状态。
- 手机端 UDP `8766` 正常监听。
- 测试照片成功保存到 `/sdcard/Pictures/ROKID2`。
- 发送端与手机相册文件 SHA-256 一致。
- 错误 SHA-256 返回 HTTP 422，手机不保存文件。
- 幂等重试不生成重复文件。
- 手机照片详情、分享面板和删除确认可用。
- 删除后 App 记录与系统相册文件同步移除。
- 日期和完整性筛选结果正确。
- 移除 CXR 后照片接收服务与历史照片仍正常。
- 最终手机 APK 已覆盖安装到测试手机，原有照片数据未清除。

## ADB 环境

ADB 路径：

    C:/Users/Lenovo/AppData/Local/Android/Sdk/platform-tools/adb.exe

测试手机：Honor `LYN-AN00`。

最近使用过的连接：

    AKAD6R4716002061
    adb-AKAD6R4716002061-NrYHb1 (2)._adb-tls-connect._tcp

USB ADB 偶尔会重新枚举导致短暂 `device not found`，无线 ADB 通常更稳定。执行安装前先运行：

    adb devices -l

覆盖安装手机 APK不会清除历史数据：

    adb -s <serial> install -r app/build/outputs/apk/debug/app-debug.apk

## 关键源文件

手机端：
- `app/src/main/java/com/workbuddy/rokid2/MainActivity.kt`：手机界面、广播接收、照片分享和删除。
- `app/src/main/java/com/workbuddy/rokid2/transfer/PhotoReceiverService.kt`：手机前台接收服务。
- `app/src/main/java/com/workbuddy/rokid2/transfer/PhotoReceiverServer.kt`：HTTP/JPEG 接收、校验、幂等处理、**识别调度与结果JSON构建**。
- `app/src/main/java/com/workbuddy/rokid2/transfer/PhotoHistoryRepository.kt`：MediaStore、历史元数据、解码、分享和删除。
- `app/src/main/java/com/workbuddy/rokid2/transfer/PhoneDiscoveryServer.kt`：UDP 自动发现。
- `app/src/main/java/com/workbuddy/rokid2/recognition/PhotoAnalyzer.kt`：**识别编排器（条码优先→OCR降级→设备库匹配）**
- `app/src/main/java/com/workbuddy/rokid2/recognition/BarcodeAnalyzer.kt`：**ML Kit 全格式条码扫描**
- `app/src/main/java/com/workbuddy/rokid2/recognition/OcrAnalyzer.kt`：**ML Kit 中文OCR**
- `app/src/main/java/com/workbuddy/rokid2/recognition/EquipmentRepository.kt`：**10台模拟设备库（替换为真实数据即完成阶段3）**
- `app/src/main/java/com/workbuddy/rokid2/recognition/AnalysisResult.kt`：识别结果数据类

眼镜端：
- `glasses/src/main/java/com/workbuddy/rokid2/glasses/MainActivity.kt`：眼镜端物理键、CameraX、上传队列、**结果解析与卡片显示**。
- `CUSTOMAPP_DEPLOY.md`：部署步骤与完整协议说明。

## 技术债清理（2026-07-28）

已完成一轮技术债清理，构建仍保持双模块离线可编译：

- 统一 `app` 的 `namespace` 为 `com.workbuddy.rokid2`（与源码包一致），`applicationId` 维持 `com.example.rokidscan` 不变，避免影响测试机覆盖安装与历史照片数据。
- 删除未启用的默认模板源码 `app/src/main/java/com/example/rokidscan/`（Hello Android 模板 Activity 与未使用的 ui/theme）。
- 删除已废弃的 CXR 路线遗留 `reusable-code/`（未被 `settings.gradle.kts` 包含）及 `REUSE_INTEGRATION.md`。
- 替换无价值的模板测试，新增 `app/src/test/.../ProtocolConstantsTest.kt` 协议契约单测（JVM，无需 Android）。
- 新增 `.github/workflows/android.yml` CI 骨架（JDK17 + 缓存 + assembleDebug + testDebugUnitTest）。
- 同步更新广播 action 常量与 FileProvider 授权串为 `com.workbuddy.rokid2.*`（Manifest 与 `MainActivity.kt` 两处一致）。
- 以上被移除项已备份至 `_techdebt_backup_2026-07-28/`，项目无 git，误删可从此恢复。

剩余待办（未在本轮处理）：release 签名配置、真实眼镜端到端回归验收、可观测性与诊断日志、照片批量操作。

## 新对话建议起点

新对话可直接读取本文件和 `CUSTOMAPP_DEPLOY.md`，当前项目状态：

- ✅ 阶段1 双向通信 + 结果回传
- ✅ 阶段2 ML Kit 条码/OCR 识别 + 10台模拟设备库
- ⏳ 阶段3 替换 EquipmentRepository 为真实 CMDB/EAM 数据
- ⏳ 阶段4 巡检模板、判定、拍照关联、离线同步

接手重点：将 `EquipmentRepository.kt` 中的10台模拟设备替换为真实设备数据（资产编号、名称、维保信息），即可完成阶段3。

开始新对话时可直接说明：

> 请先读取 `NEXT_CHAT_HANDOFF.md` 和 `CUSTOMAPP_DEPLOY.md`，基于当前 CUSTOMAPP + 局域网直传 + ML Kit 识别架构继续开发。
