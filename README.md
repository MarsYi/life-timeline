# 人生时间线（life-timeline）

自托管的重要日子提醒系统：记录父母生日（公历/农历）、车辆保养、证件到期等事件，到期通过飞书群机器人提醒，支持为事件上传与查看票据/发票图片附件，提供 PC 网页端（时间线、月历、设置）与安卓端（Kotlin + Jetpack Compose），三端代码在同一仓库维护。单用户使用，数据存放在 NAS 上的 MySQL 5.7，图片存放在 Docker 数据卷。

## 架构

- 后端：Python 3.12 + FastAPI + SQLAlchemy 2 + APScheduler，镜像内同时托管前端静态文件
- 前端：Vue 3 + Vite + TypeScript + Naive UI + Tailwind CSS
- 数据库：外部 MySQL 5.7（InnoDB / utf8mb4_general_ci）
- 图片存储：容器内 `/data/uploads`，由命名卷 `life-uploads` 持久化
- 定时任务（容器时区 Asia/Shanghai）：每日 09:00 发送到期汇总到飞书，未成功会在 11:30、18:00 各补发一次；每日 03:00 清理附件回收站并兜底扫描孤立附件；每周一 03:30 同步当年及次年节假日（`SCHEDULER_ENABLED=0` 可关闭）

## 前置条件

- NAS 上已运行 Docker / Docker Compose，且能访问外部 MySQL 5.7
- 一个飞书群自定义机器人（用于提醒，可选配签名密钥）

## 1. 初始化 MySQL 5.7

在 MySQL 上执行 [`deploy/init-mysql57.sql`](deploy/init-mysql57.sql)，先将其中的 `CHANGE_ME_STRONG_PASSWORD` 替换为强密码：

```sql
CREATE DATABASE IF NOT EXISTS life_timeline CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci;
CREATE USER IF NOT EXISTS 'life_timeline'@'%' IDENTIFIED WITH mysql_native_password BY 'CHANGE_ME_STRONG_PASSWORD';
GRANT SELECT, INSERT, UPDATE, DELETE, CREATE, ALTER, INDEX, DROP, REFERENCES ON life_timeline.* TO 'life_timeline'@'%';
FLUSH PRIVILEGES;
```

应用首次启动时会自动建表（`create_all` + 轻量补列），无需手工导入表结构。

## 2. 配置环境变量

```bash
cp .env.example .env
```

编辑 `.env`，至少修改以下项：

| 变量 | 说明 |
| --- | --- |
| `APP_PORT` | 宿主机映射端口，默认 9080 |
| `APP_USERNAME` / `APP_PASSWORD` | 首次启动时的登录账号密码，之后可在网页“设置 → 账号”改密；`APP_PASSWORD` 必须在首次启动前设置 |
| `MYSQL_HOST` / `MYSQL_PORT` | MySQL 地址。MySQL 在 NAS 宿主机上用 `host.docker.internal`（compose 已配置 `host-gateway`）；在其他机器则填对应 IP |
| `MYSQL_USER` / `MYSQL_PASSWORD` / `MYSQL_DATABASE` | 与初始化 SQL 一致 |
| `PUBLIC_URL` | 浏览器访问此服务的地址，用于飞书消息里的跳转链接 |
| `COOKIE_SECURE` | 纯内网 HTTP 访问填 `0`；通过反向代理走 HTTPS 后改为 `1` |
| `SESSION_DAYS` | 登录会话有效天数，默认 30 |
| `SCHEDULER_ENABLED` | 是否启用定时汇总、附件回收站清理与节假日同步，默认 `1` |
| `TRASH_RETENTION_DAYS` / `TRASH_MAX_ITEMS` | 附件回收站保留天数（默认 30）与最多张数（默认 100，超出自动清掉最早进入的） |

`.env` 含密码，不要提交到版本库。

## 3. 构建与启动

### 方式一：拉取 CI 构建好的镜像（推荐，NAS 上不编译）

```bash
docker compose pull
docker compose ps          # 关注 healthy 状态
docker compose up -d
docker compose logs -f app
```

镜像由 GitHub Actions 在推送到 `main` 时自动构建并推送到 `ghcr.io/marsyi/life-timeline`（标签 `latest` 与 `sha-<短哈希>`）。该包为 **Public**（公开，仓库本身仍为私有），NAS 上无需登录即可直接 `docker compose pull`；如需回滚，把 `.env` 的 `APP_IMAGE` 改成目标 `sha-` 标签再 `docker compose up -d`。

> 想连 MySQL 一起启动、或想直接拷贝一套文件到服务器？见 [`deploy/server/`](deploy/server/)：里面有一键版 `docker-compose.yml`（应用 + MySQL 5.7）、`docker-compose.external-mysql.yml`（仅应用，连你已有的 MySQL）和对应的 `.env.example`。

### 方式二：本地从源码构建

```bash
docker compose up -d --build
docker compose ps          # 关注 healthy 状态
docker compose logs -f app
```

启动后访问 `http://<NAS 地址>:9080`，用 `.env` 中的账号密码登录。健康检查接口：`GET /api/health`。

### 持续集成与镜像（GitHub Actions）

| 工作流 | 触发 | 内容 |
| --- | --- | --- |
| `.github/workflows/ci.yml` | Pull Request、push 到 `main`（仅文档改动跳过）、手动 | 后端 pytest（临时 SQLite）；前端类型检查 + 生产构建；安卓单元测试；Docker 镜像构建 + 冒烟容器（健康检查、首页、登录态） |
| `.github/workflows/image.yml` | push 到 `main`（仅文档改动或仅安卓改动跳过）、推送 `v*` 标签、手动 | 构建多阶段镜像并推送到 GHCR：`latest`（main）、`sha-<短哈希>`、`v*` 对应版本号 |
| `.github/workflows/android-release.yml` | push 到 `main` 且改动涉及 `android/`、手动 | 运行安卓单元测试，构建签名 Release APK 并发布到 GitHub Releases（tag `android-v1.0.<提交数>`）；安卓 App「设置 → 应用更新」可直接打开发布页下载覆盖安装 |

安卓发布流水线需要配置签名相关的仓库 Secret：`ANDROID_KEYSTORE_BASE64`、`ANDROID_KEYSTORE_PASSWORD`、`ANDROID_KEY_ALIAS`、`ANDROID_KEY_PASSWORD`；其余两条流水线直接用内置 `GITHUB_TOKEN`，无需额外 Secret。回滚时把 `.env` 的 `APP_IMAGE` 改成目标 `sha-` 标签再 `docker compose up -d` 即可。

> 仓库不提交任何真实凭据：`.env` 已被 `.gitignore` 忽略，只提交占位符模板 `.env.example`；数据库账号、应用密码、飞书 webhook 等均在部署时填写。

### 反向代理与 HTTPS（可选）

推荐用 NAS 自带反代或 Nginx/Caddy 将 HTTPS 终结后转发到 `127.0.0.1:9080`。注意：

- 将 `.env` 的 `PUBLIC_URL` 改为对外 HTTPS 地址，`COOKIE_SECURE=1` 后重启容器
- 代理需转发 `Host`、`X-Forwarded-For`、`X-Forwarded-Proto`
- 把 `.env` 的 `TRUSTED_PROXIES` 改成你反向代理的实际地址/网段（应用只信任来自这些地址的 `X-Forwarded-For`，否则外部伪造该请求头即可绕过登录限速与 IP 黑名单）
- 票据图片单张上限 20 MB，代理的请求体上限需不小于该值

### 安全策略

- **登录限速与 IP 黑名单**：同一 IP 在 10 分钟内登录失败 5 次，该 IP 会被**永久加入黑名单**（落库 `ip_blacklist` 表），之后访问任何页面/接口都返回 403。容器健康检查走本机回环地址，不受黑名单影响
- **误封自救**（在 NAS 项目目录执行，Windows 自行替换路径分隔符）：
  ```bash
  docker compose exec app python -m app.manage list-banned
  docker compose exec app python -m app.manage unblock-ip 1.2.3.4   # 解封单个 IP
  docker compose exec app python -m app.manage unblock-ip --all     # 清空黑名单
  ```
- **忘记密码**（重置后自动踢掉全部已登录会话）：
  ```bash
  docker compose exec app python -m app.manage reset-password '新密码至少8位'
  ```
- **响应头**：已统一附加 `X-Content-Type-Options`、`X-Frame-Options`、`Referrer-Policy`、`Permissions-Policy` 与基础 CSP；HTTPS 下附加 HSTS
- **接口文档默认关闭**：`/docs` 与 `/openapi.json` 默认不注册，需要时在 `.env` 设 `ENABLE_DOCS=1`
- `/api/health` 在数据库不可用时返回 **503**，容器会如实变为 unhealthy

## 4. 飞书提醒配置

1. 在飞书群里添加“自定义机器人”，复制 Webhook 地址（如需要安全校验，同时开启“签名校验”并保存密钥）
2. 登录网页 →“设置 → 飞书提醒”，填入 Webhook 和签名密钥（留空表示不签名），开启提醒并保存
3. 点击“发送测试消息”确认群里能收到卡片
4. 点击“立即执行今日汇总”可手动触发一次汇总（同一业务日幂等，已成功的不会重复发送）

提醒规则：事件在 `next_due_date - lead_days` 起进入提醒范围，每天汇总“已逾期 / 今天到期 / 即将到期”的事件与临近节假日，同一天只发一条。每天有 3 个触发时间：**09:00、11:30、18:00**；当天任意一次发送成功后，后面的触发自动跳过；09:00 错过或失败会在 11:30 再试，11:30 仍失败则在 18:00 再试，三次都未成功则当天放弃、不跨天补发。每次触发只尝试发送 1 次；当天无内容则在 09:00 记为“已跳过”，后续时间点也不再补发。发送记录在设置页“飞书提醒”中查看。

## 5. 节假日

- 每周一 03:30 自动拉取 `holiday-cn` 的当年与次年放假/调休安排（主源 GitHub raw，失败回退 jsDelivr）
- 也可在“设置 → 节假日”手动点击同步，或粘贴 holiday-cn 格式的 JSON 导入（单年对象或对象数组，形如 `{"year": 2026, "days": [{"name": "元旦", "date": "2026-01-01", "isOffDay": true}]}`）
- 节假日用于月历展示“休/班”标记

## 6. 事件语义说明

- 重复事件（按天/月/年，固定周期或完成后顺延）只在点击“完成”时推进下次到期日；未完成的过期项会持续显示为“已逾期”
- 一次性事件完成后归档
- 农历只支持按年重复（固定周期），闰月、三十、2 月 29 日等边界会自动回退
- 票据是事件的附件字段：在新建/编辑事件时随事件上传，或在事件详情中添加/删除；**不限张数**，PNG/JPEG（按文件头校验），单张 ≤ 20MB，服务端生成 800px 缩略图
- 支持在事件表单或事件详情中直接 **Ctrl+V 粘贴**剪贴板图片上传（自动命名 `粘贴图片-YYYYMMDD-HHmmss`）；同一张图重复上传会各自生成独立的附件 ID 与文件，互不影响
- 附件删除后**立即进入附件回收站**（「设置 → 附件回收站」）：保留 30 天、最多 100 张（超出自动物理清理最早进入的），可下载原图、恢复到原事件或其他未删除事件、或立即彻底删除；删除事件时其名下附件也自动转入回收站（事件本身不设回收站、删除不可恢复）
- 每日 03:00（及容器启动时）兜底扫描：清理回收站中超过 30 天的附件、把所属事件已删除的遗漏附件补进回收站、执行 100 张上限

## 7. 备份

数据库全库备份由 MySQL 层面负责（例如 NAS 上的 MySQL 备份任务或 mysqldump），应用本身不做备份与导出功能。
注意：数据库里的票据/发票附件只保存相对路径，**图片文件本身存放在 Docker 卷 `life-uploads` 中**，不在 MySQL 备份范围内，需要把该卷目录一并纳入你的备份计划，否则换机器或恢复数据库后会找不到图片文件。

## 8. 升级

```bash
# 使用 CI 镜像
docker compose pull
docker compose up -d
docker image prune -f

# 或者替换新代码后本地构建
docker compose build
docker compose up -d
docker image prune -f
```

启动时自动执行轻量迁移（仅新增缺失列），升级前建议先做上面的备份。

## 9. 本地开发

后端（Python 3.12+，本地无 MySQL 时可用 `DATABASE_URL=sqlite:///./data/dev.db`）：

```bash
cd backend
python -m venv .venv
.venv/Scripts/pip install -r requirements-dev.txt   # Linux/macOS 为 .venv/bin/pip
mkdir -p data
export DATABASE_URL=sqlite:///./data/dev.db
export APP_PASSWORD=dev-password
export UPLOAD_DIR=./data/uploads
.venv/Scripts/python -m uvicorn app.main:app --reload --port 9080
```

前端（Node 20）：

```bash
cd frontend
npm install
npm run dev        # 开发服务器，/api 代理到 http://127.0.0.1:9080
npm run build      # 类型检查 + 构建到 frontend/dist，后端自动托管
```

测试：

```bash
cd backend
.venv/Scripts/python -m pytest -q -p no:cacheprovider
```

安卓端（Android Studio 打开 `android/` 目录，或用 Gradle 命令行，需 JDK 25 与 Android SDK 37）：

```bash
cd android
./gradlew testDebugUnitTest    # 单元测试
./gradlew assembleDebug        # 构建 APK
```

安卓端默认离线可用：事件、完成记录、分类、附件与农历换算都保存在本机数据库，不依赖服务器即可直接使用；需要多端同步时在 App 内配置服务器地址并登录，之后通过时间线右上角同步按钮或「设置 → 立即同步」按需手动推送和拉取。

## 目录结构

```
backend/
  app/
    main.py            FastAPI 入口、静态托管、启动初始化
    config.py          环境变量配置
    db.py              数据库引擎、建表与轻量迁移
    models.py          ORM 模型（含二期同步预留字段）
    security.py        登录、会话、CSRF、可信代理 IP 解析、IP 黑名单
    manage.py          运维命令（重置密码 / 查看与解封 IP 黑名单）
    seed.py            默认分类与初始用户
    routers/           auth / categories / events / attachments / timeline / holidays / settings / notifications / health
    services/          农历、重复规则、事件、附件图片、节假日同步、飞书、每日汇总、调度器
  tests/               单元与接口测试（SQLite）
frontend/
  src/
    views/             Timeline / Calendar / Settings / Login
    components/        EventFormDrawer / EventDetailDrawer / EventAttachments / AppShell
    api/ stores/ router/ utils/ types.ts
android/
  app/src/main/java/com/chenghuang/
    data/              Retrofit 接口、持久化 Cookie、本地 SQLite 存储与偏好
    ui/                登录 / 时间线 / 月历 / 事件表单 / 设置（Jetpack Compose）
    util/              日期格式化、重复规则、节气节日计算、图片压缩等
    widget/            桌面小组件
  app/src/test/        单元测试（JUnit）
deploy/init-mysql57.sql  MySQL 初始化脚本
.github/workflows/   CI（测试 + 构建冒烟）与镜像发布（GHCR）
Dockerfile / docker-compose.yml / .env.example
docs/implementation-plan.md  实施计划
```

## 安卓端说明

安卓端为 Kotlin + Jetpack Compose 应用，采用本地优先（local-first）架构：启动、查看、新建、编辑、完成、删除、附件、月历、提醒与桌面小组件全部读写本机 SQLite，不要求先配置服务器。首次安装可直接离线使用，预置分类与农历换算内置在本机；升级时会自动迁移旧版缓存数据。

只有在用户主动点击「同步」时才会访问后端（Cookie 会话）：先拉取服务端分类并重映射本地分类引用，再推送本地删除、新建、离线完成记录、编辑与附件队列，最后拉取服务端事件、节假日与默认提前提醒天数；本地未同步的修改会保留并在后续同步继续上传。设置页可查看最近同步时间、待同步数量，并随时解绑账号（本地数据保留）。旧版同步字段 `rev`、`edited_at`、`deleted_at`、`change_log` 继续用于手动同步时的冲突判断。新增跨端需求时，服务端/网页端改 `backend/`、`frontend/`，安卓端改 `android/`，同一次提交内完成。
