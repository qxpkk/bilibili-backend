# bilibili-backend

仿 bilibili 视频网站的后端服务，基于 **Spring Boot 3 + MyBatis Plus**，提供认证、视频、互动、评论、
观看历史、播放进度、分片投稿、OSS 头像/封面、Elasticsearch 搜索与 Redis 计数等能力，可直接配合前端 SPA 使用。

仓库内不保存任何真实密钥：JWT、OSS、数据库凭据全部通过环境变量注入。

## 功能特性

- **认证**：注册、登录、JWT 签发与校验，统一使用 `Authorization: Bearer <token>`。
- **首页**：轮播图、热搜词。
- **视频**：分页列表、关键词搜索（优先 Elasticsearch，无结果或异常时回退 MySQL）、详情、相关推荐、三连状态。
- **互动**：点赞/取消、投币、收藏/取消、关注/取关，计数冗余在视频/用户表。
- **评论**：一级评论与楼中楼回复。
- **历史与播放**：观看历史增删查；播放进度存 Redis（7 天过期）；播放量 Redis 自增，定时回写 MySQL。
- **用户空间**：资料、投稿、收藏、关注关系、头像上传（OSS）。
- **投稿**：分片上传初始化 → 分片 → 合并（RabbitMQ 异步，含死信队列）→ 封面/元信息 → 发布，支持取消与删除。
- **可选依赖**：Redis、RabbitMQ、Elasticsearch 未启动时应用仍可启动，相关功能自动降级；OSS 配置必填（头像/封面使用），普通浏览不会访问 OSS。

## 技术栈

| 类别 | 选型 |
| --- | --- |
| 语言 / 框架 | Java 17、Spring Boot 3.3.5 |
| 持久层 | MyBatis Plus 3.5.7、MySQL 8 / H2（dev） |
| 缓存 / 队列 / 搜索 | Redis、RabbitMQ、Elasticsearch 8 |
| 对象存储 | 阿里云 OSS |
| 鉴权 | JJWT 0.11.5 |
| 构建 | Maven 3.9+、Lombok |

## 快速开始

### 1. 配置环境变量

启动前必须提供以下变量（缺少 `JWT_SECRET` 或 OSS 必填项会直接启动失败，避免回退到不安全的默认值）：

| 变量 | 必填 | 说明 |
| --- | --- | --- |
| `JWT_SECRET` | 是 | JWT 签名密钥，至少 32 字符，建议随机生成 |
| `OSS_ENDPOINT` | 是 | 例如 `oss-cn-hangzhou.aliyuncs.com` |
| `OSS_ACCESS_KEY_ID` | 是 | 阿里云 AccessKeyId |
| `OSS_ACCESS_KEY_SECRET` | 是 | 阿里云 AccessKeySecret |
| `OSS_BUCKET_NAME` | 是 | Bucket 名称 |
| `OSS_DOMAIN` | 否 | 自定义域名/CDN；留空时拼 `https://{bucket}.{endpoint}` |
| `DB_USERNAME` / `DB_PASSWORD` | mysql profile | 数据库账号密码 |

PowerShell 示例：

```powershell
$env:JWT_SECRET = "<随机长字符串>"
$env:OSS_ENDPOINT = "oss-cn-<地域>.aliyuncs.com"
$env:OSS_ACCESS_KEY_ID = "<AccessKeyId>"
$env:OSS_ACCESS_KEY_SECRET = "<AccessKeySecret>"
$env:OSS_BUCKET_NAME = "<BucketName>"
$env:OSS_DOMAIN = "https://<bucket>.oss-cn-<地域>.aliyuncs.com"   # 可选
```

> 这些值只放在本机环境变量或 IDE 运行配置里，不要写回 `application.yml`，也不要提交到仓库。

### 2. 启动（H2 内存库）

```bash
mvn spring-boot:run -Dspring-boot.run.profiles=dev
```

dev profile 使用 H2 内存库，启动时自动执行 `schema.sql` / `data.sql`，内置演示数据（账号 `qxp` / `123456`）。

- 首页视频：<http://localhost:8080/api/videos>
- 健康检查：<http://localhost:8080/actuator/health>（Redis/RabbitMQ/ES 未启动时整体为 DOWN）
- H2 控制台：<http://localhost:8080/h2-console>（JDBC URL `jdbc:h2:mem:bilibili`，用户 `sa`，空密码）

### 3. 启动（MySQL）

```bash
mysql -u root -p < sql/schema.sql
mysql -u root -p bilibili < sql/data.sql   # 可选

export DB_USERNAME=root          # PowerShell: $env:DB_USERNAME = "root"
export DB_PASSWORD='<密码>'      # PowerShell: $env:DB_PASSWORD = "<密码>"
mvn spring-boot:run -Dspring-boot.run.profiles=mysql
```

脚本说明见 [`sql/README.md`](sql/README.md)。注意默认 profile 是 `mysql`，本地零依赖启动请显式加 `-Dspring-boot.run.profiles=dev`。

## 接口概览

所有接口以 `/api` 开头，统一返回 `{ code, message, data }`；`code=0` 表示成功，
HTTP 状态码与业务码保持一致（业务码不是合法 HTTP 状态时按 400 返回）。

| 模块 | 方法与路径 | 说明 |
| --- | --- | --- |
| 认证 | `POST /api/auth/login`、`POST /api/auth/register` | 登录 / 注册，返回 token 与用户资料 |
| 首页 | `GET /api/banners`、`GET /api/search/hot` | 轮播图 / 热搜词 |
| 视频 | `GET /api/videos`、`GET /api/videos/{id}`、`GET /api/videos/{id}/related`、`GET /api/videos/{id}/interaction` | 列表搜索 / 详情 / 相关推荐 / 三连状态 |
| 互动 | `POST /api/videos/{id}/like`、`DELETE /api/videos/{id}/like`、`POST /api/videos/{id}/coin`、`POST /api/videos/{id}/favorite`、`DELETE /api/videos/{id}/favorite` | 点赞 / 投币 / 收藏 |
| 评论 | `GET /api/videos/{id}/comments`、`POST /api/videos/{id}/comments` | 评论列表 / 发表评论或回复 |
| 关注 | `GET /api/users/{id}/follow`、`POST /api/users/{id}/follow`、`DELETE /api/users/{id}/follow` | 关注状态 / 关注 / 取关 |
| 用户空间 | `GET /api/users/{id}`、`GET /api/users/{id}/videos`、`GET /api/users/{id}/favorites`、`POST /api/users/avatar` | 资料 / 投稿 / 收藏 / 头像 |
| 历史 | `GET /api/me/history`、`POST /api/me/history`、`DELETE /api/me/history/{videoId}`、`DELETE /api/me/history` | 历史列表 / 新增 / 删除单条 / 清空 |
| 播放 | `POST /api/video/progress`、`GET /api/video/progress`、`DELETE /api/video/progress`、`POST /api/video/play` | 播放进度上报 / 读取 / 清除、播放量上报 |
| 投稿 | `POST /api/videos/upload/init`、`POST /api/videos/upload/chunk`、`POST /api/videos/upload/complete`、`POST /api/videos/cover/by-upload`、`POST /api/videos/upload/meta`、`DELETE /api/videos/upload/{uploadId}`、`DELETE /api/videos/{videoId}` | 分片上传、封面、元信息、取消 / 删除 |

鉴权约定：

- 公开读接口（视频、评论、用户空间、轮播/热搜）无需登录；
- 写操作、`/api/me/**`、`/interaction` 及投稿相关接口需要登录，未登录返回 401；
- 前端在请求头携带 `Authorization: Bearer <token>`；
- `GET /api/video/progress` 允许匿名访问，匿名时返回空进度。

## 目录结构

```text
src/main/java/com/bilibili/backend/
├─ BilibiliBackendApplication.java  # 启动类（@MapperScan、分页插件）
├─ common/                          # Result / PageResult / 全局异常
├─ config/                          # Web、Redis、RabbitMQ、OSS 配置
├─ controller/                      # REST 接口（/api/**）
├─ dto/                             # record 形式的出入参
├─ entity/                          # MyBatis Plus 实体
├─ mapper/                          # Mapper 接口（注解 SQL）
├─ mq/                              # 合并消费者与死信消费者
├─ search/                          # ES 索引初始化与视频同步
├─ security/                        # JWT、登录拦截器、CurrentUser
├─ service/                         # 业务逻辑
├─ task/                            # 播放量回写、热门清理/缓存
└─ util/                            # 密码摘要、占位封面/头像、OSS 工具
```

`sql/schema.sql`、`sql/data.sql` 为 MySQL 版；`src/main/resources/` 下是 H2 版，改表结构时两份需同步。

## 数据与演示账号

- 表结构以 [`sql/schema.sql`](sql/schema.sql) 为准；
- `data.sql` 是演示数据，**只在 dev profile 加载**，生产库不要导入；
- 演示账号 `qxp / 123456` 仅用于本地体验。密码哈希为演示实现（SHA-256 + 固定盐），生产环境请改用 BCrypt/Argon2 并删除演示账号。

## 安全与部署提示

- 当前代码与配置中不保存 JWT、OSS、数据库密钥，全部通过环境变量注入；
- `OSS_*` 与 `JWT_SECRET` 缺失时启动失败（fail fast）；
- 本地上传文件写入 `./uploads/`，已加入 `.gitignore`，生产建议改用对象存储；
- 开发默认的 RabbitMQ `guest/guest`、无密码 Redis、ES `localhost:9200` 仅适合本机，部署前请修改；
- MySQL 连接默认 `useSSL=false&allowPublicKeyRetrieval=true`，仅适合本地开发。

## 构建

```bash
mvn -DskipTests package
java -jar target/bilibili-backend-0.1.0.jar
```
