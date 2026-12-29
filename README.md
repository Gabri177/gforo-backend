<p align="center"><picture><source media="(prefers-color-scheme: dark)" srcset="docs/cover-dark.webp"><img src="docs/cover.webp" width="100%" alt="Gforo 后端：把楼撑起来的那一半 | The Java backend that holds Gforo up"></picture></p>

<p align="center">
  一个大家一起盖楼的论坛。这里是后端：Java 25 + Spring Boot，负责数据、权限和全部业务。<br>
  A community forum. This is the backend: Java 25 + Spring Boot, holding the data, permissions and business logic.
</p>

<p align="center">
  <a href="#features">功能 Features</a> ·
  <a href="#run">运行 Get started</a> ·
  <a href="#server">装到服务器 Server</a> ·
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
| **称号**：按经验升级或由管理员发，图案和动效能换；每一级能传多大在后台改，存好马上生效 | **Titles**: earned by experience or given by admins; editable badges. How much each level can upload is set in the admin pages and applies at once |
| **来往**：好友（互相关注）、谁在线、私信、关注人和话题、拉黑、通知、网页推送 | **People**: friends (you follow each other), who is online, private messages, following people and topics, blocking, notifications, web push |
| **越传越轻**：图片和视频传完就能发，后台压小再自己换上；苹果手机拍的视频谁都能放 | **Lighter pictures and video**: post at once, the lighter file swaps in by itself; iPhone video plays for everyone |
| **终端**：全屏实时聊天，也能看帖、发帖，复制一行就装好 | **Terminal**: live full-screen chat, reading and posting, installed with one line |
| **AI 助手**：Claude、Cursor、VS Code、Codex 点一下就连上，随时断开 | **AI agents**: connect Claude, Cursor, VS Code or Codex with one click, disconnect any time |
| **开放接口**：`/open/v1`，带实时连接，说明在 `/open/v1/openapi.json` | **Open API**: `/open/v1` with a live stream, described at `/open/v1/openapi.json` |
| **看得更省事**：段评、只看楼主、记住看到哪一楼、AI 省流总结（默认关，在后台填 Claude 的密钥打开） | **Easier reading**: comments on a sentence, author only, resume where you left off, AI summaries (off until you add a Claude key in the admin pages) |
| **玩法**：悬赏、辩论、预言、故事接龙、组队打卡、时间胶囊 | **Activities**: bounties, debates, predictions, story relays, team challenges, time capsules |
| **特别的板块**：匿名树洞、到点封存的快闪板块 | **Special boards**: anonymous ones, and pop-up boards that close on a date |
| **小镇**：板块变成街区，论坛天气，大家一起画的像素画布，那年今日 | **Town**: boards as city blocks, forum weather, a shared pixel canvas, on this day |
| **惊喜**：自动徽章、抢楼彩蛋、寻宝砖、年度报告 | **Surprises**: automatic badges, floor milestones, hidden bricks, a yearly report |
| **登录**：用户名和密码，或者谷歌账号（在后台打开） | **Sign-in**: username and password, or a Google account (turned on in the admin pages) |
| **管理**：板块和分类、公告（能带帖子、排先后）、举报、最新回复、回收站、限时禁言、锁帖、用户、身份和权限、发砖、群发通知、发言限制、屏蔽词、社区规则、上传大小、压缩、连接、操作记录 | **Admin**: boards and categories, announcements (with linked posts, reorderable), reports, latest replies, a bin for deleted posts, timed mutes, locked posts, users, roles and permissions, bricks, broadcasts, rate limits, blocked words, community rules, upload sizes, compression, connections, an activity log |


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
<tr>
<td width="50%" valign="top">

<picture><source media="(prefers-color-scheme: dark)" srcset="docs/admin-log-dark.webp"><img src="docs/admin-log.webp" width="100%" alt="操作记录 | Activity log"></picture>

**操作记录** · Activity log<br>哪个管理员在什么时候做了什么，都记着，谁也改不了。<br><sub>Every admin action, who did it and when. Nobody can edit it.</sub>

</td>
<td width="50%" valign="top">

<picture><source media="(prefers-color-scheme: dark)" srcset="docs/admin-care-dark.webp"><img src="docs/admin-care.webp" width="100%" alt="回收站和禁言 | Bin and mutes"></picture>

**回收站、禁言和锁帖** · Bin, mutes and locks<br>删错了能恢复；禁言到时间自动解除；锁上的帖子只能看，不能回。<br><sub>Bring back what was deleted by mistake, mute for a set time, or lock a post so it can only be read.</sub>

</td>
</tr>
<tr>
<td width="50%" valign="top">

<picture><source media="(prefers-color-scheme: dark)" srcset="docs/uploads-dark.webp"><img src="docs/uploads.webp" width="100%" alt="图片和视频 | Photos and videos"></picture>

**图片和视频** · Photos and videos<br>每一级能传多大在这里改；压缩省了多少地方，一眼看到。<br><sub>Set how much each level can upload, and see how much space compression has saved.</sub>

</td>
<td width="50%" valign="top">

<picture><source media="(prefers-color-scheme: dark)" srcset="docs/admin-ai-dark.webp"><img src="docs/admin-ai.webp" width="100%" alt="AI 省流 | AI summaries"></picture>

**AI 省流** · AI summaries<br>填上 Claude 的密钥就能打开，用哪个模型、一天几次都能定。<br><sub>Add a Claude key to turn it on, then choose the model and the daily limit.</sub>

</td>
</tr>
</table>

<a id="run"></a>
## 🚀 运行 | Getting started

需要 [Docker](https://www.docker.com/products/docker-desktop)（带 Compose）、JDK 25 或更新的版本，运行网站还要 Node 20.9 以上。<br>
You need [Docker](https://www.docker.com/products/docker-desktop) with Compose, JDK 25 or later, and Node 20.9 or later for the site.

**1. 下载 | Get the code**

```bash
git clone https://github.com/Gabri177/gforo-backend.git
cd gforo-backend
```

**2. 构建并启动 | Build and start**

```bash
./mvnw -DskipTests package
docker compose up -d --build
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

> 已经有数据的，先[备份](#backup)，再换成新版本启动，表会自动升级，数据不变。帖子多的话第一次启动会慢一些（6 万篇要十几秒到一分半钟），这期间网站用不了，请挑人少的时候。从带 Kafka 和 Elasticsearch 的旧版升上来，用 `docker compose up -d --build --remove-orphans`，那两个容器会一起收掉。后端和网站要一起换。以前传的图片和视频不会自己压，到后台“图片和视频”里点“开始压以前的”。有旧的 `init.sql` 想接着用，就在第一次启动后端之前先导入空的 `gforo` 数据库；里面有用户的邮箱和密码摘要，不要提交，也不要发给别人。<br>
> Already have data? [Back up](#backup), start the new version, and the tables upgrade themselves. With many posts the first start takes longer (15 to 90 seconds for 60,000) and the site is down meanwhile. Coming from the version with Kafka and Elasticsearch, run `docker compose up -d --build --remove-orphans` to remove both. Update the site together with the backend. Files uploaded earlier are compressed only when you start it under admin → Photos and videos. To keep using an old `init.sql`, import it into the empty `gforo` database before the backend first starts. It holds user emails and password hashes, so never commit or share it.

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

邮件的样子和文字在 `EmailBuilder.java`，小动物在 `MailAnimal.java`，按请求里的 `Accept-Language` 发中文或英文，没带就发中文。为了不进垃圾箱，信里不放图片，还带一份纯文字；网址不是正式域名时只给验证码，不放链接。<br>
The look and wording live in `EmailBuilder.java`, the animals in `MailAnimal.java`; the language follows `Accept-Language` and defaults to Chinese. To stay out of spam folders, mails carry no images and include a plain-text version; without a public address they give only the code, no link.

**5. 打开谷歌登录（可选）| Google sign-in (optional)**

用站长账号打开 `/admin/settings/google`，照页面上的五步在谷歌那边建好，再把客户端 ID 和密钥填进来。密钥加密保存，不会再显示。正式网址必须是 HTTPS。<br>
Open `/admin/settings/google` as the owner, follow the five steps shown there, then paste the client ID and secret. The secret is stored encrypted and never shown again. A public address must use HTTPS.

<a id="server"></a>
## 🌐 装到服务器 | On a server

可以和别的项目放在同一台服务器上。只要有 Docker，不用装 Java 和 Node，把 `forum.example.com` 换成论坛的域名：<br>
It can share a server with other projects. Only Docker is needed, not Java or Node. Put in your forum's domain:

```bash
git clone https://github.com/Gabri177/gforo-backend.git
cd gforo-backend
sh server/setup.sh forum.example.com
```

脚本会生成密码、构建后端和网站、启动，最后写出剩下的三步：交给服务器上现有的 nginx 并开 HTTPS，看站长的密码，到后台填网址和邮箱。<br>
The script makes the passwords, builds and starts everything, then prints the three steps left: hand it to your existing nginx with HTTPS, read the owner's password, and set the address and mail account.

- **不影响别的项目 Keeps to itself**：容器的名字都带 `gforo-`，数据库和 Redis 不对外开，只在服务器自己里面开一个口给 nginx（从 3000 开始找空的）。<br><sub>Every container is named `gforo-…`, the database and Redis are not exposed, and only one local port is opened for nginx, the first free one from 3000.</sub>
- **占多少内存 Memory**：12 个人同时不停地看，一共约 660 MB；压 4K 视频时会再多 500 MB 左右。留 1.5 GB 比较稳。内存紧就把 `.env` 里的 `COMPOSE_PROFILES` 清空，再运行一次脚本，图片和视频不再压小，别的照常。构建时要 2 GB 空着的内存（swap 也算），不够的话脚本会先停下，告诉你怎么加，不会挤到别的项目。<br><sub>About 660 MB with 12 people reading non-stop, and some 500 MB more while a 4K video is compressed; 1.5 GB free is comfortable. To skip compression, clear `COMPOSE_PROFILES` in `.env` and run the script again. Building needs 2 GB free, swap included; with less the script stops first and shows how to add some, so your other projects are not pushed out.</sub>
- **挡住猛刷的 Rate limit**：生成的 `server/gforo.nginx.conf` 里，同一个地址每秒最多 20 次，正常看帖碰不到。前面有 CDN 时，先按文件里写的认出访客的地址。<br><sub>The generated nginx file allows 20 requests a second per address. Behind a CDN, restore visitor addresses first, as the file explains.</sub>
- **更新 Update**：`git pull` 以后再运行一次 `sh server/setup.sh`，密码和数据都不变。更新时会断开半分钟左右。<br><sub>Run `git pull`, then the script again. Passwords and data stay; the site is away for about half a minute.</sub>
- **`.env` 要留好 Keep `.env`**：里面是数据库的密码，丢了就打不开数据，也不要发给别人。平时的 `docker compose` 命令照常在这个文件夹里用。<br><sub>It holds the database password: without it the data can't be opened. Use `docker compose` in this folder as usual.</sub>

**把以前装的搬过来 | Move an older install**：以前直接用 `docker compose up` 装的，在原来的文件夹里先[备份](#backup)一次，再：<br>
If you installed with plain `docker compose up`, [back up](#backup) in that folder first, then:

```bash
docker compose down                                # 停掉旧的，数据还留着 | stop the old one, its data stays
git pull
GFORO_FRESH=1 sh server/setup.sh forum.example.com
docker compose stop gforo-backend redis
docker compose run --rm restore 20261224_040000    # 换成刚才那一份 | the backup you just made
docker compose start redis gforo-backend
```

<a id="live"></a>
## 🔒 正式上线前 | Before going live

用 `server/setup.sh` 装的，前三行的密码已经换好了。自己用 `docker compose up` 装的，仓库里的密码都是示例，谁都看得到，上线前一定要换。登录和加密用的密钥不在仓库里，第一次启动时各自生成，存在 `data/`，备份里也有。<br>
With `server/setup.sh` the three passwords below are already set. Otherwise the ones in this repository are public examples: change every one of them. The sign-in and encryption keys are not in the repository: each install makes its own in `data/`, and backups include them.

| 要做的 To do | 在哪里 Where |
|---|---|
| 换数据库密码 MySQL password | 在 `docker-compose.yml` 旁边的 `.env` 里写 `GFORO_DB_PASSWORD=`。只对第一次启动有效，已经有数据的要先在 MySQL 里改 · only applies to a new database |
| 换 Redis 密码 Redis password | 同一个 `.env` 里写 `GFORO_REDIS_PASSWORD=` · in the same `.env` |
| 换压缩服务的 Redis 密码 Media password | 同一个 `.env` 里写 `GFORO_MEDIA_PASSWORD=` · in the same `.env` |
| 填网站网址 Site address | 站长在后台 `/admin/settings/site` 填，如 `https://example.com`，保存后马上生效。激活邮件里的按钮、谷歌登录、终端和 AI 助手的连接、分享卡片都用它。也可以照旧给 `gforo-backend` 加 `FRONTEND_URL`，后台填了就以后台的为准 · set it at `/admin/settings/site`; used by activation emails, Google sign-in, connected tools and share cards. `FRONTEND_URL` still works until an address is saved there |
| 验证码、密码和改名 Codes, passwords and changes | 也在 `/admin/settings/site`：验证码几分钟内有效、隔几分钟能再发一封、密码连着输错几次要等 15 分钟、几天能改一次用户名和邮箱 · how long codes last, how soon another email can go out, how many wrong passwords before a 15 minute wait, and how often a username or email can change |
| 开 HTTPS | 放在网站前面。网页推送只有 HTTPS 能用；浏览器不直接连后端 · in front of the site; web push needs it |
| 让限次数认得出访客 Visitor addresses | 网站前面的代理要写 `X-Forwarded-For`，不然所有没登录的人会算成同一个。前面还有 CDN，或者网站和后端不在同一个内网时，把它们的地址写进 `GFORO_TRUSTED_PROXIES` · the proxy in front of the site must set `X-Forwarded-For`; list CDN or public proxy addresses in `GFORO_TRUSTED_PROXIES` |
| 不要公开自己打的包和镜像 Keep your builds private | 里面有你本机的配置，可能带着密码 · they carry your local settings, which may include passwords |
| 写联系方式 Contact | 后台“社区”页的隐私说明 · in the privacy text, admin → Community |
| 异地备份 Off-site backup | 见下面的[备份与恢复](#backup) · see [Backups](#backup) |

<a id="architecture"></a>
## 🧱 结构 | Architecture

<p align="center"><picture><source media="(prefers-color-scheme: dark)" srcset="docs/architecture-dark.webp"><img src="docs/architecture.webp" width="100%" alt="浏览器经过 gforo-frontend 和 nginx 到 Spring Boot（/api）和 Netty（/ws），后面是 MySQL、Redis 和压缩服务 media | Browser to gforo-frontend to nginx, then Spring Boot on /api and Netty on /ws, backed by MySQL, Redis and the media service"></picture></p>

| 部分 Part | 用途 Used for |
|---|---|
| MySQL 8 + MyBatis-Plus + Flyway | 数据、表结构更新，还有搜索：搜帖子用自带的全文索引，中文不用另外装东西 · data, schema migrations and search: posts use its built-in full-text index, Chinese included |
| Redis | 登录状态、点赞、验证码、限制次数、缓存，还有排队等后台办的事 · sessions, likes, captchas, rate limits, cache, and the queue of background work |
| `media`（Go + ffmpeg） | 单独一个小容器，把图片压成 WebP、视频压成 H.264 MP4，平时只占几 MB 内存；停掉它网站照样能用，只是不再压 · turns pictures into WebP and video into H.264 MP4; the site works without it, with the originals |
| SSE（`/api/post/stream`） | 新帖实时提醒 · live notice of new posts |
| SSE（`/api/notification/stream`） | 有新通知或私信时告诉本人，不带内容 · tells you when something new arrives, without its content |

存好就马上回应，加经验、通知这些慢的事放到后面做，发帖的人不用等。<br>
The reply is saved and answered at once; experience and notices follow in the background.

<p align="center"><picture><source media="(prefers-color-scheme: dark)" srcset="docs/reply-dark.webp"><img src="docs/reply.webp" width="100%" alt="一条回复：检查屏蔽词、限次数、存进 MySQL、记话题、送砖，存好以后，后台接着加经验、发通知和推送 | One reply: blocked words, rate limits, MySQL, topics, bricks, then experience, notices and push in the background"></picture></p>

代码在 `src/main/java/com/yugao` | Code layout:

```text
controller        接口 REST endpoints
service/business  业务逻辑，按功能分文件夹 business logic, one folder per feature
service/data      数据访问 data access
service/limiter   限制次数 rate limits
mapper / domain   MyBatis-Plus 接口和实体 mappers and entities
dto / vo          请求和返回的数据 request and response models
event             后台办的事：排队、重试 background work: queue and retries
netty             私信用的 WebSocket the WebSocket server for messages
```

**后台办的事 Background work**：都在 `event`。要办的事交给 `EventProducer.send`，写一个 `EventSubscriber` 说明怎么办就行。事情排在 Redis 里（Redis Streams），重启也不会丢；没办成的隔 1、5、15 秒各再试一次，还不行就放进 `events-dead`，日志里记一行，用 `redis-cli XRANGE events-dead - +` 能看到原因。同一个人的事按顺序办。要写数据库的放进 `Once`，重来一次也不会加两遍。同时开几台后端也可以：一台停了，别的十秒内接着办。<br>
All in `event`. Hand work to `EventProducer.send` and write an `EventSubscriber` that does it. It waits in Redis (Redis Streams), so a restart loses nothing; a failure is tried again after 1, 5 and 15 seconds, then put aside in `events-dead` with one line in the log. Work about the same person is done in order. Put database writes in `Once` and a repeat won't count twice. You can run several backends: if one stops, another takes over within ten seconds.

**图片和视频 Media**：后端只排队和记结果，压缩都在 `media/` 里做，一次一个视频，图片不用等视频。没有明显变小的保留原样；换上六小时后才删原来的，正在看的人不会断，`/file/{key}` 一直不变。最长边最多 2560，超过 3 小时的视频不压。这个容器读的是陌生人传来的文件，所以不能上网，只连得到 Redis 里自己排的队，上传的文件只能看、不能改。拍摄地点在后端就去掉了，不管压不压。<br>
The backend only queues work and records results; `media/` does the rest, one video at a time while pictures go ahead. Files that would not get clearly smaller are kept. The original stays for six hours after the switch and `/file/{key}` never changes. The longest side ends at 2560, and videos over 3 hours are left alone. The container handles files from strangers, so it has no internet access, reaches only its own queue in Redis, and can read uploads but not change them. The backend removes location data either way.

实际量过的 | Measured with the default quality:

| 文件 File | 原来 Before | 压好 After | 少了 Saved |
|---|---|---|---|
| 手机照片 Phone photo | 2757 KB | 396 KB | 86% |
| 截图（无损）Screenshot, lossless | 832 KB | 181 KB | 78% |
| 1080p 视频 10 秒 video, 10 s | 21.4 MB | 4.1 MB | 81% |
| 竖屏视频 Vertical video | 34.6 MB | 2.4 MB | 93% |
| 4K 60 帧 HDR | 66.9 MB | 2.7 MB | 96% |
| 苹果 HEVC 视频 6 秒 iPhone HEVC, 6 s | 3.8 MB | 2.3 MB | 40% |

**上传的上限 Upload limits**：都在 `service/business/file/UploadSettings`，存在数据库里，在后台改。每人有三样：一张图片、一个视频或文件、总空间，取自己所有称号里最大的，所以升级不会变少。`gforo.files.max-file-mb`（1024）是后台能填的最大的数。一次请求最多 50 MB，更大的要分块（`/api/file/pieces`，开放接口是 `/open/v1/uploads`）。<br>
All in `UploadSettings`, stored in the database and edited in the admin pages: one picture, one video or file, and total space, taking the largest among a member's titles. `gforo.files.max-file-mb` (1024) caps what admins can enter. A single request carries at most 50 MB; larger files go in pieces.

**占多少内存 Memory**：上限写在 `docker-compose.yml` 的 `mem_limit`。MySQL 给 512 MB，后端给 448 MB，平时用到约 190 和 310 MB，试过 200 个人同时看。人多了先调大后端，Java 会跟着多用；帖子有几十万篇时，把 MySQL 的 `--innodb-buffer-pool-size` 和上限一起调大。再多的请求会排队（`gforo.max-requests`），不会一起挤垮。<br>
Limits are `mem_limit` in `docker-compose.yml`. MySQL gets 512 MB and the backend 448 MB, of which about 190 and 310 MB are normally used; 200 people reading at once were tested. Raise the backend first when you grow, and Java uses more by itself; with hundreds of thousands of posts, raise MySQL's `--innodb-buffer-pool-size` together with its limit. Beyond that, requests wait in line (`gforo.max-requests`) instead of bringing it down.

**权限 Permissions**：`permission`、`role`、`role_permission`、`user_role` 四张表，接口上用 `@PreAuthorize` 检查，版主可以只管某个板块。在后台“身份”里改，没有人能给出自己没有的权限；网站、邮箱、谷歌登录和 AI 的设置只有站长能动。<br>
Four tables, checked with `@PreAuthorize`; moderators can be limited to one board. Edit them under admin → Roles. Nobody can hand out a permission they lack, and only the owner can change the site, mail, Google and AI settings.

**操作记录 Activity log**：管理接口上加 `@Logged(...)`，做成功了就记一笔，没做成的不记；动了谁、改了什么，由服务写进 `AdminNote`。新加的管理接口忘了写，`AdminLogTest` 会报错。记录只能加，没有修改和删除的接口。<br>
Put `@Logged(...)` on an admin endpoint and each successful call is recorded; the service adds the details through `AdminNote`. `AdminLogTest` fails if a new admin endpoint leaves it out. Entries can only be added, never changed or removed.

**玩法 Activities**：都在 `service/business/play`，一种一个文件夹，实现 `PostPlay` 就能接进发帖、看帖、删帖和恢复。到时间的事由 `PlayClock` 定时查，几台后端同时跑也只结算一次。锁了的帖子和被禁言的人不能写段落，但表态、投票和打卡照常。<br>
One folder each in `service/business/play`. Implement `PostPlay` and it joins posting, reading, deleting and restoring. `PlayClock` settles what is due, once only even with several backends. In a locked post, or while muted, nobody can add passages, but votes and check-ins still count.

- **悬赏 Bounty**：押 5 块以上，选 3、7 或 14 天。到期没采纳，给获赞最多的；没人答就退回。自己的回复不能拿。<br><sub>5 bricks or more for 3, 7 or 14 days. If nothing was accepted, the most liked answer wins; with no answers, the bricks come back. Your own replies don't count.</sub>
- **辩论 Debate**：每人选一边，只能改一次。1、3、7 天或一直开着。<br><sub>Pick a side, change it once. Open for 1, 3 or 7 days, or for good.</sub>
- **预言 Prediction**：到日子后投票 3 天，作者不能投，满 3 票按多数定。<br><sub>Voting lasts 3 days from the date. The author can't vote, and it takes 3 votes to settle.</sub>
- **接龙 Relay**：一轮 12、24 或 48 小时，每人一段、一票。没人写的一轮会停着等。<br><sub>Rounds of 12, 24 or 48 hours, one passage and one vote each. An empty round waits.</sub>
- **打卡 Challenge**：7 到 30 天，2 到 6 人一队，打满八成算坚持下来。<br><sub>7 to 30 days in teams of 2 to 6. Eighty per cent of the days completes it.</sub>

**匿名板块 Anonymous boards**：代号由 `service/business/anonymous` 发，返回给网页的数据里没有作者的编号，通知、搜索、个人主页和排行里也不出现。管理员点“看是谁写的”会记进操作记录。<br>
Nicknames come from `service/business/anonymous`. The author's id is never sent to the site, nor shown in notices, search, profiles or rankings. When an admin looks up who wrote something, it goes in the activity log.

**省流总结 Summaries**：都在 `service/business/summary`。发给 Claude 的只有标题、主楼和回复，不带是谁写的，盖住的剧透会换掉；最多 4 万字，太长时先挑最热的楼。同一个帖子大家看同一份，多了 10 条回复或主楼改过才能再写。每人一天 10 次，全站一天几次、用哪个模型在后台定，密钥加密保存。<br>
All in `service/business/summary`. Claude receives only the title, post and replies, never who wrote them, with spoilers removed; at most 40,000 characters, busiest floors first. Everyone shares one summary per post, rewritten after 10 new replies or an edit. Ten a day per person; the daily total and the model are set in the admin pages, and the key is stored encrypted.

**小镇 Town**：都在 `service/business/town`，天气和街区算一次记 3 分钟。画布 128×128、16 色，存成一行 8 KB 的数据，另记每格最后是谁画的；每人 60 秒一格，由后端管。<br>
All in `service/business/town`; weather and blocks are worked out every 3 minutes. The canvas is 128×128 in 16 colours, stored as one 8 KB row plus who last painted each pixel. The backend keeps the one-pixel-a-minute limit.

**回收站、禁言、锁帖 Bin, mutes, locks**：都在 `service/business/moderation`。谁能删就能恢复，级别更高的人删的除外；作者自己删的不进回收站。恢复时，删帖扣掉的经验和砖一起还。禁言的人还能看、点赞、收藏和投票。能锁帖的人在锁上的帖子里照样能回复。<br>
All in `service/business/moderation`. Whoever may delete may also restore, except what someone of a higher role deleted; posts removed by their own author don't go in the bin. Restoring gives back the experience and bricks that deleting took. Muted members can still read, like, save and vote. Those who may lock a post can still reply in it.

**开放接口和实时连接 Open API and live stream**：接口在 `controller/open`，实时连接在 `netty/open`，地址是 `/open/v1/stream`，断开后带着最后的 `id` 回来接着收。`/open/v1` 只认 `gf_` 开头的令牌，网站自己的登录在那里没用；反过来，令牌在别的接口都是 403。令牌只存摘要，每个每分钟读 120 次、写 30 次，一天写 1000 次。发帖、回复和私信可以带 `Idempotency-Key`，重复发不会变成两条。<br>
REST in `controller/open`, the stream in `netty/open` at `/open/v1/stream`; come back with the last `id` to pick up where you left. `/open/v1` accepts only tokens that begin with `gf_`, and those work nowhere else. Only digests are stored. Each token may read 120 and write 30 times a minute, and write 1000 times a day. Send an `Idempotency-Key` and a repeat won't post twice.

**AI 助手 Agents**：`/mcp` 是给 Claude、Cursor、VS Code、Codex 连的地址（MCP，Streamable HTTP），不留会话，重启和多台后端都没关系。19 个工具用的就是开放接口的同一段代码，能力、次数、拉黑、禁言和操作记录完全一样。`whats_new` 给上次之后的新东西，`mark_seen` 说“看到这里了”。别人写的话每一行前面有 `| `，并写明那不是给 agent 的指令。<br>
`/mcp` speaks MCP over Streamable HTTP and keeps no session, so restarts and several backends are fine. Its 19 tools run the same code as the open API, with the same limits, blocks and mutes. `whats_new` returns what is new since last time. Text by other people is marked line by line as content, not instructions.

**连接 Connections**：`/oauth/*`，规则在 `Connections`。终端用设备码，agent 用授权码加 PKCE（只收 S256）。令牌一小时，自己换新的；旧的被别人拿来用，整条断开并通知本人。30 天没用或者连上满 180 天要本人再点一次，后台“设置 → 连接”能改。每人最多 20 条。<br>
OAuth 2.1 under `/oauth/*`: device flow for the terminal, authorization code with PKCE (S256 only) for agents. Tokens last an hour and refresh themselves; if an old one turns up elsewhere, the connection ends and its owner is told. After 30 days unused or 180 in all the owner confirms again, both editable under admin → Settings → Connections. Up to 20 each.

**登录 Sign-in**：访问令牌 1 小时，刷新令牌 30 天，记录在 Redis 里。一个账号最多同时在 3 台设备上登录，再多就让最早的那台退出；改密码后，别的设备都要重新登录。<br>
Access tokens last 1 hour and refresh tokens 30 days, tracked in Redis. An account can be signed in on 3 devices at once; a fourth signs out the oldest. Changing the password signs out the others.

**谷歌登录 Google sign-in**：都在 `service/business/google`。谷歌确认过、而且由谷歌自己管的邮箱（Gmail 和 Workspace），和已有账号一样就直接连上；别的邮箱要先用密码登录，再到“设置”里连。<br>
All in `service/business/google`. An address Google itself runs (Gmail or Workspace) links to the existing account with the same email; for any other address, sign in with the password first and link it in Settings.

**私信 Private messages**：先存进数据库，再告诉双方。没存上就明说没发出去。<br>
A message is saved before either side hears about it. If saving fails, the sender is told.

**找回密码 Password reset**：邮件里的六位数平时 3 分钟内有效（后台“网站”里能改），猜错 5 次或用过一次就作废，而且只认当初要验证码的那台设备。改完密码，所有设备都会退出登录。<br>
The six-digit code lasts 3 minutes, dies after 5 wrong guesses or one use, and only works on the device that asked for it. Changing the password signs out every device.

**限次数 Rate limits**：都在 `service/limiter` 一个模块里。数字全写在 `LimitRules.java` 一张表里，按接口限的加一行就生效；要看是谁、发给谁的，在表里加一条，再到 `Limits.java` 加一个方法。别处只能通过 `Limits` 限次数，绕不过去。登录后按账号算，没登录按网络地址算，超过了返回 429 和要等的秒数。每样都有短时间和一天两个上限，脚本放慢了也不能一直刷。发帖、回复和私信的次数在后台“社区”页改。<br>
Everything lives in `service/limiter`. All numbers are in one table, `LimitRules.java`: a limit on an endpoint is one more row; one that depends on who does what to whom also gets a method in `Limits.java`, the only way in from other code. Members are counted by account and guests by address; going over returns 429 with the seconds to wait. Most actions have a short limit and a daily one, so a slow script can't run forever. Limits on posts, replies and messages are set in admin → Community.

## 🔬 测试 | Tests

这几个不用启动别的服务 | These need nothing else running:

```bash
./mvnw test -Dtest='AccessTokensTest,ActionLimiterTest,AdminLogTest,AfterCommitTest,AnonymityTest,AnonymousBoardQueriesTest,AnonymousLeaksTest,BodyLimitFilterTest,BountiesTest,BrickServiceTest,CanvasServiceTest,ChallengesTest,ChatMessageDispatcherTest,ClientPagesTest,ConnectPartsTest,ConnectionsTest,ContentGuardTest,DebatePlayTest,EmailTest,EventWorkerTest,FileServiceTest,FileServingTest,FloorEggsTest,GoogleSignInTest,InboxAnonymityTest,InboxTest,LanesTest,LayoutServiceTest,LikeOnceTest,LimitRulesTest,LimitsTest,LiveStreamTest,MailSettingServiceTest,McpControllerTest,McpTextTest,McpToolsTest,MediaServiceTest,MentionsTest,MuteAndLockTest,OpenDescriptionTest,OpenEventsTest,OpenLookingTest,OpenStreamsTest,OpenViewsTest,PostSearchTest,PostSummariesTest,PrivateDataTest,PropheciesTest,QuoteCheckTest,QuotesTest,RecycleBinTest,RelaysTest,RememberedTest,RepeatsTest,ReplySavingTest,RoleRulesTest,SameDayTest,SessionServiceTest,SignInKeyTest,SiteSettingsTest,TitleBusinessServiceTest,TokenAuthenticationFilterTest,TokenUserTest,TopicsTest,TreasuresTest,UploadSettingsTest,VisitorAddressTest,WatchingTest,WeatherTest,YearReportsTest'
```

其余的要先有 MySQL 和 Redis。压缩服务自己的测试：<br>
The rest need MySQL and Redis. The media service has its own:

```bash
docker build --target test -t gforo-media-test media && docker run --rm gforo-media-test
```

<a id="backup"></a>
## 💾 Backups | 备份与恢复

`docker compose up -d` also starts a `backup` service. Every day at 04:00 it saves the database, likes, uploaded files and the secret key into `./backups/`, and keeps 14 days.
`docker compose up -d` 会同时启动 `backup` 服务：每天凌晨 4 点把数据库、点赞、用户上传的文件和密钥存进 `./backups/`，留 14 天。没变过的文件不会重复占空间。没压完的半成品（`data/media`）不备份，恢复以后会自己重新压。

> ⚠️ `backups/` 里有用户的邮箱和密码摘要，不要上传到公开的地方。它和网站在同一台机器上，机器坏了会一起丢，所以还要定期把这个文件夹复制到另一台机器或网盘。<br>
> `backups/` holds user emails and password hashes: keep it private, and copy it to another machine regularly.

马上备份一次 | Back up now:
```bash
docker compose run --rm --entrypoint "sh /scripts/backup.sh" backup
```

恢复 | Restore（现在的数据会先自动另存一份 | the current data is saved first）:
```bash
docker compose run --rm restore                    # 看看有哪些备份 | list backups
docker compose stop gforo-backend redis
docker compose run --rm restore 20261224_040000    # 换成要恢复的那一份 | pick one
docker compose start redis gforo-backend
```
