<p align="center"><picture><source media="(prefers-color-scheme: dark)" srcset="docs/cover-dark.webp"><img src="docs/cover.webp" width="100%" alt="Gforo 后端：把楼撑起来的那一半 | The Java backend that holds Gforo up"></picture></p>

<p align="center">
  一个大家一起盖楼的论坛。这里是后端：Java 17 + Spring Boot，负责数据、权限和全部业务。<br>
  A community forum. This is the backend: Java 17 + Spring Boot, holding the data, permissions and business logic.
</p>

<p align="center">
  <a href="#features">功能 Features</a> ·
  <a href="#run">运行 Get started</a> ·
  <a href="#live">上线前 Before going live</a> ·
  <a href="#architecture">结构 Architecture</a> ·
  <a href="#backup">备份 Backups</a> ·
  <a href="https://github.com/Gabri177/gforo-frontend">网站 Site</a>
</p>

<a id="features"></a>
## ✨ 功能 | Features

| 中文 | English |
|---|---|
| **发帖和盖楼**：Markdown、图片、视频、附件、投票、@人、#话题、收藏、分享 | **Posts and replies**: Markdown, pictures, video, files, polls, mentions, topics, favourites, sharing |
| **看帖**：按最新回复、最新发帖或最热排，新帖实时提醒，帖子和回复都能搜 | **Reading**: sort by latest reply, newest or most liked; live notice of new posts; search in posts and replies |
| **砖**：论坛币，发言和被赞能得到，可以送人，也可以凑起来建新板块 | **Bricks**: the forum's coin, earned by taking part; tip others or pool them to open a new board |
| **称号**：按经验升级或由管理员发，图案和动效能换，等级越高能传的文件越大 | **Titles**: earned by experience or given by admins; editable badges; higher levels can upload larger files |
| **来往**：私信、关注、拉黑、通知、网页推送 | **People**: private messages, following, blocking, notifications, web push |
| **登录**：用户名和密码，或者谷歌账号（在后台打开） | **Sign-in**: username and password, or a Google account (turned on in the admin pages) |
| **管理**：板块和分类、公告（能带帖子、排先后）、举报、最新回复、用户、身份和权限、发砖、群发通知、发言限制、屏蔽词、社区规则 | **Admin**: boards and categories, announcements (with linked posts, reorderable), reports, latest replies, users, roles and permissions, bricks, broadcasts, rate limits, blocked words, community rules |


网站长什么样，看 [gforo-frontend](https://github.com/Gabri177/gforo-frontend#readme)，那边有动图。<br>
See [gforo-frontend](https://github.com/Gabri177/gforo-frontend#readme) for a tour of the site.

## 🛠 都能在网页上管 | Run it from the browser

<table>
<tr>
<td width="50%" valign="top">

<picture><source media="(prefers-color-scheme: dark)" srcset="docs/admin-dark.webp"><img src="docs/admin.webp" width="100%" alt="概览和发言限制 | Overview and limits"></picture>

**概览和发言限制** · Overview and limits<br>每天多少帖子和回复一眼看到，发言次数改了马上生效。<br><sub>Daily posts and replies at a glance. Limits take effect the moment you save.</sub>

</td>
<td width="50%" valign="top">

<picture><source media="(prefers-color-scheme: dark)" srcset="docs/announce-dark.webp"><img src="docs/announce.webp" width="100%" alt="公告 | Announcements"></picture>

**公告** · Announcements<br>带上帖子、配图、排先后，右边就是首页上的样子。<br><sub>Attach posts, add a picture, reorder, and preview the home page beside it.</sub>

</td>
</tr>
<tr>
<td width="50%" valign="top">

<picture><source media="(prefers-color-scheme: dark)" srcset="docs/admin-titles-dark.webp"><img src="docs/admin-titles.webp" width="100%" alt="称号 | Titles"></picture>

**称号** · Titles<br>自己起名字、选图案和动效，发给该得的人。<br><sub>Name it, pick a badge and its motion, and give it to whoever earned it.</sub>

</td>
<td width="50%" valign="top">

<picture><source media="(prefers-color-scheme: dark)" srcset="docs/notices-dark.webp"><img src="docs/notices.webp" width="100%" alt="通知和话题 | Notices and topics"></picture>

**通知和话题** · Notices and topics<br>谁回复、点赞、关注了你都会告诉你，同一条内容只提醒一次。<br><sub>Know who replied, liked or followed. One notice per item, never two.</sub>

</td>
</tr>
<tr>
<td width="50%" valign="top">

<picture><source media="(prefers-color-scheme: dark)" srcset="docs/admin-roles-dark.webp"><img src="docs/admin-roles.webp" width="100%" alt="身份和权限 | Roles and permissions"></picture>

**身份和权限** · Roles<br>想要几种身份就建几种，勾上能做的事，再给到人。<br><sub>Make as many roles as you like, tick what each can do, and hand them out.</sub>

</td>
<td width="50%" valign="top">

<picture><source media="(prefers-color-scheme: dark)" srcset="docs/google-dark.webp"><img src="docs/google.webp" width="100%" alt="谷歌登录 | Google sign-in"></picture>

**谷歌登录** · Google sign-in<br>在后台填两样东西就能打开，保存时会先问谷歌填得对不对。<br><sub>Fill in two fields to turn it on. They are checked with Google as you save.</sub>

</td>
</tr>
</table>

<a id="run"></a>
## 🚀 运行 | Getting started

需要 [Docker](https://www.docker.com/products/docker-desktop)（带 Compose）、JDK 17，运行网站还要 Node 20.9 以上。<br>
You need [Docker](https://www.docker.com/products/docker-desktop) with Compose, JDK 17, and Node 20.9 or later for the site.

**1. 下载 | Get the code**

```bash
git clone https://github.com/Gabri177/gforo-backend.git
cd gforo-backend
```

**2. 构建并启动 | Build and start**

```bash
./mvnw -DskipTests package
docker compose up -d
```

接口在 `http://localhost/api`。打开 <http://localhost/api/board> 能看到板块数据，就说明好了。<br>
The API is at `http://localhost/api`. If <http://localhost/api/board> returns the boards, it works.

第一次启动会自己建好表、三个板块、站长账号和登录密钥，不用准备别的。站长的用户名和随机密码这样看：<br>
The first start creates the tables, three boards, the owner account and the sign-in key by itself. Read the owner's username and random password with:

```bash
docker compose exec gforo-backend cat /app/data/first-login.txt
```

登录后到“设置”里改掉密码和邮箱，再删掉这个文件。<br>
Change the password and email in Settings, then delete that file.

> 已经有数据的，直接换成新版本启动就行，表会自动升级，数据不变。有旧的 `init.sql` 想接着用，就在第一次启动后端之前先导入空的 `gforo` 数据库；里面有用户的邮箱和密码摘要，不要提交，也不要发给别人。<br>
> Already have data? Start the new version and the tables upgrade themselves. To keep using an old `init.sql`, import it into the empty `gforo` database before the backend first starts. It holds user emails and password hashes, so never commit or share it.

**3. 启动网站 | Start the site**（换个文件夹 | in another folder）

```bash
git clone https://github.com/Gabri177/gforo-frontend.git
cd gforo-frontend
npm install
npm run build
GFORO_WS_BASE=ws://localhost/ws npm start
```

然后打开 <http://localhost:3000>。<br>
Then open <http://localhost:3000>.

**4. 设置发件邮箱 | Set up email**

注册激活和找回密码要发邮件。用站长账号登录网站，到 `/admin/settings/mail` 填写并测试，不用改配置文件。<br>
Sign-up and password reset send email. Sign in as the owner and fill it in at `/admin/settings/mail`; no config file needed.

<p align="center"><picture><source media="(prefers-color-scheme: dark)" srcset="docs/mails-dark.webp"><img src="docs/mails.webp" width="100%" alt="激活账号、找回密码和测试邮件 | Activation, password reset and test mails"></picture></p>

邮件的样子和文字在 `EmailBuilder.java`，按请求里的 `Accept-Language` 发中文或英文，没带就发中文。<br>
The look and wording live in `EmailBuilder.java`; the language follows `Accept-Language` and defaults to Chinese.

**5. 打开谷歌登录（可选）| Google sign-in (optional)**

用站长账号打开 `/admin/settings/google`，照页面上的五步在谷歌那边建好，再把客户端 ID 和密钥填进来。密钥加密保存，不会再显示。正式网址必须是 HTTPS。<br>
Open `/admin/settings/google` as the owner, follow the five steps shown there, then paste the client ID and secret. The secret is stored encrypted and never shown again. A public address must use HTTPS.

<a id="live"></a>
## 🔒 正式上线前 | Before going live

仓库里的密码都是示例，谁都看得到，上线前一定要换。登录和加密用的密钥不在仓库里，第一次启动时各自生成，存在 `data/`，备份里也有。<br>
The passwords in this repository are public examples. Change every one of them. The sign-in and encryption keys are not in the repository: each install makes its own in `data/`, and backups include them.

| 要做的 To do | 在哪里 Where |
|---|---|
| 换数据库密码 MySQL password | `docker-compose.yml` 的 `MYSQL_ROOT_PASSWORD` 和 mysql 的 healthcheck，再给 `gforo-backend` 加 `SPRING_DATASOURCE_PASSWORD`。只对第一次启动有效，已经有数据的要先在 MySQL 里改 · only applies to a new database |
| 换 Redis 密码 Redis password | `docker-compose.yml` 里有三处：`--requirepass`、healthcheck、`SPRING_DATA_REDIS_PASSWORD` · three places |
| 填网站网址 Site address | 给 `gforo-backend` 加 `FRONTEND_URL`，如 `https://example.com`。激活邮件里的链接用它，不填会指向 `http://localhost:5173` · used in activation emails |
| 开 HTTPS | 放在网站前面。网页推送只有 HTTPS 能用；浏览器不直接连后端 · in front of the site; web push needs it |
| 让限次数认得出访客 Visitor addresses | 网站前面的代理要写 `X-Forwarded-For`，不然所有没登录的人会算成同一个。前面还有 CDN，或者网站和后端不在同一个内网时，把它们的地址写进 `GFORO_TRUSTED_PROXIES` · the proxy in front of the site must set `X-Forwarded-For`; list CDN or public proxy addresses in `GFORO_TRUSTED_PROXIES` |
| 写联系方式 Contact | 后台“社区”页的隐私说明 · in the privacy text, admin → Community |
| 异地备份 Off-site backup | 见下面的[备份与恢复](#backup) · see [Backups](#backup) |

<a id="architecture"></a>
## 🧱 结构 | Architecture

<p align="center"><picture><source media="(prefers-color-scheme: dark)" srcset="docs/architecture-dark.webp"><img src="docs/architecture.webp" width="100%" alt="浏览器经过 gforo-frontend 和 nginx 到 Spring Boot（/api）和 Netty（/ws），后面是 MySQL、Redis、Kafka 和 Elasticsearch | Browser to gforo-frontend to nginx, then Spring Boot on /api and Netty on /ws, backed by MySQL, Redis, Kafka and Elasticsearch"></picture></p>

| 部分 Part | 用途 Used for |
|---|---|
| MySQL 8 + MyBatis-Plus + Flyway | 数据和表结构更新 · data and schema migrations |
| Redis | 登录状态、验证码、限制次数、缓存 · sessions, captchas, rate limits, cache |
| Kafka | 通知、经验和搜索数据的后台处理 · notifications, experience and search indexing |
| Elasticsearch | 搜帖子（话题和回复直接查数据库）· post search (topics and replies are looked up in MySQL) |
| SSE（`/api/post/stream`） | 新帖实时提醒 · live notice of new posts |
| SSE（`/api/notification/stream`） | 有新通知或私信时告诉本人，不带内容 · tells you when something new arrives, without its content |

存好就马上回应，加经验、通知这些慢的事放到后面做，发帖的人不用等。<br>
The reply is saved and answered at once; experience and notices follow in the background.

<p align="center"><picture><source media="(prefers-color-scheme: dark)" srcset="docs/reply-dark.webp"><img src="docs/reply.webp" width="100%" alt="一条回复：检查屏蔽词、限次数、存进 MySQL、记话题、送砖，再由 Kafka 和后台线程加经验、发通知和推送 | One reply: blocked words, rate limits, MySQL, topics, bricks, then experience, notices and push in the background"></picture></p>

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

**权限 Permissions**：`permission`、`role`、`role_permission`、`user_role` 四张表，接口上用 `@PreAuthorize` 检查，版主可以只管某个板块。在后台“身份”里改，没有人能给出自己没有的权限；邮箱和谷歌登录的设置只有站长能动。<br>
Four tables, checked with `@PreAuthorize`; moderators can be limited to one board. Edit them under admin → Roles. Nobody can hand out a permission they lack, and only the owner can change the mail and Google settings.

**登录 Sign-in**：访问令牌 1 小时，刷新令牌 30 天，记录在 Redis 里。一个账号最多同时在 3 个地方登录。<br>
Access tokens last 1 hour and refresh tokens 30 days, tracked in Redis. An account can be signed in on 3 devices at once.

**谷歌登录 Google sign-in**：都在 `service/business/google`。谷歌确认过、而且由谷歌自己管的邮箱（Gmail 和 Workspace），和已有账号一样就直接连上；别的邮箱要先用密码登录，再到“设置”里连。<br>
All in `service/business/google`. An address Google itself runs (Gmail or Workspace) links to the existing account with the same email; for any other address, sign in with the password first and link it in Settings.

**私信 Private messages**：先存进数据库，再告诉双方。没存上就明说没发出去。<br>
A message is saved before either side hears about it. If saving fails, the sender is told.

**找回密码 Password reset**：邮件里的六位数 3 分钟内有效，猜错 5 次或用过一次就作废，而且只认当初要验证码的那台设备。改完密码，所有设备都会退出登录。<br>
The six-digit code lasts 3 minutes, dies after 5 wrong guesses or one use, and only works on the device that asked for it. Changing the password signs out every device.

**限次数 Rate limits**：都在 `service/limiter` 一个模块里。数字全写在 `LimitRules.java` 一张表里，按接口限的加一行就生效；要看是谁、发给谁的，在表里加一条，再到 `Limits.java` 加一个方法。别处只能通过 `Limits` 限次数，绕不过去。登录后按账号算，没登录按网络地址算，超过了返回 429 和要等的秒数。每样都有短时间和一天两个上限，脚本放慢了也不能一直刷。发帖、回复和私信的次数在后台“社区”页改。<br>
Everything lives in `service/limiter`. All numbers are in one table, `LimitRules.java`: a limit on an endpoint is one more row; one that depends on who does what to whom also gets a method in `Limits.java`, the only way in from other code. Members are counted by account and guests by address; going over returns 429 with the seconds to wait. Most actions have a short limit and a daily one, so a slow script can't run forever. Limits on posts, replies and messages are set in admin → Community.

## 🔬 测试 | Tests

这几个不用启动别的服务 | These need nothing else running:

```bash
./mvnw test -Dtest='ActionLimiterTest,BrickServiceTest,ChatMessageDispatcherTest,ContentGuardTest,FileServiceTest,GoogleSignInTest,LayoutServiceTest,LimitRulesTest,LimitsTest,MailSettingServiceTest,MentionsTest,QuotesTest,RoleRulesTest,SignInKeyTest,TitleBusinessServiceTest,TopicsTest,VisitorAddressTest'
```

Java 比 22 新时，要再加上 `-DargLine=-Dnet.bytebuddy.experimental=true`，不然有几个会报错。<br>
On Java newer than 22, add that flag as well or a few of them fail.

其余的要先有 MySQL、Redis、Kafka 和 Elasticsearch。<br>
The rest need MySQL, Redis, Kafka and Elasticsearch.

<a id="backup"></a>
## 💾 Backups | 备份与恢复

`docker compose up -d` also starts a `backup` service. Every day at 04:00 it saves the database, uploaded files and the secret key into `./backups/`, and keeps 14 days.
`docker compose up -d` 会同时启动 `backup` 服务：每天凌晨 4 点把数据库、用户上传的文件和密钥存进 `./backups/`，留 14 天。没变过的文件不会重复占空间。

> ⚠️ `backups/` 里有用户的邮箱和密码摘要，不要上传到公开的地方。它和网站在同一台机器上，机器坏了会一起丢，所以还要定期把这个文件夹复制到另一台机器或网盘。<br>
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
