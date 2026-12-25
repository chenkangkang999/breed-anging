# 东软颐养中心 · 后端微服务

本工程以组员的 [颐养单体后端](../backend/README.md) 和原有微服务模块为基础，完成「专业方向强化课程4」的微服务改造，保留颐养项目的客户、床位、护理、管家、膳食、审批、用户、缴费及 AI 功能。前端和桌面端统一访问网关，接口字段、角色规则和业务流程沿用原实现。

## 服务与接口

`gateway`（8080）提供前端页面，并按以下路径将 API 请求转发到业务服务。Nacos 模式使用 `lb://` 服务发现，本地模式使用固定的回环地址。

| 服务 | 默认端口 | 网关路由 | 职责 |
|---|---:|---|---|
| customer-service | 8083 | `/api/auth/**`、`/api/users/**`、`/api/customers/**`、`/api/bed-history/**` | 登录、用户管理、入住、调床、管家分配、客户护理级别和床位历史，负责共享数据库初始化 |
| care-service | 8084 | `/api/care-items/**`、`/api/care-levels/**`、`/api/services/**`、`/api/care-records/**` | 护理目录、购买与续费、护理记录与扣次 |
| meal-service | 8085 | `/api/foods/**`、`/api/meals/**`、`/api/preferences/**` | 食品库、膳食日历、个人饮食偏好 |
| approval-service | 8086 | `/api/outings/**`、`/api/checkouts/**` | 外出与退住申请、撤回、审批、回院和床态联动 |
| pay-service | 8087 | `/api/pay/**` | 管理员沙箱缴费、查询和关单 |
| platform-service | 8088 | `/api/state`、`/api/health`、`/api/audit` | 按角色汇总工作台数据、健康响应、操作审计 |
| ai-service | 8089 | `/api/ai/**` | 原有颐养助手、交班与办公草稿、知识库 |

前端通过 `GET /api/state` 读取工作台及业务集合，通过各业务域接口提交写入。护理记录与支付订单等接口支持独立查询。请求和响应字段见 [后端 API 约定](../backend/API.md)。

## Windows 源码启动

依赖 Java 17+、Maven 3.6+ 和 Node.js 20.19+（20.x）或 22.12+（22.x 及以上）。从仓库根目录构建。

```powershell
.\rebuild.bat
.\start.bat
```

在 [本机网关](http://127.0.0.1:8080/) 登录。课程演示账号为 `admin / Admin@123` 和 `care / Care@123`，数据由服务端首次启动生成。双击根目录的 `stop.bat` 停止。若只调试 API，可用 `mvn -f microservices/pom.xml clean package` 构建后端。

也可以在 `microservices` 目录直接控制服务。静态发现模式无需 Nacos，适合离线演示。

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File .\start-all.ps1 -Local
.\stop-all.bat
```

使用 Nacos 发现时，先以 standalone 模式启动 Nacos 2.5.5，再在仓库根目录执行 `powershell -NoProfile -ExecutionPolicy Bypass -File .\start.ps1 -Nacos`，也可在 `microservices` 目录执行 `start-all.bat`。默认注册地址为 `127.0.0.1:8848`，可通过 `-NacosAddress 主机:端口` 指向其它实例。默认 Nacos 客户端通信还使用 9848 端口。

如需由 `start-all.ps1` 拉起本机 Nacos，可传入 `-NacosHome` 或设置 `NACOS_HOME` 指向 Nacos 解压目录。由启动脚本拉起的进程由相应的停止脚本管理。Java 优先从 `JAVA_HOME` 取用，也可通过 `-Java` 指定。

## Docker Compose

先从根目录执行 `rebuild.bat`，或分别用 `npm ci`、`npm run build` 构建 `frontend/dist`，并用 Maven 为微服务打包。在 `microservices` 目录启动编排。

```powershell
docker compose up -d --build
docker compose ps
docker compose logs -f gateway customer-service
```

Compose 内部运行 Nacos 2.5.5、MySQL 8.0 和各业务服务。只有网关映射到宿主机回环地址，默认入口为 [本机网关](http://127.0.0.1:8080/)，可用 `ELDERCARE_GATEWAY_PORT` 改外部端口。

MySQL 使用数据库和应用账号 `eldercare`。需要独立数据库密码时，在首次启动前设置 `ELDERCARE_DB_PASSWORD`。数据保存在 `mysql-data` 命名卷，执行 `docker compose down` 停止服务并保留该卷。

## 数据与鉴权设计

服务按 API 和进程拆分，业务数据仍使用一个共享数据库。Windows 使用 `microservices/shared-data/eldercare.mv.db`，Docker 使用 MySQL。由 customer-service 统一建表、升级及初始化演示数据，待其就绪后启动其它服务。每个服务使用 Spring JDBC 访问同一套表，因此入住与占床、调床与床位历史、外出或退住审批与床态、护理录入与扣次仍可在同一数据库事务中提交。

登录成功后，令牌写入 `ec_sessions`。网关转发原始 `Authorization: Bearer <token>`，各服务根据共享会话和账号状态独立校验角色及客户范围。退出、停用、修改角色或密码会使相关会话失效。管理员审批及维护全院资料，健康管家访问本人负责的客户并办理其有权限的业务。

开新环境时，课程演示可使用自动生成的样例。使用独立管理员时设置 `ELDERCARE_DEMO_ENABLED=false`、`ELDERCARE_ADMIN_USERNAME` 和 `ELDERCARE_ADMIN_PASSWORD`。已有库应先创建并验证独立管理员。备份与旧库接入步骤见 [实施与验收](IMPLEMENTATION.md)。

## 可选能力

- AI 问答、护理交班和基础办公草稿可用本地来源。为 AI 进程设置 `DEEPSEEK_API_KEY` 后启用模型调用。配好 Redis、Qdrant 和本地向量服务后，按需设置 `ELDERCARE_AI_MEMORY_ENABLED=true`、`ELDERCARE_AI_KNOWLEDGE_ENABLED=true` 启用记忆或检索。进程默认读取本机 Redis 6379、Qdrant 6333 和向量服务 8001。接口说明与模型依赖见 [AI 接口](../backend/API.md#ai-接口)。
- 支付使用支付宝沙箱。为缴费进程设置 `ALIPAY_APP_ID`、`ALIPAY_PRIVATE_KEY`、`ALIPAY_PUBLIC_KEY`，需要覆盖默认网关或回跳地址时设置 `ALIPAY_GATEWAY`、`ALIPAY_RETURN_URL`。回跳地址应为用户浏览器可访问的网关 URL。使用新的沙箱密钥配置，已出现在仓库历史里的密钥由原配置人轮换。

容器内启用记忆或知识库时，通过环境变量指定容器可访问的依赖地址。若依赖服务运行在宿主机，使用容器可连接的 `host.docker.internal` 地址。Compose 会向 AI 服务传递下列变量。

| 可选配置 | 环境变量 |
|---|---|
| Redis 主机与端口 | `ELDERCARE_AI_MEMORY_REDIS_HOST`、`ELDERCARE_AI_MEMORY_REDIS_PORT` |
| 长期记忆与知识库的 Qdrant 地址 | `ELDERCARE_AI_MEMORY_QDRANT_URL`、`ELDERCARE_AI_KNOWLEDGE_QDRANT_URL` |
| 向量服务地址 | `ELDERCARE_AI_MEMORY_EMBED_URL` |

项目使用 Java 17、Spring Boot 3.5、Spring Cloud 2025、Spring Cloud Alibaba 2025 和 Spring JDBC。完整依赖版本由 [微服务父工程](pom.xml)管理。

## 日志与排查

Windows 日志位于 `microservices/runtime/`，Compose 使用 `docker compose logs 服务名` 查看。网关访问失败时，先检查 `http://127.0.0.1:8080/api/health` 和 customer-service 的数据库初始化，再确认目标服务及 Nacos 注册状态。端口被占用时，先确认监听进程的来源。业务模块的 JAR、运行日志和数据库均由构建或启动生成。
