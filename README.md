# 🌟 Gforo

一个大家一起盖楼的论坛。这个仓库是后端：Java 17 + Spring Boot，负责数据、权限和全部业务。网站页面在 [gforo-frontend](https://github.com/Gabri177/gforo-frontend/tree/gforo-next) 的 `gforo-next` 分支（Next.js）。

A community forum. This repository is the backend: Java 17 + Spring Boot, holding the data, permissions and business logic. The site itself is on the `gforo-next` branch of [gforo-frontend](https://github.com/Gabri177/gforo-frontend/tree/gforo-next) (Next.js).

![帖子和投票 | A post with a poll](docs/desktop-post.jpg)

<details>
<summary>更多截图 | More screenshots</summary>

![板块 | Boards](docs/desktop-boards.jpg)
![手机 | On a phone](docs/phone.jpg)

</details>

## ✨ 功能 | Features

| 中文 | English |
|---|---|
| **发帖和盖楼**：Markdown、图片、视频、附件、投票、@人、#话题、收藏、分享 | **Posts and replies**: Markdown, pictures, video, files, polls, mentions, topics, favourites, sharing |
| **看帖**：按最新回复、最新发帖或最热排，新帖实时提醒，帖子和回复都能搜 | **Reading**: sort by latest reply, newest or most liked; live notice of new posts; search in posts and replies |
| **砖**：论坛币，发言和被赞能得到，可以送人，也可以凑起来建新板块 | **Bricks**: the forum's coin, earned by taking part; tip others or pool them to open a new board |
| **称号**：按经验升级或由管理员发，图案和动效能换，等级越高能传的文件越大 | **Titles**: earned by experience or given by admins; editable badges; higher levels can upload larger files |
| **来往**：私信、关注、拉黑、通知、网页推送 | **People**: private messages, following, blocking, notifications, web push |
| **管理**：板块和分类、公告（能带帖子、排先后）、举报、用户、发砖、群发通知、发言限制、屏蔽词、社区规则 | **Admin**: boards and categories, announcements (with linked posts, reorderable), reports, users, bricks, broadcasts, rate limits, blocked words, community rules |

## 🚀 运行 | Getting started

需要 [Docker](https://www.docker.com/products/docker-desktop)（带 Compose）、JDK 17，运行网站还要 Node 20.9 以上。
You need [Docker](https://www.docker.com/products/docker-desktop) with Compose, JDK 17, and Node 20.9 or later for the site.

**1. 下载 | Get the code**（新版在 `gforo-next` 分支 | the new version is on the `gforo-next` branch）

```bash
git clone -b gforo-next https://github.com/Gabri177/gforo-backend.git
cd gforo-backend
```

**2. 放好 `init.sql` | Add `init.sql`**

仓库里不带建表用的初始数据。先把 `init.sql` 放到 `docker-compose.yml` 旁边，再做后面的步骤，不然数据库是空的，后端启动不了。之后的表结构变化由后端启动时自动更新（`src/main/resources/db/migration`，要用代码处理旧数据的在 `com/yugao/config/migration`）。

The initial database is not in this repository. Put your `init.sql` next to `docker-compose.yml` first: without it the database is empty and the backend cannot start. Later schema changes are applied automatically at startup.

> ⚠️ `init.sql` 里有真实用户的邮箱和密码摘要，不要提交，也不要发给别人。
> `init.sql` holds real user emails and password hashes. Never commit or share it.

**3. 构建并启动 | Build and start**

```bash
./mvnw -DskipTests package
docker compose up -d
```

接口在 `http://localhost/api`。打开 <http://localhost/api/board> 能看到板块数据，就说明好了。
The API is at `http://localhost/api`. If <http://localhost/api/board> returns the boards, it works.

**4. 启动网站 | Start the site**（换个文件夹 | in another folder）

```bash
git clone -b gforo-next https://github.com/Gabri177/gforo-frontend.git
cd gforo-frontend
npm install
npm run build
GFORO_WS_BASE=ws://localhost/ws npm start
```

然后打开 <http://localhost:3000>。
Then open <http://localhost:3000>.

**5. 设置发件邮箱 | Set up email**

注册激活和找回密码要发邮件。用超级管理员登录网站，到 `/admin/settings/mail` 填写并测试，不用改配置文件。
Sign-up and password reset send email. Sign in as the super admin and fill it in at `/admin/settings/mail`; no config file needed.

邮件的样子和文字在 `EmailBuilder.java`，按请求里的 `Accept-Language` 发中文或英文，没带就发中文。
The look and wording live in `EmailBuilder.java`; the language follows `Accept-Language` and defaults to Chinese.

## 🔒 正式上线前 | Before going live

仓库里的密码和密钥都是示例，谁都看得到，上线前一定要换。
The passwords and keys in this repository are public examples. Change every one of them.

| 要做的 To do | 在哪里 Where |
|---|---|
| 换登录密钥 Sign-in key | 给 `gforo-backend` 加环境变量 `JWT_SECRETKEY`，值用 `openssl rand -base64 48` 生成 · set `JWT_SECRETKEY` on `gforo-backend` |
| 换数据库密码 MySQL password | `docker-compose.yml` 的 `MYSQL_ROOT_PASSWORD` 和 mysql 的 healthcheck，再给 `gforo-backend` 加 `SPRING_DATASOURCE_PASSWORD`。只对第一次启动有效，已经有数据的要先在 MySQL 里改 · only applies to a new database |
| 换 Redis 密码 Redis password | `docker-compose.yml` 里有三处：`--requirepass`、healthcheck、`SPRING_DATA_REDIS_PASSWORD` · three places |
| 填网站网址 Site address | 给 `gforo-backend` 加 `FRONTEND_URL`，如 `https://example.com`。激活邮件里的链接用它，不填会指向 `http://localhost:5173` · used in activation emails |
| 开 HTTPS | 放在网站前面。网页推送只有 HTTPS 能用；浏览器不直接连后端 · in front of the site; web push needs it |
| 让限次数认得出访客 Visitor addresses | 网站前面的代理要写 `X-Forwarded-For`，不然所有没登录的人会算成同一个。前面还有 CDN，或者网站和后端不在同一个内网时，把它们的地址写进 `GFORO_TRUSTED_PROXIES` · the proxy in front of the site must set `X-Forwarded-For`; list CDN or public proxy addresses in `GFORO_TRUSTED_PROXIES` |
| 写联系方式 Contact | 后台“社区”页的隐私说明 · in the privacy text, admin → Community |
| 异地备份 Off-site backup | 见下面的[备份与恢复](#backup) · see [Backups](#backup) |

## 🧱 结构 | Architecture

```text
浏览器 Browser ──▶ gforo-frontend (Next.js) ──▶ nginx :80 ─┬─ /api ──▶ Spring Boot :8080
                                                           └─ /ws  ──▶ Netty :8081（私信 messages）
                          Spring Boot ──▶ MySQL · Redis · Kafka · Elasticsearch
```

| 部分 Part | 用途 Used for |
|---|---|
| MySQL 8 + MyBatis-Plus + Flyway | 数据和表结构更新 · data and schema migrations |
| Redis | 登录状态、验证码、限制次数、缓存 · sessions, captchas, rate limits, cache |
| Kafka | 通知、经验和搜索数据的后台处理 · notifications, experience and search indexing |
| Elasticsearch | 搜帖子（话题和回复直接查数据库）· post search (topics and replies are looked up in MySQL) |
| SSE（`/api/post/stream`） | 新帖实时提醒 · live notice of new posts |
| SSE（`/api/notification/stream`） | 有新通知或私信时告诉本人，不带内容 · tells you when something new arrives, without its content |

代码在 `src/main/java/com/yugao` | Code layout:

```text
controller        接口 REST endpoints
service/business  业务逻辑，按功能分文件夹 business logic, one folder per feature
service/data      数据访问 data access
service/limiter   限制次数 rate limits
mapper / domain   MyBatis-Plus 接口和实体 mappers and entities
dto / vo          请求和返回的数据 request and response models
event             Kafka 收发 Kafka producers and consumers
netty             私信用的 WebSocket the WebSocket server for messages
```

**权限 Permissions**：`permission`、`role`、`role_permission`、`user_role` 四张表，接口上用 `@PreAuthorize` 检查，版主可以只管某个板块。
Four tables, checked with `@PreAuthorize`; moderators can be limited to one board.

**登录 Sign-in**：访问令牌 1 小时，刷新令牌 30 天，记录在 Redis 里。一个账号最多同时在 3 个地方登录。
Access tokens last 1 hour and refresh tokens 30 days, tracked in Redis. An account can be signed in on 3 devices at once.

**找回密码 Password reset**：邮件里的六位数 3 分钟内有效，猜错 5 次或用过一次就作废，而且只认当初要验证码的那台设备。改完密码，所有设备都会退出登录。
The six-digit code lasts 3 minutes, dies after 5 wrong guesses or one use, and only works on the device that asked for it. Changing the password signs out every device.

**限次数 Rate limits**：都在 `service/limiter` 一个模块里。数字全写在 `LimitRules.java` 一张表里，按接口限的加一行就生效；要看是谁、发给谁的，在表里加一条，再到 `Limits.java` 加一个方法。别处只能通过 `Limits` 限次数，绕不过去。登录后按账号算，没登录按网络地址算，超过了返回 429 和要等的秒数。每样都有短时间和一天两个上限，脚本放慢了也不能一直刷。发帖、回复和私信的次数在后台“社区”页改。
Everything lives in `service/limiter`. All numbers are in one table, `LimitRules.java`: a limit on an endpoint is one more row; one that depends on who does what to whom also gets a method in `Limits.java`, the only way in from other code. Members are counted by account and guests by address; going over returns 429 with the seconds to wait. Most actions have a short limit and a daily one, so a slow script can't run forever. Limits on posts, replies and messages are set in admin → Community.

## 🔬 测试 | Tests

这几个不用启动别的服务 | These need nothing else running:

```bash
./mvnw test -Dtest='ActionLimiterTest,BrickServiceTest,ContentGuardTest,FileServiceTest,LayoutServiceTest,LimitRulesTest,LimitsTest,MailSettingServiceTest,MentionsTest,QuotesTest,TitleBusinessServiceTest,TopicsTest,VisitorAddressTest'
```

Java 比 22 新时，要再加上 `-DargLine=-Dnet.bytebuddy.experimental=true`，不然有几个会报错。
On Java newer than 22, add that flag as well or a few of them fail.

其余的要先有 MySQL、Redis、Kafka 和 Elasticsearch。
The rest need MySQL, Redis, Kafka and Elasticsearch.

<a id="backup"></a>
## 💾 Backups | 备份与恢复

`docker compose up -d` also starts a `backup` service. Every day at 04:00 it saves the database, uploaded files and the secret key into `./backups/`, and keeps 14 days.
`docker compose up -d` 会同时启动 `backup` 服务：每天凌晨 4 点把数据库、用户上传的文件和密钥存进 `./backups/`，留 14 天。没变过的文件不会重复占空间。

> ⚠️ `backups/` 里有用户的邮箱和密码摘要，不要上传到公开的地方。它和网站在同一台机器上，机器坏了会一起丢，所以还要定期把这个文件夹复制到另一台机器或网盘。
> `backups/` holds user emails and password hashes: keep it private, and copy it to another machine regularly.

马上备份一次 | Back up now:
```bash
docker compose run --rm --entrypoint "sh /scripts/backup.sh" backup
```

恢复 | Restore（现在的数据会先自动另存一份 | the current data is saved first）:
```bash
docker compose run --rm restore                    # 看看有哪些备份 | list backups
docker compose stop gforo-backend
docker compose run --rm restore 20261224_040000    # 换成要恢复的那一份 | pick one
docker compose start gforo-backend
```
