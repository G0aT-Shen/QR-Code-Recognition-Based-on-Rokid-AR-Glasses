# ROKID2

Rokid 眼镜 CUSTOMAPP + Android 手机 App，局域网照片回传 + 设备条码/OCR 识别 + 维保查询。

**不依赖 Rokid App / CXR 运行。**

## 核心链路

```
眼镜拍照 (CameraX JPEG 100)
  → TCP 8765 直传
  → 手机 ML Kit 条码/OCR 识别
  → EquipmentRepository 设备匹配
  → JPEG 落盘 MediaStore Pictures/ROKID2
  → 识别结果 HTTP 响应回传眼镜
  → 眼镜显示绿色结果卡片
```

## 模块

| 模块 | 包名 | applicationId |
|---|---|---|
| app（手机） | com.workbuddy.rokid2 | com.example.rokidscan |
| glasses（眼镜） | com.workbuddy.rokid2.glasses | com.workbuddy.rokid2.glasses |

最低 API 31。

## 已实现

### 眼镜端

- 镜腿物理键接管，CameraX 拍摄质量 100 的 JPEG
- 发现机制：UDP 广播（优先）→ TCP 子网并行扫描（降级）→ 每 30 秒后台自动重试
- .pending 离线持久化队列，断网/重启可恢复
- photoId + SHA-256 端到端校验
- HTTP 响应解析，镜片显示绿色结果卡片：设备名/位置/维保/故障/条码值
- 透明方框按钮 UI，选中时高亮

### 手机端

- connectedDevice 前台服务：TCP 8765 接收、UDP 8766 自动发现
- ML Kit 条码扫描 + 中文 OCR 识别
- 10 台模拟设备库（4 服务器 + 3 交换机 + 3 UPS）
- **身份证原则**：条码 = 设备唯一标识，精确匹配 assetId/serialNumber，扫到但库里没有 = "设备库中无此编号"，绝不用 OCR/模糊匹配降级
- MediaStore 原样落盘，不重编码不压缩
- 照片管理：日期/状态筛选、缩略图、详情、系统分享、删除
- WiFi 优先 IP 选择 + 首次缓存，避免双网卡返回错误地址

## 传输协议

| 端口 | 用途 |
|---|---|
| TCP 8765 | 照片上传 `POST /api/v1/glasses/photos` |
| UDP 8766 | 自动发现 |

上传请求头：`X-Upload-Token: rokid-scan`、`X-Filename`、`X-Photo-Id`、`X-Image-Sha256`、`X-Captured-At`、`X-Device-Id`。

响应码：201 首次成功 / 200 重复幂等 / 409 photoId 冲突 / 422 SHA-256 不一致。

## 构建

```bash
.\gradlew.bat :app:assembleDebug :glasses:assembleDebug --offline
```

产物：`app/build/outputs/apk/debug/app-debug.apk`、`glasses/build/outputs/apk/debug/glasses-debug.apk`

CI：`.github/workflows/android.yml`（JDK 17 + assembleDebug + testDebugUnitTest）

## 部署

1. 手机安装 app-debug.apk，允许通知权限
2. 确认前台通知显示 TCP 8765 监听中
3. 眼镜 APK 通过 Rokid App 侧载到眼镜
4. 眼镜启动后自动发现手机（UDP → TCP 扫描），无需手动配 IP
5. 按镜腿拍照，眼镜显示设备维保结果

## 开发阶段

| 阶段 | 状态 | 内容 |
|---|---|---|
| 技术债清理 | ✅ | namespace 统一、死代码删除、CI 骨架、协议单测 |
| 阶段1 双向通信 | ✅ | 手机 Mock 维保回传、眼镜结果卡片 |
| 阶段2 识别 SDK | ✅ | ML Kit 条码 + 中文 OCR、10 台设备库、严格身份证匹配 |
| 阶段3 维保查询 | ⏳ | 替换 Mock 为真实 CMDB/EAM |
| 阶段4 巡检流程 | ⏳ | 巡检模板、判定、拍照关联、离线同步 |

## License

MIT — 详见 [LICENSE](./LICENSE)。
