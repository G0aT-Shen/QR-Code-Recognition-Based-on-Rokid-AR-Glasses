# Rokid 眼镜端 CUSTOMAPP 部署与传输协议

## 模块

- app：手机端应用，前台服务持续监听照片上传和 UDP 自动发现。
- glasses：眼镜端独立 Android APK，接管镜腿物理键，CameraX 拍摄原始 JPEG。
- 运行时照片链路不经过 Rokid AI App；Rokid AI App 仅用于开启 ADB或导入眼镜 APK。

## 当前版本

- 手机 APK：app/build/outputs/apk/debug/app-debug.apk
- 眼镜 APK：glasses/build/outputs/apk/debug/glasses-debug.apk
- 眼镜版本：1.2，versionCode 3
- 手机 Download 副本：ROKID2-glasses-debug-v1.2.apk

## 自动发现

眼镜与手机必须在同一局域网。

1. 手机前台服务监听 UDP 8766。
2. 眼镜广播：ROKID2_DISCOVER_V1|rokid-scan
3. 手机返回：ROKID2_PHONE_V1|http://手机IP:8765/api/v1/glasses/photos|rokid-scan
4. 眼镜保存返回地址。手机 IP 变化后会自动重新发现，无需重新打包 APK。

部分企业或访客 Wi-Fi 会隔离客户端并屏蔽广播，此时需要允许同一 Wi-Fi 设备互访。

## 照片上传协议

    POST /api/v1/glasses/photos
    Content-Type: image/jpeg
    X-Upload-Token: rokid-scan
    X-Filename: ROKID_yyyyMMdd_HHmmss_SSS.jpg
    X-Photo-Id: UUID
    X-Image-Sha256: 64位十六进制SHA-256
    X-Captured-At: ISO-8601
    X-Device-Id: Android ID

手机成功响应：

    {"photoId":"...","saved":true,"sha256":"...","duplicate":false}

相同 photoId 和 SHA-256 重试时返回 duplicate=true，不再生成重复文件。相同 photoId 但内容不同返回 HTTP 409；哈希不一致返回 HTTP 422。

## 眼镜待传队列

每次 CameraX 落盘后，眼镜在同一目录创建 .pending 元数据文件。只有手机返回 saved=true 且 SHA-256 与眼镜一致后，才删除 .pending 标记。

因此以下场景不会丢失任务：

- 手机 App 暂未启动
- 手机 IP 变化
- Wi-Fi 临时断开
- 上传超时
- 眼镜 App 被关闭后重新打开

原始 JPEG始终保留在眼镜应用专属 Pictures/original 目录。

## 手机后台接收

手机使用 connectedDevice 类型前台 Service。首次打开手机 App 后，退到后台仍保持：

- TCP 8765：照片上传
- UDP 8766：自动发现
- 常驻通知：显示接收状态

用户强制停止应用或系统撤销前台服务权限后，需要重新打开手机 App。

## 手机相册与照片管理

手机验证 JPEG 格式和 SHA-256 后，通过 Android MediaStore 将眼镜上传的原始字节写入系统相册：

    内部存储/Pictures/ROKID2

保存过程不重新编码、不压缩照片，系统相册中的 JPEG 与眼镜发送的 JPEG 字节完全一致。上传先写入临时文件，校验和相册保存成功后删除临时文件。

手机 App 的“照片”页提供：

- 按全部、今天、7 天筛选接收日期。
- 按全部状态、已校验、历史导入筛选完整性状态。
- 查看缩略图、原图尺寸、文件大小、接收时间、拍摄时间、设备 ID、photoId 和 SHA-256。
- 通过 Android 系统分享面板分享照片。
- 经二次确认后，同时从系统相册和 App 历史记录中删除照片。

新接收并完成 SHA-256 校验的照片标记为“已校验”。升级前保存在 App 私有目录中的照片仍可浏览，并标记为“历史导入”。
## 构建

    .\gradlew.bat :app:assembleDebug :glasses:assembleDebug --offline

## 更新眼镜

在手机 Rokid App 中导入：

    内部存储/Download/ROKID2-glasses-debug-v1.2.apk

选择覆盖更新。启动后应看到“自动查找手机”和“待传：0 张”，不再需要编辑 IP。

## 验收

1. 打开手机 App，允许通知，确认后台接收服务运行。
2. 在眼镜安装并打开 1.2。
3. 眼镜应自动显示手机当前 HTTP 地址。
4. 单击镜腿物理键。
5. 眼镜显示拍照、加入待传队列、回传成功和 SHA-256 已确认。
6. 手机显示 photoId、SHA-256、原始字节数和照片预览。
7. 关闭手机 Wi-Fi 后拍照，眼镜待传数应增加；恢复网络和手机服务后选择“重试全部待传照片”，队列应归零。
8. 连续按键拍摄 10 张，手机文件数应增加 10，且没有重复 photoId。
9. 打开手机 App 的“照片”页，确认新照片显示为“已校验”，且系统相册的 ROKID2 相册中可见同名照片。
10. 打开照片详情，确认元数据完整；点击“分享”应出现 Android 系统分享面板。
11. 删除测试照片并确认后，App 照片数量和系统相册文件应同时减少。

## 已验证

- 两个模块离线构建成功。
- 手机退到后台后 TCP 8765、UDP 8766 和前台服务持续运行。
- UDP 自动发现返回正确手机地址。
- 首次上传返回 HTTP 201。
- 相同 photoId 重试返回 HTTP 200、duplicate=true，只保留一份文件。
- 发送端与手机文件 SHA-256 一致。
- 错误 SHA-256 返回 HTTP 422，手机不保存文件。
- 新上传照片已保存到系统相册 Pictures/ROKID2，MediaStore 文件与发送端 SHA-256 一致。
- “已校验”与“历史导入”筛选结果正确。
- 照片详情完整显示接收时间、拍摄时间、尺寸、大小、设备 ID、photoId 和 SHA-256。
- 系统分享面板能够识别并分享 JPEG。
- 删除确认后，测试照片同时从 App 历史和系统相册移除，照片总数同步更新。

眼镜 1.2 的自动发现与离线队列仍需在眼镜覆盖更新后进行真机验收。