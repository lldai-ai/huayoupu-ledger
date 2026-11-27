# 花有谱 → 个人记账 App 定制方案

> 状态：方案稿（只读研究，不改代码）。基础版本：fork `lldai-ai/huayoupu-ledger`，分支 `master`，HEAD `ea07c24`（Merge verified release 0.5.114 into master），上游 `AldenHe/huayoupu-ledger`，版本 `0.5.114-v6`（versionCode 120），许可证 GPL-3.0-only，353 个跟踪文件。
> 本地 clone：`~/workspace/huayoupu-ledger`（origin = 用户自己的 fork，upstream = AldenHe）。用户账本规则见 `~/workspace/bookkeeping/rules.md`，账本见 `~/workspace/bookkeeping/ledger.md`（只读参考，绝不进仓库）。
> 目标用户：货拉拉司机（漳州云霄/东山一带，瑞驰 EC75 电车），手机华为 Mate40 Pro。

## 0. 目标与底线

- 目标：以花有谱为底，改出只属于用户自己的记账 App，规则与他现在的账本铁律一致：3 个科目、货拉拉结算方式、微信+货拉拉双账户分流、微信余额提醒、3000 元存钱目标。
- 底线：
- 账本数据只放本机，绝不进任何公开仓库；fork 内的提交只含代码，绝不含 `ledger.db`、备份 ZIP、导出的 CSV、截图。
- 代码改动以文本方式推送到用户自己的 fork（`lldai-ai/huayoupu-ledger`）；二进制资产（OCR 的 `.aar`、图标等）已在 fork 里，不要重复推送二进制。
- GPL-3.0 的 `LICENSE`、`NOTICE.md`、`third_party/ocr-runtime/licenses/` 及上游署名一律不动；改动版若公开发布，仍须按 GPL-3.0 开源。
- 只做加法式改动，不重写上游的数据迁移历史（数据库版本只升不改旧迁移）。

## 1. 代码结构地图（实测）

| 层 | 位置 | 说明 |
|---|---|---|
| 构建 | 根 `build.gradle.kts`、 `settings.gradle.kts`、`gradle/wrapper`（Gradle 8.11.1） | AGP 8.9.3、Kotlin 2.1.20；模块 `:app`、`:core`、`:paddle-ocr-sdk`（指向 `.tools/ocr-ab/sdk`，gitignored，clone 里不存在，构建前由脚本按锁定文件拉取并校验） |
| App 配置 | `app/build.gradle.kts` | applicationId `net.ankio.ledger`，compileSdk/targetSdk 36，minSdk 30，Java/Kotlin 21；ABI 由 `ledgerAbi` 参数选 `arm64-v8a` 或 `x86_64` |
| 入口/品牌 | `app/src/main/AndroidManifest.xml`、`app/src/main/res/values/brand.xml`、`app/src/main/res/mipmap-anydpi/ic_launcher.xml`、`.github/branding/` | 显示名“花有谱”在 Manifest 的 label；图标为自适应图标（珊瑚色 `#EE7756` 底 + 前景图 + 单色图）；“花有谱”字样还散在 `permission.js`、导出文件名（`BillReportController`、`LocalExportFile`、备份/CSV/诊断文件名）里 |
| 界面 | `app/src/main/java/net/ankio/ledger/ui/MainActivity.kt`（WebView 容器）、`ui/LedgerWebBridge.kt`（约 45 个 JS 桥方法）、`app/src/main/assets/web/`（`index.html`、`app.js`、`record-experience.js`、`monthly-budget.js`、`account-experience.js` 等） | 界面是 WebView + 原生桥，不是原生 View。改界面主要改 `assets/web` 的 JS/HTML，改数据逻辑主要改 Kotlin；新增功能一般两边都要动 |
| 数据层 | `app/src/main/java/net/ankio/ledger/data/LedgerStore.kt`（SQLiteOpenHelper，版本 14，库名 `ledger.db`） | 表：`records`（金额按分存、方向、商户、分类 TEXT、发生时间、备注、标签、状态 REVIEW/POSTED）、`custom_categories`（主键为方向+名称）、`accounts`、`capture_events`、`refunds`、`merchant_icons`、`record_identities`、`record_deletions`（删除撤销窗口）。统计只计 POSTED 且未删除的记录（`LedgerReadView.kt`） |
| 账户 | `data/LedgerAccount.kt`、`data/AccountPostings.kt`、`data/AccountTransfers.kt` | 账户种类含 `wechat`、`alipay`、`bank`、`cash`、`custom` 及 5 家银行；`AccountPostings` 负责账单与余额的联动调整/冲销；已有微信/支付宝默认账户概念；`AccountTransfers` 已支持账户间转账（提现流程已有，只需让入口更明显） |
| 分类 | `assets/web/app.js`（第 21 行默认 16 个分类；第 391–392 行手动录入的支出/收入分类表；新建草稿默认“餐饮”、手动默认“餐饮/工资”） | 分类**不在数据库里预置**，默认列表写死在 JS 里；`custom_categories` 表只存用户后加的分类；桥 `save()` 里分类为空时默认填“其他” |
| 预算 | `data/MonthlyBudget.kt`（SharedPreferences `monthly_budget`，只存月支出限额 `expense_limit_cents`）、`assets/web/monthly-budget.js` | 首页已有一张月限额卡片（`MonthlyBudget.open()`），桥方法 `setMonthlyBudget`；存钱目标卡可照这个模式抄 |
| 收支录入 | 桥方法 `save(json)`（`LedgerWebBridge.kt` 约第 293 行起） | 接受金额、方向、商户、分类、时间、备注、`accountUid`、标签、待报销标记；无结算方式字段；删除是真删行（`LedgerStore.delete()`，仅在短期撤销窗口内可恢复），不是作废 |
| 导入导出 | `data/LedgerCsvExport.kt`（通用 + 钱迹两种格式）、`data/LedgerCsvImport.kt`、`data/LedgerBackup.kt`（完整 ZIP 备份） | CSV 不导账户和图片；导入不覆盖已有账单 |
| 自动识别 | `capture/PaymentPageMonitor.kt`、`capture/CaptureProcessor.kt`、`capture/PaymentRecognitionQueue.kt`、`capture/ShakeRuntime.kt`、`com/google/android/accessibility/selecttospeak/SelectToSpeakService.kt`、`ocr/LocalOcr.kt` | 无障碍服务读微信/支付宝支付成功页 + 本地 PP-OCRv6 Tiny（ONNX/OpenCV 的 `.aar` 在 `third_party/ocr-runtime/`，约 16M）；只记支出，不记收入 |
| 核心模块 | `core/src/main/kotlin/net/ankio/ledger/core/` | `Direction`（EXPENSE/INCOME）、`Money`、去重、摇一摇检测等 |

## 2. 定制清单（按账本铁律映射）

### (a) 预置 3 个科目（规则 1、规则 3）—— 工作量 S

- 改 `assets/web/app.js`：第 21 行默认分类列表改为 `跑车、生活、家庭往来、待分类`；第 391–392 行手动录入的支出/收入分类表改为只含这 4 项（跑车、生活、家庭往来为支出与往来共用，待分类为兜底）；新建草稿与手动默认分类由“餐饮/工资”改为“生活”；分类图标映射里与交通/购物相关的配色规则相应简化。
- 改 `LedgerWebBridge.kt` 的 `save()`：分类为空时的默认值由“其他”改为“待分类”（与规则 3“不确定的先记待分类”一致）。
- `custom_categories` 表不动；是否在界面上禁用“新增分类”入口以强制 3 科目，见第 6 节待确认问题 4。

### (b) 跑车收入快捷入口（规则 2）—— 工作量 M

- 新增一个“跑车收入”录入页（JS：建议在 `assets/web/` 新增页面脚本并挂到首页入口，或扩展 `record-experience.js` 的手动表单）。字段：
- 结算方式二选一，默认“线上到手”（规则：没说的默认线上到手）；
- 线上到手：只填一个到手价；
- 货到付款：填毛收入 + 扣费，界面实时显示到手价 = 毛收入 − 扣费；
- 商户固定“货拉拉”，分类固定“跑车”，时间默认当前时间（可改，不许编造）。
- 保存走现有桥 `save()` 即可（不改表结构）：
- 线上：1 笔收入（到手价），备注“线上到手”，账户 = 货拉拉；
- 货到付款：2 笔——收入毛收入进微信账户（备注“货到付款 毛 X”），支出扣费进货拉拉账户（商户“货拉拉平台扣费”，备注“货到付款扣费，账单原值，毛 X − 扣费 Y = 到手 Z”）。
- 建议再加一个桥方法（如 `saveHuolalaIncome`，`LedgerWebBridge.kt`），把货到付款的两笔写在同一个同步块/事务里，避免两次 `save()` 之间应用被杀导致只记一半。工作量仍为 M。

#### (b2) 货到付款的扣费必须手填，绝不推算

用户 2026-11-27 特意强调的硬性要求，也是账本铁律原有规矩（扣费只用账单原值）：

- 选“货到付款”时**必须出现扣费输入框**；扣费**必填、无默认值、初始为空**。
- 到手价 = 毛收入 − 手填扣费，仅用于界面实时显示。
- 代码任何位置**不得出现“扣费 = 毛收入 × 15%”或任何按比例推算扣费的逻辑**，也不得用 15% 做提示、占位或示例。
- **不得给扣费设固定默认值**（例如不得预填 6.50 之类的数）。
- 校验：扣费为空、非数字或无效时禁止保存；须满足 `0 ≤ 扣费 ≤ 毛收入`。
- 测试用例（与 2026-11-22 账本实例一致）：毛收入 65、扣费 6.50 → 到手 58.50。
- 回归检查：全仓搜索扣费推算与默认值写法，确保不存在。

### (c) 微信 + 货拉拉双账户与分流规则（规则 9、规则 10）—— 工作量 M

- 首次启动预置两个账户：微信（种类 `wechat`）、货拉拉（种类 `custom`）。目前建表时不预置账户，需新增预置逻辑（建议放在 `LedgerStore.createAccountsAndCategories` 之后、首次建库时执行；余额初始为 0，由用户在账户页按实际报数填写——余额只能由用户报出，应用不得自行编造）。
- 分流（已有 `AccountPostings` 联动，录入时按规则指定 `accountUid` 即可，不改余额逻辑）：
- 线上收入 → 货拉拉账户；货到付款收入 → 微信账户；货到付款扣费 → 从货拉拉账户扣；消费支出 → 微信账户（把微信设为微信渠道默认账户，已有 `setChannelDefault` 机制）。
- 货拉拉提现到微信：`AccountTransfers` + 桥 `saveTransfer` 已有，只需在账户页把“转账/提现”入口做明显。
- 微信余额 < 100 提醒（规则 10）：在首页快照里加微信余额字段（`LedgerWebBridge.buildSnapshot`），余额低于 100 元时在首页显示提示卡“微信余额不足 100 元，记得从货拉拉提现到微信”，附一键跳转账页。余额口径以应用内账户余额为准；用户在微信里报的实际余额仍以他报的为准，出现差额时以对账流程处理（见 (f)）。

### (d) 存钱目标进度卡（目标：一个月内净剩 3000 元）—— 工作量 M

- 照 `MonthlyBudget` 的模式新增 `SavingsGoal`（SharedPreferences，目标金额默认 300000 分、截止日默认 2026-12-19，均可在应用内改）+ 首页卡片（参考 `monthly-budget.js` 的卡片写法）。
- 卡片显示：当前结余（以计入资产的账户余额合计为准）、目标 3000、还差多少、剩余天数、每天需净攒 =（目标 − 当前结余）/ 剩余天数。
- 现状口径：2026-11-26 账本结余 970.40 元，还差 2029.60 元，剩 22 天，约 92 元/天（以账本为准；应用内结余以账户余额合计为准，两者口径一致后应当相等）。
- 桥方法参照 `setMonthlyBudget` 新增 `getSavingsGoal`/`setSavingsGoal`（`LedgerWebBridge.kt`）。

### (e) 改名与换图标（显示名待定，不代选）—— 工作量 S

- 改 `AndroidManifest.xml` 的 `android:label`（“花有谱”→ 新名）；`applicationId`（`app/build.gradle.kts`，现为 `net.ankio.ledger`）建议同步改掉，使其与上游安装包互不冲突、可共存——是否改、改成什么，待确认（见第 6 节问题 1）。
- 图标：替换 `res/drawable-nodpi/huayoupu_icon.png` 前景图、`res/mipmap-anydpi/ic_launcher.xml` 自适应图标、`ic_ledger` 单色图、`res/values/brand.xml` 的珊瑚色（如换主色）；`.github/branding/` 的品牌文档可同步更新（可选）。
- 字样：全仓搜“花有谱”并替换，包括 `permission.js` 的引导文案、导出文件名（账单汇总、备份 ZIP、CSV、诊断 JSON 里的“花有谱-…”前缀）。
- 上游署名与 GPL 文件不动（见第 3 节）。

### (f) 其余铁律的落点

- 规则 4（回执格式“已记 #序号 时间 项目 金额 类别 | 今日已记 N 笔”）：保存成功后在结果卡片/提示里按此格式显示一次。工作量 S。注意：应用成为主账本后，微信语音报账与应用录入并行会有重复记账风险，见第 6 节问题 3。
- 规则 5（结账清单：跑车、生活、往来、现金变化四节顺序）：应用已有统计页与账单汇总导出（PNG/Excel/PDF，`BillReportController`）；新增“今日结账”视图（按日过滤、四节顺序、可核对笔数）为 v1.1，工作量 M。本期先用统计页 + 导出顶替。
- 规则 6（改错不删旧行，追加作废行）：**现有删除是真删行**（`LedgerStore.delete()` 硬删记录并冲销余额，仅短期撤销窗口可恢复），与铁律不符。需新增“作废”状态：记录保留并显示作废标记、不计入统计与余额，另起一行重记。实现要点：记录状态新增作废态（数据库版本 14 → 15 的加法迁移）、`LedgerReadView` 的统计查询排除作废记录、详情页加“作废”按钮。工作量 M。
- 规则 7（汇总只认账本文件）：应用内汇总只认数据库，等价，无需改。
- 规则 8（账本只放本地）：应用本身就是本地离线、无服务器；工作流上要求 fork 为用户名下仓库、提交只含代码（见第 0 节底线）。
- 规则 10 的“9 点总结时顺便问余额”：应用内提示卡覆盖日常提醒；9 点总结仍是 Muse 的定时任务（读 CSV 导出），是否在总结里问余额待用户确认（第 6 节问题 9）。
- 历史数据：现有 `ledger.md` 共 229 行（2026-10-14 起，含 10 月封账段与 11 月流水）。v1 建议以用户报出的微信/货拉拉实际余额作为期初余额、从新版启用日起 fresh start，`ledger.md` 留作档案；如需把历史导进来，需写一次性转换脚本把 `ledger.md` 转成应用通用 CSV 再导入（CSV 导入不导账户和图片，期初余额仍需手动设），工作量 S，列为可选项。

## 3. 必须不动的部分

- 自动记支出全链路：`PaymentPageMonitor`、`CaptureProcessor`、`PaymentRecognitionQueue`、摇一摇（`ShakeRuntime`、核心模块的摇一摇检测）、本地 OCR（`LocalOcr`、PP-OCRv6 Tiny、`third_party/ocr-runtime` 的 `.aar`）。特别注意：无障碍服务类 `SelectToSpeakService` 的完整类名是上游验证过的兼容入口，**绝不能改名或改包路径**。
- 备份与导入导出：`LedgerBackup`（ZIP）、`LedgerCsvExport`（通用 + 钱迹格式）、`LedgerCsvImport`——9 点总结与对账要靠 CSV 导出。
- 许可证与署名：根 `LICENSE`、`NOTICE.md`、`third_party/ocr-runtime/licenses/`、`.github/branding/` 中的上游说明、`app/src/main/assets/licenses/`。
- 数据库迁移历史：只追加新版本迁移，不改写旧迁移；`records` 表已有字段的含义不动。

## 4. 构建工具链验证（实测，2026-11-27）

### 现状

| 工具 | 状态 |
|---|---|
| Java | **未安装**（无 `java` 命令，`JAVA_HOME` 未设；实测 `./gradlew --version` 报错退出） |
| Android SDK / `sdkmanager` | **未安装**（无 `ANDROID_HOME`，无 `~/Android`，无 `/opt/android*`） |
| Node | v24.22.1 可用；npm 可用（CI 用 Node 22，24 应可兼容构建时的资源处理脚本） |
| Python | 3.12.3 可用（CI 用 3.12） |
| 磁盘 | `/home` 剩余约 120G，足够 |
| `prepare-ledger-build.py --help` | 可运行；作用是校验 `third_party/ocr-runtime` 内已入库的原生 `.aar`，再把锁定的 Paddle SDK 源码/模型下载到 gitignored 的 `.tools/ocr-ab`（需联网，按 SHA 校验；离线可用 `--offline` 复用缓存） |

### 构建一次未改动版需要装的东西

- Temurin JDK 21（AGP 8.9.3 + Kotlin 2.1.20 + Java 21 编译选项要求；CI 用 `setup-java` 的 Temurin 21）。
- Android 命令行工具（含 `sdkmanager`），再装 `platform-tools`、`platforms;android-36`、`build-tools;35.0.0`（与 `.github/workflows/android.yml` 一致）。
- Gradle 8.11.1 由 wrapper 自动下载。
- 构建前跑 `python scripts/prepare-ledger-build.py`（可加 `--abi arm64-v8a` 只准备真机 ABI，省下载量）；构建命令与 CI 一致：调试版 `./gradlew -PledgerAbi=x86_64 :app:assembleDebug`（模拟器），真机版 `./gradlew -PledgerAbi=arm64-v8a :app:assembleRelease`。
- 预估新增占用约 2–3GB（JDK 约 200MB、SDK 约 1.5GB、Gradle 约 130MB、`.tools` 下载数百 MB）。

### 两条路比较

- **本机 VM 安装（推荐用于开发迭代）**：一次装好后构建快、可反复调、`--offline` 复用 `.tools` 缓存；缺点是首次安装花时间、占 VM 磁盘。
- **用 fork 里的 GitHub Actions（`android.yml` 已有）**：不用装本机环境，推送即构建；缺点是每次改动都要等 runner、不适合高频调试；且签名步骤只在上游仓库生效，fork 构建出的是未签名 APK（可直接侧载安装，够用；要正式签名需另配 keystore secrets）。
- 建议：本机装一套做日常开发验证；发版用的 arm64 release APK 走 fork 的 Actions（或本机打未签名包直接发用户装）。

> 决定（2026-11-27）：走 fork 的 GitHub Actions 云端打包。本地 Gradle 构建因沙箱禁 Java TCP（daemon 握手失败）暂不可用；fork 的 Actions 已由用户在仓库页面启用。

> 注意：本次研究未安装任何大型工具链（按任务要求先汇报再装）。装之前需用户/主 Agent 确认走哪条路。

## 5. 风险与真机验证项

1. **Mate40 Pro 的系统版本 vs minSdk 30**：本机 `minSdk = 30`（Android 11）。Mate40 Pro 跑鸿蒙，系统上报的 Android API 级别需实测确认；若上报为 29，则装不上，需把 `minSdk` 降到 29 并检查有无用到 API 30+ 的调用。**首装前必须先确认手机的 Android 版本/API 级别**。
2. **华为后台保活**：无障碍服务在华为上可能被杀后台、需开电池优化白名单/自启动/任务锁。应用自带权限引导（`PermissionSetupController`、`DevicePermissionGuidance`），但仍需在 Mate40 Pro 上实测微信支付成功页的自动识别是否稳定。
3. **自动识别只记支出**：货拉拉收入、微信红包、收款均不在自动识别范围，收入靠手动入口（第 2 节 (b)）。
4. **上游更新慢**：作者 2026-11-19 在社区说工作忙、更新会放缓；fork 之后以我们自己维护为主，上游有更新时用 `git fetch upstream` 再合并。
5. **双账本风险**：应用启用后，微信语音报账（Muse 记）与应用录入并行会重复记账，切换时需明确以应用为准（见第 6 节问题 3）。

## 6. 待确认问题（OPEN）

1. **应用显示名**：未定，不代选。另：`applicationId` 是否同步改掉（建议改，使其与上游包互不冲突、可共存；改成什么待定）。
2. **历史数据**：fresh start（以用户报出的微信/货拉拉实际余额为期初余额，启用日起新记，`ledger.md` 留作档案）还是写转换脚本把 `ledger.md`（229 行）导进来？推荐 fresh start。
3. **分工切换**：应用启用后，微信语音报账是否停用、改由应用记账，Muse 只读 CSV 导出做 9 点总结与对账？推荐应用为主账本。
4. **科目锁定**：是否在界面上禁用“新增分类”，强制只用跑车/生活/家庭往来/待分类？
5. **存钱目标可改**：目标金额与截止日是否在应用内可改？推荐可改，默认 3000 元 / 2026-12-19。
6. **作废语义**：实现作废状态（推荐，见 (f)）还是沿用现有删除+短期撤销？
7. **构建路径**：本机装 JDK 21 + Android SDK（约 2–3GB）还是走 fork 的 GitHub Actions？
8. **手机 API 级别**：Mate40 Pro 的鸿蒙版本对应 Android API 级别是多少？（决定 `minSdk` 是否要降）
9. **9 点总结问余额**：是否在每日 9 点总结里顺便问微信余额？（此前待用户确认，应用内提示卡可先行覆盖）

## 7. 实施顺序（v1）

1. 定构建路径（问题 7）→ 装工具链 → 未改动版调试构建通过（先 x86_64，再 arm64-v8a）。
2. 确认手机 API 级别（问题 8）；如需降 `minSdk`，先做兼容检查。
3. 改名换图标（问题 1 定名后）+ `applicationId`。
4. 预置 3 科目 + `save()` 默认分类改为待分类。
5. 预置微信/货拉拉账户 + 渠道默认 + 提现入口。
6. 跑车收入入口（含 (b2) 必做扣费手填项）+ 原子化桥方法。
7. 微信余额 < 100 提醒卡。
8. 存钱目标卡。
9. 作废状态。
10. 回执格式 + CSV 导出核对（Muse 总结流程）。
11. Mate40 Pro 真机安装测试：无障碍保活、微信支付自动识别、摇一摇补录、备份恢复。
12. 启用日定为新账本起点（问题 2、3 确认后），期初余额按用户报数填入。

---

*本方案只读研究，未改任何代码，未提交，未推送。*
