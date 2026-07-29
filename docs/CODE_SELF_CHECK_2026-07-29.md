# ROKID2 代码自检报告

> **状态注记（2026-07-29 后续）**：本次自检发现的"人脸方向未落地"**不作为待办**——项目已决定维持现有条码/OCR 设备巡检系统，放弃公安人脸识别方向。原人脸设计文档已归档至 `_archived_face_plan_2026-07-29/`。报告其余内容（编译/测试/静态扫描结论）仍然有效。

- **自检日期**：2026-07-29
- **自检人**：WorkBuddy 自动静态 + 编译自检
- **范围**：`app`（手机端）、`glasses`（眼镜端 CUSTOMAPP）两模块

## 一、自检清单与结论速览

| 检查项 | 方法 | 结果 | 说明 |
|---|---|---|---|
| 编译自检 | `assembleDebug`（离线） | ✅ 通过 | 双模块 `BUILD SUCCESSFUL` |
| 测试自检 | `testDebugUnitTest`（离线） | ⚠️ 通过但无效 | 唯一测试为"假契约测试" |
| 低级坏味道 | grep `printStackTrace`/`TODO`/空 `catch` | ✅ 无 | 源码表面整洁 |
| 资源关闭 | 读 `PhotoReceiverServer` | ✅ 规范 | 均用 Kotlin `use{}` |
| 协议常量一致性 | grep token/Magic | ⚠️ 重复硬编码 | 两端各写一份，无共享模块 |
| JSON 构造安全 | 读 `buildResultJson` | ⚠️ 隐患 | device 字段未转义 |
| 架构一致性 | 全仓搜索人脸类 | ❌ 严重不一致 | 人脸方向 0 落地，仅文档有设计 |

---

## 二、编译自检 ✅

- **首次尝试失败，但与代码无关**：报错 `fileHashes.lock 拒绝访问`，日志显示有 `2 busy + 1 stopped` 残留 Gradle daemon。`gradlew --stop` 停掉 3 个 daemon 后重试，**`BUILD SUCCESSFUL in 14s`，72 个任务 up-to-date**。
- **结论**：当前源码可编译，app + glasses 离线构建均通过。

## 三、测试自检 ⚠️

- `:app:testDebugUnitTest` 执行成功，`BUILD SUCCESSFUL`。
- **但：唯一测试 `ProtocolConstantsTest.kt` 是"假契约测试"**，其断言为 `assertEquals("rokid-scan", "rokid-scan")` 与文件名/SHA-256 正则匹配。即使将来协议常量被改错，它**也不会失败**，无法起到护栏作用。
- 文档规划的 `MockFaceApiClientTest`、`FaceCheckIntegrationTest`、`:protocol` 模块测试**均未创建**。
- **结论**：测试框架能跑、用例通过，但无实际防护价值。

## 四、静态风险扫描

### 4.1 基础扫描 ✅
- 无 `printStackTrace`、无 `TODO/FIXME/XXX/HACK/NotImplementedError`、无空 `catch` 块。

### 4.2 资源管理 ✅
- `PhotoReceiverServer.handle()` 使用 `socket.use{}`、`temporary.outputStream().buffered().use{}`、`file.inputStream().buffered().use{}`，均走 Kotlin 自动关闭，无流/连接泄漏；异常分支也 `temporary?.delete()` 清理。

### 4.3 中风险项 ⚠️

**R1 — 协议常量两端重复硬编码（易漏改）**
- `rokid-scan` token：`app/.../PhotoReceiverServer.kt:291` 与 `glasses/.../MainActivity.kt:485` 各一份。
- `ROKID2_DISCOVER_V1` / `ROKID2_PHONE_V1` Magic：`app/.../PhoneDiscoveryServer.kt:54-55` 与 `glasses/.../PhoneDiscoveryClient.kt:61-62` 各一份。
- 无共享 `:protocol` 模块。若要升级到文档规划的 V2 / `rokid-fr-v1`，**必须两端同步改 2 处**，极易漏改导致互通失败。

**R2 — `buildResultJson` 手写 JSON 拼接（潜在注入）**
- OCR 文本做了转义，但 `device` 字段（name/brand/assetId/room 等）直接字符串拼接进 JSON，**未转义**。当前 10 台 Mock 设备数据为安全字符串，不触发；一旦接入真实 CMDB/EAM（含引号、反斜杠、换行等），会破坏响应 JSON。建议改用 `org.json` / Gson / Moshi 统一序列化。

**R3 — `localAddress()` 多网卡取值（低概率误选）**
- 取第一个 site-local IPv4 地址，单网卡手机通常正常；多网卡/热点场景可能选错网卡地址。优先级低。

---

## 五、架构一致性自检 ❌（重点）

**核心发现：文档/规划与源码严重不一致，人脸识别方向处于"零实现"状态。**

| 规划/工作记忆声称 | 源码实际情况 |
|---|---|
| 转向"公安人脸识别"，新增 `FaceCheckOrchestrator` | ❌ 未找到，旧 `PhotoAnalyzer`（条码/OCR）仍被调用 |
| 新增 `FaceApiClient` 接口 + `MockFaceApiClient` | ❌ 未找到，仅出现在 `docs/` 设计草图 |
| 新增 `FaceCheckResult` 等人脸数据模型 | ❌ 未找到 |
| 新增 `:protocol` 共享模块 | ❌ `settings.gradle.kts` 仅 `:app`/`:glasses` |
| Token 升级 `rokid-scan` → `rokid-fr-v1`，Magic V1 → V2 | ❌ 仍为 `rokid-scan` / V1 |
| AES-256-GCM 加密层（T12） | ❌ 未找到 |
| 人脸结果卡片 UI | ❌ 眼镜端仍显示设备巡检卡片 |

- 全仓源码中，`Face*` 系列类仅在 `docs/PRD-Rokid2-FaceRecognition.md` 与 `docs/Architecture-Rokid2-FaceRecognition.md` 的设计片段里出现，**源码 0 命中**。
- 当前真实运行链路仍是上一代"条码扫描 + 中文 OCR + 10 台 Mock 设备库匹配"巡检系统。

---

## 六、结论与建议

**健康度**：当前代码可编译、可测、无低级坏味道；资源管理规范。最大风险不在质量，而在**"人脸方向以为已做、实际未做"的认知偏差**。

**建议（按优先级）**：

1. **【高】澄清人脸落地状态**：确认是要按 `docs/Architecture-Rokid2-FaceRecognition.md` 真做 T1–T11（建 `:protocol`、实现 `Face*` 类与 `MockFaceApiClient`，并两端同步升级 token/Magic 到 V2），还是维持现有条码/OCR 巡检系统。两者不能含糊并存。
2. **【中】修复 R1**：抽出 `ProtocolConstants` 到共享 `:protocol` 模块（或至少单点定义），消除 token/Magic 双份硬编码。
3. **【中】修复 R2**：用 JSON 库替换 `buildResultJson` 手写拼接，杜绝 JSON 注入。
4. **【中】升级测试**：`ProtocolConstantsTest` 改为断言实际常量引用；补齐 `MockFaceApiClientTest` 等。
5. **【低】R3** 多网卡地址选择可后续优化。

> 本次自检**未修改任何源码**，仅做只读检查与编译/测试验证。如需我直接落地上述修复（尤其是 R1/R2 或启动人脸 T1–T11），请确认。
