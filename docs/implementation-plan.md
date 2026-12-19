# life-timeline 实施计划

> 分两阶段交付：**第一阶段只做 PC 端**（服务端 + Web 前端 + 飞书提醒 + 节假日 + 发票 + Docker 部署）；**第二阶段做 Android 端**（配对连接、离线可写、一键同步）。
> 第一阶段的数据模型与写接口为第二阶段预留好（UUID 主键、`rev`、`edited_at`、`deleted_at`、`change_log`），避免二次迁移。

---

## 1. 范围与非目标

### 第一阶段（PC 端）范围

| 模块 | 内容 |
| --- | --- |
| 服务端 | FastAPI 单容器单端口，REST API + 托管前端静态资源 + 每日 09:00 定时任务 |
| 账号 | 单账号；`.env` 初始密码首次启动落库；登录限速；HttpOnly Cookie 会话；网页改密 |
| 人生时间线 | 首页：事件与发票按时间混排，筛选、搜索、快速新建 |
| 事件 | 生日/证件/车辆保养/纪念日/自定义分类；阳历与农历可选；重复规则；提前 N 天提醒；完成/逾期 |
| 日历 | 月视图： holidays 「休 / 班」标记、事件圆点、点击看当日事项 |
| 发票 | 轻归档（标题、可选金额、可选开票日期、可选备注）+ 一票多图（≤5 张）、20MB 上限、PNG/JPEG 魔数校验、服务端 800px 缩略图、灯箱预览、替换/删除 |
| 节假日 | 每周从 `NateScarlet/holiday-cn` 拉当年 + 次年；手动同步；粘贴 JSON 兜底；休/班落库 |
| 飞书提醒 | 群机器人 webhook（支持加签）；每日 09:00 聚合一条卡片：今日到期 / 提前窗口内 / 已逾期 / 临近节假日；发送日志；手动「立即发送」与「发送测试」 |
| 部署 | `docker-compose.yml`（只起应用）、多阶段 `Dockerfile`、`.env.example`、MySQL 5.7 建库建账号 SQL、README |

### 非目标（本阶段不做，后续也不做）

- 不做 OCR、不做里程保养、不做多用户/共享、不做移动端本地推送、不做报销税务字段
- 第二阶段不做后台自动同步（同步只由“一键同步”按钮触发）、不做 Android 本地通知

---

## 2. 总体架构

```
                 ┌──────────────────────── NAS / 常开主机（Docker） ────────────────────────┐
 PC 浏览器 ──TLS──► 反代(你自备) ──► app 容器 :9080 ─┬─ FastAPI：/api/* + 托管 Vue 构建产物       │
 （公网域名映射）                                     ├─ APScheduler：每日 09:00 汇总；每周拉节假日  │
                                                     ├─ 上传卷 life-uploads：原图 + 缩略图         │
                                                     └─ PyMySQL ──► 外部 MySQL 5.7（你提供连接）    │
                 └────────────────────────────────────────────────────────────────────────────┘
                                  │ HTTPS 出站：飞书群机器人 webhook、GitHub holiday-cn
 安卓 App（第二阶段）──HTTPS──► 同一 app 容器的 /api/app/*（设备令牌鉴权、同步、图片）
```

- 同一端口、同源：`/api/*` 为接口，其余路径回落 `index.html`（Vue Router history 模式）。
- 时区统一 `Asia/Shanghai`，所有时间戳按本地时间存储；日期类字段用 `DATE`，时间戳用 `DATETIME(3)`。

---

## 3. 技术栈定稿

| 层 | 选型 | 说明 |
| --- | --- | --- |
| 后端 | Python 3.12、FastAPI、SQLAlchemy 2、PyMySQL、Alembic（或启动幂等建表）、Pillow、APScheduler、httpx、bcrypt | 与 `xld-ledger` 同风格；不引入 ORM 之外的重量级依赖 |
| 农历 | `lunar-python`（6tail） | 仅后端使用；接口直接返回公历日期与农历展示文案 |
| 前端 | Vue 3 + Vite + TypeScript + Pinia + Vue Router + **Naive UI** + Tailwind CSS + dayjs + Axios | Naive UI 自带日历、时间线、图片预览（缩放/旋转）、上传、抽屉等；Tailwind 做布局与“年轻化”视觉 |
| 构建 | `node:20-alpine` 构建前端 → `python:3.12-slim` 运行后端 | 多阶段 Dockerfile，单镜像单容器 |
| 数据库 | **外部 MySQL 5.7**，凭据走 `.env` | 5.7 兼容写法见 §4.2 |
| 安卓（二期） | Kotlin + Jetpack Compose + Room + Retrofit/OkHttp + Coil + DataStore + Keystore；minSdk 26 | Android Studio 本地编译 APK |

---

## 4. 数据模型（MySQL 5.7）

### 4.1 表清单

所有业务表统一：`ENGINE=InnoDB`、`utf8mb4 / utf8mb4_general_ci`、UUID 主键 `CHAR(36) CHARACTER SET ascii`（手机离线也能先生成同一 ID）。

| 表 | 关键字段 | 说明 |
| --- | --- | --- |
| `users` | id, username, password_hash, created_at, updated_at | 单账号；首次启动用 `APP_PASSWORD` 初始化 |
| `sessions` | id, token_hash, user_id, user_agent, ip, expires_at, last_seen_at | PC 浏览器会话；改密/退出全部设备时清空 |
| `categories` | id, name, sort_order, is_preset, created_at, updated_at | 预置：生日/证件/车辆保养/纪念日/其他；可改名、可新增 |
| `events` | id, title, category_id, calendar_type(`solar`/`lunar`), lunar_month, lunar_day, lunar_is_leap, next_due_date DATE, repeat_unit(`none`/`day`/`month`/`year`), repeat_interval, repeat_mode(`fixed_schedule`/`after_completion`), lead_days, note, last_completed_at, rev, edited_at, created_at, updated_at, deleted_at | `next_due_date` 为物化的“本周期到期日”（农历项在创建/完成时由后端换算写入）；一次性事件 repeat_unit=none |
| `event_logs` | id, event_id, action(`complete`/`edit`), happened_at, from_due_date, to_due_date | 完成历史（可选展示） |
| `invoices` | id, title, amount DECIMAL(10,2) NULL, invoice_date DATE NULL, note, rev, edited_at, created_at, updated_at, deleted_at | 轻归档字段 |
| `invoice_images` | id, invoice_id, sort_order, sha256, mime, size_bytes, width, height, file_path, thumb_path, uploaded(0/1), created_at, updated_at, deleted_at | 物理文件在卷内，库只存相对路径；`sha256` 用于缓存失效（`?v=`）与幂等上传 |
| `holidays` | date DATE PK, name, is_off_day TINYINT, year SMALLINT | 休息日 `is_off_day=1`、调休上班 0 |
| `holiday_sync_logs` | id, year, status, message, fetched_at | 同步记录与失败原因 |
| `app_settings` | k VARCHAR(191) PK, v TEXT, updated_at | 飞书 webhook / secret / 开关、临近节假日天数(默认7)、默认提前天数(默认7) |
| `notification_logs` | id, type(`daily_digest`/`test`), biz_date DATE, payload TEXT, status(`success`/`failed`), error TEXT, sent_at | `(biz_date, type)` 唯一，防止重启/重试重复发送 |
| `change_log` | seq BIGINT AUTO_INCREMENT PK, entity_type, entity_id, rev, op(`upsert`/`delete`), changed_at | 第一阶段起所有写路径都追加；第二阶段增量同步直接消费 |
| `sync_ops` | op_id CHAR(36) PK, device_id, result_json, created_at | 第二阶段幂等去重（第一阶段建表即可） |
| `devices` | id, name, token_hash, created_at, last_sync_at, revoked_at | 第二阶段设备令牌（第一阶段建表即可） |

### 4.2 MySQL 5.7 兼容约束

- 排序规则只用 `utf8mb4_general_ci`（5.7 没有 `utf8mb4_0900_*`）；`utf8mb4` 是被 5.7 识别的别名，连接串写 `charset=utf8mb4`。
- 需要建索引的字符串列一律 `VARCHAR(191)` 以内（规避 767 字节前缀上限）；UUID 列用 ascii 字符集（36 字节）。
- 不使用 CTE、窗口函数、`INSERT ... ON DUPLICATE KEY` 以外的 8.0 语法；不用 JSON 类型/JSON 函数（设置值用 `TEXT` 存 JSON 字符串由应用解析）。
- 遵循 `ONLY_FULL_GROUP_BY`；`DATETIME(3)` 显式精度；`TEXT` 不建索引。
- 认证插件保持 `mysql_native_password`（5.7 默认）；连接参数 `charset=utf8mb4`、`autocommit` 由 SQLAlchemy 管理。
- 启动时自动建表（`CREATE TABLE IF NOT EXISTS` 幂等）+ 可选 Alembic 版本表；提供 `deploy/init-mysql57.sql`（建库 `life_timeline`、建应用账号、授权）供你在 MySQL 上执行一次。

### 4.3 为第二阶段预留的字段语义

- `rev`：每次写 +1（服务端比较乐观写入用）；`edited_at`：**LWW 比较字段**。PC 端写入时取服务端当前时间；第二阶段安卓同步写入时取**客户端校准后的编辑时间**（`客户端本地时间 + offset`，`offset = server_time - device_time` 来自上次同步响应）。
- `deleted_at`：软删除，**永久保留墓碑行**；列表接口默认过滤，变更接口会把墓碑一并下发。
- `change_log`：所有新增/修改/删除（含软删）在同一事务内追加；第二阶段按 `seq > cursor` 取增量。
- 图片 `sha256` + 带 `?v=` 的 URL：安卓缩略图缓存与替换后缓存失效靠它。

---

## 5. 第一阶段：PC 端实施计划

### 5.1 后端模块与接口

目录结构（后端部分）：

```
backend/
  app/
    main.py            # FastAPI 实例、静态托管、SPA fallback、启动钩子、调度器注册
    config.py          # 读取 .env
    db.py              # SQLAlchemy engine/session、建表
    models.py          # ORM 模型
    security.py        # 密码哈希、会话令牌、限速
    routers/
      auth.py          # 登录/退出/me/改密
      events.py        # 事件 CRUD、完成、分类
      invoices.py      # 发票 CRUD、多图上传/替换/删除、原图/缩略图
      timeline.py      # 混排时间线、日历数据
      holidays.py      # 节假日查询/同步/粘贴导入
      settings.py      # 通知配置、测试发送
      notifications.py # 发送日志、手动触发今日汇总
      health.py
    services/
      lunar.py         # 农历换算、下一公历到期日
      recurrence.py    # 重复推进（fixed_schedule / after_completion）
      holiday_sync.py  # 拉取 GitHub、落库、兜底
      digest.py        # 汇总卡片构建
      feishu.py        # webhook 加签发送
      thumbnails.py    # 魔数校验、缩略图生成、EXIF 方向纠正
      scheduler.py     # APScheduler 任务定义
    tasks.py           # 可被调度器与接口调用的任务函数
```

**REST 接口清单（全部 `/api` 前缀，除 login/health 外均需会话）**

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| POST | `/auth/login` | 用户名+密码 → 下发 HttpOnly Cookie；失败限速 |
| POST | `/auth/logout` / `/auth/logout-all` | 退出当前 / 所有会话 |
| GET | `/auth/me` | 当前登录态 |
| PUT | `/auth/password` | 改密（校验旧密码，其他会话失效） |
| GET/POST | `/categories`；PUT/DELETE `/categories/{id}` | 分类（预置项不可删，可改名） |
| GET/POST | `/events`；GET/PUT/DELETE `/events/{id}` | 事件 CRUD（含农历、重复规则、lead_days） |
| POST | `/events/{id}/complete` | 标记完成；一次性→归档不再提醒；重复→推进 `next_due_date` 并写 `event_logs` |
| GET | `/timeline?type=all\|event\|invoice&q=&page=&page_size=` | 事件 + 发票按 `sort_date` 倒序混排分页（发票取 `invoice_date` 或 `created_at`） |
| GET | `/calendar?year=&month=` | 当月每天：节假日 `休/班` 标记 + 事件摘要点 |
| GET/POST | `/invoices`；GET/PUT/DELETE `/invoices/{id}` | 发票 CRUD（删除发票连带软删其图片，物理文件保留/按策略清理） |
| POST | `/invoices/{id}/images` | multipart 追加 1~5 张；魔数校验 + ≤20MB + Pillow 校验 + 生成 800px 缩略图 |
| PUT/DELETE | `/invoices/{id}/images/{image_id}` | 替换单张（旧文件删除、sha256 变化、`?v=` 变化）/ 删除单张 |
| GET | `/invoice-images/{image_id}?variant=thumb\|original` | 需登录 Cookie；返回 image/jpeg 或 image/png，带 ETag（sha256） |
| GET | `/holidays?year=` | 某年节假日列表 |
| POST | `/holidays/sync` | 立即同步当年+次年；返回每一年结果 |
| POST | `/holidays/import` | 粘贴官方 JSON 文本兜底导入 |
| GET/PUT | `/settings/notify` | 飞书 webhook URL、加签 secret（显示为掩码）、启停、临近节假日天数、默认提前天数 |
| POST | `/settings/notify/test` | 立即发一条测试卡片，返回飞书响应 |
| GET | `/notifications/logs` | 发送记录（成功/失败原因） |
| POST | `/notifications/digest/run` | 立即执行一次今日汇总（调试/补发） |
| GET | `/health` | 应用 + DB 连通性检查 |

### 5.2 提醒引擎与飞书

- **调度**：APScheduler `BackgroundScheduler`，时区 `Asia/Shanghai`：
  - 每日 09:00 → `build_and_send_daily_digest()`
  - 每周一 03:30 → `sync_holidays()`（启动时如从未同步过则立即补一次）
- **每日汇总入选规则**（按每个启用事件的 `next_due_date`）：
  - 已逾期：`next_due_date < today` → 进「已逾期」区，每天提醒直到点「完成」或删除
  - 今日到期：`next_due_date == today` → 进「今日到期」
  - 即将到期：`0 < next_due_date - today <= lead_days` → 进「即将到期」
  - 已完成为一次性事件的状态不再入选；重复事件完成后 `next_due_date` 已推进，自然退出窗口
- **卡片结构**（飞书 interactive 卡片，一条消息）：标题「人生时间线 · 12月19日 提醒」；分区列出今日到期 / 即将到期（含剩余天数）/ 已逾期（含逾期天数）/ 临近节假日；每条含标题、日期、分类，附链接「打开 life-timeline」；无内容时发一句轻量“今日无事”还是不发？→ **无任何内容时不发消息**（`notification_logs` 记 skipped）。
- **飞书 webhook**：`POST` JSON `msg_type=interactive`；配置了 secret 时按飞书加签（`timestamp + "\n" + secret` 作 HMAC-SHA256 密钥对空串签名，base64，随 `timestamp`/`sign` 提交）。失败记录错误并重试 2 次；成功/失败都写 `notification_logs`，`(biz_date, type)` 唯一保证幂等。
- **节假日临近**：未来 `holiday_remind_days`（默认 7）天内开始的法定节假日段（连续 `isOffDay=1` 的日期段），显示名称、起止日期、还有几天。

### 5.3 节假日同步

- 数据源：`https://raw.githubusercontent.com/NateScarlet/holiday-cn/master/{year}.json`；网络不通时回退 `https://cdn.jsdelivr.net/gh/NateScarlet/holiday-cn@master/{year}.json`。
- 拉取当年 + 次年；对 `days[]`（`name/date/isOffDay`）按 `date` upsert 到 `holidays`，同步结果写 `holiday_sync_logs`。某年文件不存在（次年安排尚未公布）视为正常提示，不影响另一年。
- 手动兜底：设置页可粘贴 JSON 导入，走同一落库逻辑。

### 5.4 前端页面与交互（Vue 3 + Naive UI + Tailwind）

整体调性：浅色底 + 柔和圆角卡片 + 主色渐变点缀，时间线节点用彩色圆点区分类型；响应式（≥1280 三栏 / 平板两栏 / 缩小仍可用）。浏览器标签标题「人生时间线」。

| 页面/路由 | 内容 |
| --- | --- |
| `/login` | 居中卡片登录页；错误提示、限速倒计时 |
| `/` 时间线 | 顶部快捷新建（事件 / 发票）；筛选栏（全部/事件/发票、分类、搜索）；`n-timeline` 混排卡片：事件卡（标题、分类徽标、日期/农历文案、状态：即将到期/已逾期/已完成、提前天数、完成/编辑/删除）；发票卡（缩略图、标题、金额、日期、张数）；分页或无限滚动 |
| `/calendar` | `n-calendar` 月视图，自定义日期格：`休`（红/橙点标）`班`（灰蓝标）、事件圆点；点某天右侧抽屉列出当日事件与节假日；顶部「今年节假日来自 GitHub · 上次同步时间」 |
| `/invoices` | 发票列表（缩略图网格/列表切换、搜索）；新建/编辑弹窗（标题、金额、开票日期、备注、多图上传拖拽区，前端预校验大小与格式）；点击进入灯箱（`n-image-group` 缩放/旋转/切图，可替换单图、删图） |
| `/settings` | Tab：① 飞书通知（webhook、加签密钥、测试发送、立即发送今日汇总、发送日志）② 节假日（上次同步状态、立即同步、粘贴 JSON 导入）③ 分类管理 ④ 账号安全（改密、退出所有设备） |
| 事件表单（抽屉/弹窗） | 标题、分类、阳历/农历切换（选农历时显示农历月/日选择 + “闰月”勾选，实时预览下次公历日期）、重复规则（不重复 / 每 N 天/月/年；固定日期推进 vs 完成后推进，文案分别举例“生日每年同一天”/“保养完成后 12 个月”）、提前提醒天数、备注 |
| 全局 | Axios 拦截 401 跳登录；`n-message`/`n-notification` 统一错误；骨架屏与空状态插画；图片 URL 自动带 `?v=sha256` |

### 5.5 Docker 部署与交付物

```
Dockerfile                    # stage1 node:20-alpine 构建 frontend/dist；stage2 python:3.12-slim 安装依赖并拷入 dist
docker-compose.yml            # 只起 app 容器；env_file: .env；端口 ${APP_PORT:-9080}:9080
.env.example                  # APP_PORT、APP_PASSWORD、MYSQL_HOST/PORT/USER/PASSWORD/DATABASE、TZ、COOKIE_SECURE 等
deploy/init-mysql57.sql       # CREATE DATABASE life_timeline utf8mb4_general_ci；建账号授权
README.md                     # 前置要求、建库、配置 .env、一键启动、反代示例、备份与升级
backend/ frontend/ docs/
```

- `docker-compose.yml` 要点：`restart: unless-stopped`；`extra_hosts: host.docker.internal:host-gateway`（MySQL 在宿主机时）；命名卷 `life-uploads:/data/uploads`；`TZ=Asia/Shanghai`；`healthcheck` 打 `/api/health`。
- 一键流程：`cp .env.example .env` 填好 → 在 MySQL 5.7 执行 `init-mysql57.sql` → `docker compose up -d --build` → `http://NAS_IP:9080` 用初始密码登录 → 设置飞书 webhook 点“发送测试”。
- 备份：卷内上传目录 + MySQL 库；README 给 `docker run --rm -v life-uploads:/data ... tar` 与 `mysqldump` 示例命令。

### 5.6 第一阶段里程碑与验收

| 里程碑 | 交付 | 验收标准 |
| --- | --- | --- |
| **M0 骨架与部署** | Dockerfile、compose、.env.example、init SQL、FastAPI 骨架 + `/api/health` + 自动建表 | `docker compose up -d --build` 成功；health 返回 DB ok；表在 5.7 中建齐 |
| **M1 认证** | 登录/退出/me/改密、会话表、限速、登录页 | 初始密码可登录；错 5 次限速；改密后旧会话失效；Cookie 为 HttpOnly |
| **M2 时间线后端** | 分类、事件 CRUD、农历换算、重复推进、完成接口、混排时间线、日历接口 | 农历生日每年换算正确（含闰月降级）；完成重复事件 `next_due_date` 正确推进；日历返回休/班+事件点 |
| **M3 时间线前端** | Vue 工程、时间线首页、事件表单、日历页、分类管理 | 可在页面建阳历/农历事件、完成事件、在时间线看到混排、日历标出节假日（手工灌数据验证） |
| **M4 发票** | 发票 CRUD、多图上传/缩略图/替换/删除、受保护图片接口、发票页与灯箱 | 传非 PNG/JPEG 被拒；>20MB 被拒；缩略图 800px 生成；替换后 `?v=` 变化；未登录访问图片 401 |
| **M5 节假日** | 同步服务 + 调度 + 手动同步 + 粘贴导入 + 设置页 | 拉到当年/次年数据并落库；断网失败保留旧数据并记录日志；休/班在日历正确显示 |
| **M6 飞书提醒** | webhook 配置、加签、测试发送、每日汇总构建与调度、公告日志、手动触发 | 测试卡片到达群；把系统时间/触发调到 09:00 后卡片含逾期/今日/提前/节假日四区；重复触发同日不重发 |
| **M7 打磨与验收** | 响应式、空态/错误态、README、备份说明、整体回归 | 全流程走查：登录→建事件→传发票→同步节假日→发汇总；`docker compose down && up -d` 数据不丢 |

---

## 6. 第二阶段：Android 端实施计划

> 目标：配置「地址 + 密码」配对后，手机可离线浏览与离线写（事件 CRUD、发票元数据与拍照/选图排队），有网时点**一键同步**完成推送与拉取。不做后台自动同步。

### 6.1 需要后端先补的能力（A0，阶段二开工前先做）

| 项 | 内容 |
| --- | --- |
| 设备配对 | `POST /api/app/pair`（地址+密码+设备名）→ 签发 device token（只存哈希于 `devices`），返回 token；`GET /api/devices`、`DELETE /api/devices/{id}`（吊销）；改密吊销全部 |
| 令牌鉴权 | `Authorization: Bearer <token>`，与 PC Cookie 会话并存，共用同一套限速与审计 |
| 同步接口 | `POST /api/app/sync`（见 §6.2），支持 `ops[]` 与 `cursor`；单次上限（如 200 ops、500 变更）分页 `has_more` |
| 图片上传 | `POST /api/app/invoice-images/{image_id}`（multipart，带 `invoice_id`、`sha256`）；幂等：同 `image_id` 同 `sha256` 直接成功；替换时覆盖文件并更新 `sha256`、`rev`、`edited_at` |
| 图片读取 | 复用缩略图/原图接口，Bearer 或 Cookie 均可；移动端缩略图用 `variant=thumb` |
| 幂等 | `sync_ops` 以 `op_id` 去重；重复提交返回首次结果 |
| 契约测试 | 后端 pytest 覆盖：LWW 新/旧/平局、墓碑复活防护、cursor 增量、图片幂等 |

### 6.2 同步协议（契约）

**请求** `POST /api/app/sync`

```json
{
  "cursor": 1024,
  "device_time_ms": 1766100000000,
  "ops": [
    {"op_id":"…","entity":"event","entity_id":"…","op":"upsert","base_rev":3,"edit_time_ms":1766099000000,
     "data":{"title":"老爸生日","calendar_type":"lunar","lunar_month":8,"lunar_day":15,"lunar_is_leap":false,
             "next_due_date":"2027-09-15","repeat_unit":"year","repeat_interval":1,"repeat_mode":"fixed_schedule",
             "lead_days":7,"note":"","category_id":"…","deleted":false}},
    {"op_id":"…","entity":"invoice","entity_id":"…","op":"delete","base_rev":2,"edit_time_ms":1766099500000}
  ]
}
```

**响应**

```json
{
  "server_time_ms": 1766100000123,
  "next_cursor": 1101,
  "has_more": false,
  "results": [
    {"op_id":"…","status":"applied","rev":4},
    {"op_id":"…","status":"stale_ignored","rev":4,"reason":"server_newer"}
  ],
  "changes": {
    "events": [{"…完整记录…","rev":4,"edited_at_ms":1766100000000,"deleted":false}],
    "invoices": [...], "invoice_images": [{"id":"…","invoice_id":"…","sha256":"…","thumb_path":"/api/invoice-images/…?variant=thumb&v=…","deleted":false}],
    "categories": [...]
  }
}
```

**服务端处理单条 op 的规则（LWW）**

1. `op_id` 已存在 → 返回首次结果（幂等，不重复写）。
2. 目标记录不存在（且从未出现 / 墓碑也不存在）→ 直接按 `edit_time_ms` 作为 `edited_at` 插入或复活（你确认的“按 id 新增或覆盖”）。
3. 记录存在：比较 `incoming.edit_time_ms` 与 `记录.edited_at`：
   - 严格大于 → 应用（upsert 全量字段 / delete 置 `deleted_at` 与 `edited_at=edit_time`），`rev+1`，追加 `change_log`；
   - 小于或**等于** → 不应用，返回 `stale_ignored`（平局服务端胜），最新服务端记录随 `changes` 或结果返回，客户端以服务端为准覆盖本地；
   - 墓碑行视作普通记录参与比较：新时间戳的 upsert 可复活，旧时间戳无法复活已删记录。
4. `edit_time_ms` 由客户端用同步校准时间计算：`edit_time = 本地 monotonic 推进的估算时间 + offset`，`offset = server_time_ms - device_time_ms`（每次同步刷新）。服务端若发现 `edit_time_ms` 明显超前 `server_time_ms`（>5 分钟）记警告并按 `server_time_ms` 截断比较（防止改系统时间捣乱）。
5. `changes` 取 `change_log.seq > cursor` 的变更（含墓碑）按实体聚合成最新快照；客户端在同一事务里应用并保存 `next_cursor`。

**图片同步流程**（客户端同步按钮内部顺序）

1. 推送文本 outbox（事件/发票/发票图片元数据）→ 2. 对本地新增或替换、尚未上传成功的图片逐张 `POST /api/app/invoice-images/{image_id}`（失败的单张留在队列，整体可重试）→ 3. 拉增量 `changes` 应用 → 4. 预取缺失缩略图（可选“仅 Wi‑Fi 下预取”开关；`Coil` 磁盘缓存即可离线看图）。

### 6.3 Android 工程结构

```
android/
  app/src/main/java/.../
    data/
      local/        # Room：events/invoices/invoice_images/categories/holidays 缓存表 + outbox 表 + DAO
      remote/       # Retrofit API + OkHttp 拦截器（Bearer token、server_time 头）
      repo/         # 仓库层：本地读写 + outbox 入队；同步引擎 SyncEngine
      prefs/        # DataStore：baseUrl、设备名、cursor、clock offset、上次同步时间
    security/       # Android Keystore / EncryptedSharedPreferences 存 device token
    ui/
      theme/        # Compose 主题（与 PC 同色系）
      timeline/     # 人生时间线（离线可看）
      calendar/     # 日历（节假日 + 事件）
      events/       # 事件表单（阳历/农历切换、重复规则、提前天数）
      invoices/     # 发票列表/详情/拍照选图/本地缩略图/待同步角标
      sync/         # 一键同步按钮、同步进度与结果摘要、冲突/忽略提示
      settings/     # 连接配置（地址+密码配对）、设备信息、清除缓存、断开
    MainActivity.kt / App.kt
  build.gradle.kts, settings.gradle.kts …
```

依赖：Compose BOM、Navigation Compose、Room（KSP）、Retrofit + kotlinx.serialization + OkHttp、Coil 3、DataStore、Security-Crypto（或直接用 Keystore AES-GCM 封装）、WorkManager 仅用于图片上传重试可不引入。

### 6.4 页面与离线行为

| 页面 | 在线/离线行为 |
| --- | --- |
| 首次配置 / 设置 | 输入 `https://域名:端口` + 密码 + 设备名 → `pair` 换 token（存 Keystore）→ 首次全量同步（cursor=0）；显示连接状态、上次同步时间；断开即本地清 token 与数据 |
| 人生时间线 | 读 Room 缓存，始终可用；顶部显示“离线 · 上次同步 hh:mm”；有网且点同步后刷新；下拉即触发同步 |
| 日历 | 读缓存的节假日 + 事件本地计算展示；标记 休/班 |
| 事件新增/编辑/删除 | **离线直接写本地 + outbox 入队**（生成 UUID，界面即时生效，卡片带“待同步”小标）；删除写本地墓碑并入队 |
| 发票 | 离线可新建发票元数据 + 拍照/选图（存应用私有目录，本地生成 800px 缩略图立即显示“待上传”）；可离线看已缓存缩略图；大图需联网 |
| 一键同步 | 放置于时间线顶部与设置页。执行：推 outbox → 传图 → 拉增量；结果摘要（上传 x · 下载 y · 被忽略 z · 失败 n）；失败项保留在 outbox，下次继续；`stale_ignored` 项提示“已被电脑端更新，已采用服务端版本” |

### 6.5 第二阶段里程碑与验收

| 里程碑 | 交付 | 验收标准 |
| --- | --- | --- |
| **A0 后端同步能力** | 配对/设备管理/令牌鉴权/sync 接口/图片上传/幂等表/契约测试 | pytest 全绿：新→应用、旧→忽略、平局→服务端胜、墓碑防复活、op 重放幂等、cursor 增量正确 |
| **A1 工程脚手架** | Android Studio 工程、主题、导航、配对页、Keystore/DataStore、Retrofit | 真机/模拟器：填地址+密码配对成功；错密码与连不上有明确提示；杀进程 token 仍在 |
| **A2 本地数据与首次同步** | Room 实体/DAO、首次全量同步、cursor 保存 | 首次同步后时间线/日历/发票数据与 PC 端一致；断网重启 App 仍可浏览 |
| **A3 只读界面** | 时间线、日历、发票列表与详情（缩略图缓存） | 飞行模式下可翻时间线与日历；已浏览过的缩略图离线可见；大图提示需联网 |
| **A4 离线写与 outbox** | 事件 CRUD、发票新建+拍照/选图排队、本地缩略图、待同步角标 | 飞行模式新建/编辑/删除事件、拍发票图；重启后 outbox 与本地文件仍在 |
| **A5 一键同步引擎** | 推送→传图→拉增量→摘要；失败保留；时钟校准 | 飞行模式改动后联网点同步：PC 端看到同一 `id` 的新增/覆盖；图片上传成功；二次同步无变化即幂等；中断可重试 |
| **A6 冲突与边界** | LWW 全场景、timeout、cursor 过期全量刷新、恶意时钟截断 | 双端改同一事件：编辑时间晚者胜；精确同毫秒服务端胜；离线很久后同步 tombstone 仍正确；离线 >30 天 cursor 失效触发全量刷新且不丢 outbox |
| **A7 发布打磨** | 签名配置（自用 keystore）、应用图标、版本号、权限（相机/相册/网络）、APK 构建说明与手测清单 | `assembleRelease` 出 APK；按手测清单（飞行模式、切网、杀进程、替换图片）全部通过 |

---

## 7. 开工前需要你提供的东西

| 项 | 何时需要 |
| --- | --- |
| MySQL 5.7 实例地址、端口、库名、账号、密码（我写成 `.env.example` 占位，你填 `.env`） | M0 前（没有也能先本地开发，SQLite 仅限单测，不用于运行） |
| 飞书群机器人 webhook URL（及可选加签密钥） | M6 联调时；也可以先不做，之后你在设置页填 |
| 初始登录密码（`APP_PASSWORD`） | M0 配 `.env` 时 |
| 服务器/NAS 上 Docker 可用、能访问 GitHub 与飞书（出站：443） | M5/M6 联调时 |
| Android 签名用 keystore（或允许用调试签名先跑） | A7 出包时 |

---

## 8. 关键规则速查（已确认，不再讨论）

1. 单账号、单用户；PC 用 Cookie 会话；安卓二期用可吊销设备令牌。
2. 数据权威在服务端；PC 端在线写，安卓端离线写进 outbox。
3. 冲突 = 记录级 LWW，比较**服务端校准后的编辑时间**，平局服务端胜，整条覆盖不做字段级合并。
4. 删除 = 软删墓碑，**永久保留**；未知 id 的 upsert 按新增处理。
5. 增量 = `change_log` 自增游标；客户端本地 ID 与服务端一致（UUID 客户端生成）。
6. 提醒 = 飞书群机器人，每天 09:00 / 11:30 / 18:00 三次触发、当天成功一次即止（失败留给下一时间点，仅尝试 1 次）的聚合卡片；提前 N 天（默认 7）；逾期每日提醒至完成；无内容不发且当天不补发。
7. 农历/阳历每个事件可选；闰月出生当年无闰月按同月非闰月过。
8. 保养只按时间：完成后从完成日 + 12 个月推进（`after_completion` 模式）；生日/纪念日为 `fixed_schedule` 按原日期逐年推进。
9. 节假日源 `NateScarlet/holiday-cn`，每周拉当年+次年，手动可同步/粘贴；休/班分标。
10. 票据 = 事件附件（不做独立发票实体、金额/开票日期字段）；不限张数，仅 PNG/JPEG 魔数校验，单张 ≤20MB，800px 缩略图，原图存卷；支持 Ctrl+V 粘贴上传；同一张图多次上传各有独立附件 ID 与文件，不做哈希去重。

---

## 9. 后续变更记录（以实现为准，覆盖前文较早描述）

### 9.1 附件回收站（阶段一已实现）
- 附件删除立即进入回收站（`event_attachments.deleted_at` 作为进入时间）；设置页子页「附件回收站」支持预览、下载原图、恢复到原事件或其他未删除事件（ID 不变）、彻底删除、清空。
- 保留 30 天、最多 100 张（`TRASH_RETENTION_DAYS` / `TRASH_MAX_ITEMS` 可配）；超出上限自动物理删除最早进入的；每日 03:00 及启动时扫描清理过期项并补齐孤立附件。
- 删除事件时其名下附件自动转入回收站；事件本身只做软删墓碑、不设事件回收站；不做「撤销完成」。
- 事件附件张数不设上限，仅保留单张 20MB 上限；事件表单与详情支持 Ctrl+V 粘贴剪贴板图片（自动命名 `粘贴图片-YYYYMMDD-HHmmss`）。

### 9.2 提醒触发（阶段一已实现）
- 每天 09:00、11:30、18:00 三次触发同一汇总任务；当天成功一次后其余时间点跳过；每次触发只尝试 1 次，失败留给下一时间点；三次均失败或 09:00 无内容记为 skipped 则当天不再补发。
- 不做「暂停提醒」开关、发送时间不可配置。

### 9.3 安全加固（阶段一已实现）
- 登录限速与 IP 永久黑名单（10 分钟内失败 5 次 → 入库 `ip_blacklist`，回环豁免）；`app.manage` 支持 `reset-password` / `list-banned` / `unblock-ip`。
- 仅信任 `TRUSTED_PROXIES` 来源的 `X-Forwarded-For`；Dockerfile 移除 uvicorn `--proxy-headers --forwarded-allow-ips *`。
- 统一安全响应头；`/docs` 与 `/openapi.json` 默认关闭；`/api/health` 数据库异常返回 503。

### 9.4 备份
- 应用不做备份/导出功能；MySQL 全库备份由外部数据库层面负责（需自行把 `life-uploads` 卷目录一并纳入备份）。
