# 东软颐养中心 · 后端微服务改造（综合实训4）

> 以单体后端（`backend/`）为蓝本，把后端拆分为 **Spring Cloud 微服务架构**。本目录是独立的 Maven 多模块工程，与根目录单体 `backend/` 并存。

## 一、架构总览（7 个服务）

```
                       ┌─────────────┐
     浏览器 / 调用方 ──▶│   gateway   │  Spring Cloud Gateway（8080）
                       └──────┬──────┘
               服务发现 lb://  │  Nacos 注册中心（8848）
      ┌──────────┬───────────┼───────────┬──────────┬──────────┐
      ▼          ▼           ▼           ▼          ▼          ▼
  customer      care        meal      approval     pay      platform
```

| 服务 | 端口 | 说明 |
|---|---|---|
| **gateway** | 8080 | 统一入口，按路径路由到各微服务 |
| **customer-service** | 8083 | 客户入住/退住/调床/床位历史 + 登录认证 + 用户管理 |
| **care-service** | 8084 | 护理项目/级别/服务/护理记录 |
| **meal-service** | 8085 | 膳食日历/食品库/饮食偏好 |
| **approval-service** | 8086 | 外出/退住申请审批 |
| **pay-service** | 8087 | 在线缴费（支付宝沙箱） |
| **platform-service** | 8088 | 工作台状态聚合 / 健康检查 / 操作审计 |

所有业务服务共享同一个 H2 库（`shared-data/eldercare`），注册到 Nacos，由网关统一路由。

## 二、单体 → 微服务 拆分对照

| 单体 Controller | 归属服务 |
|---|---|
| AuthController（登录认证） | customer-service（登录统一入口，经网关 `/api/auth/**`） |
| UserController（用户管理） | customer-service（`/api/users/**`） |
| CustomerController（客户/调床/床位历史） | customer-service |
| CareController（护理服务/记录） | care-service |
| CatalogController（护理项目/级别） | care-service |
| MealController（膳食/食品/偏好） | meal-service |
| ApprovalController（外出/退住审批） | approval-service |
| PayController（在线缴费） | pay-service |
| OverviewController（工作台状态） | platform-service |
| AuditController（操作审计） | platform-service |
| AiAssistant / Knowledge（AI 助手 / 知识库） | 未拆 —— 依赖 Redis / Qdrant / DeepSeek / 本地向量等外部服务，保留在单体 `backend/` |

## 三、核心设计

### 1. 跨服务认证（共享会话表）

单体原用「内存 session」，拆成多进程后各服务 session 不互通。已把 `AccountService` 改为**共享库会话表 `ec_sessions`**：登录令牌写入共享库，任何服务进程都能校验同一令牌。因此**登录一次，token 在全部服务间通用**。

### 2. 数据库策略（共享库）

业务服务共享一个 H2 库（`AUTO_SERVER` 多进程访问）。原因是单体业务深度事务耦合（如「入住」= 占床 + 建客户 + 写历史，一个事务），共享库保证业务逻辑与事务完整，避免分布式事务重构。生产环境建议换 MySQL（单体已提供 `application-mysql.properties`），或进一步拆分独立库并引入分布式事务。

### 3. 启动顺序（重要）

共享库的多个服务**必须顺序启动**（不能并发启动），否则 H2 `AUTO_SERVER` 多进程并发会抢锁报错。`start-all.ps1` 已内置「启动一个、等端口就绪、再启动下一个」的顺序逻辑。

## 四、快速启动

依赖：Java 21+、Maven 3.6+、Nacos 服务端（单机模式）。

```powershell
# 1. 准备 Nacos（一次性，默认解压到 D:\dev-env\nacos-dist\nacos）
# 2. 打包
cd microservices
mvn package
# 3. 一键启动（顺序启动 Nacos + 7 个服务）
start-all.bat
# 4. 停止
stop-all.bat
```

- 网关：<http://127.0.0.1:8080>
- Nacos 控制台：<http://127.0.0.1:8848/nacos>
- 演示账号：`admin / Admin@123`、`care / Care@123`

## 五、接口清单（统一经网关 8080）

| 路径 | 服务 | 说明 |
|---|---|---|
| `/api/auth/**` | customer | 登录 / 演示账号 / 当前用户 / 退出 |
| `/api/users/**` | customer | 用户管理（增删改，仅管理员） |
| `/api/customers/**`、`/api/bed-history/**` | customer | 客户入住/退住/调床/床位历史 |
| `/api/care-items/**`、`/api/care-levels/**` | care | 护理项目/级别维护 |
| `/api/services/**`、`/api/care-records/**` | care | 护理服务购买/续费、护理记录 |
| `/api/foods/**`、`/api/meals/**`、`/api/preferences/**` | meal | 食品库/膳食安排/饮食偏好 |
| `/api/outings/**`、`/api/checkouts/**` | approval | 外出/退住申请提交、审批、撤回、回院 |
| `/api/pay/**` | pay | 在线缴费（支付宝沙箱） |
| `/api/state`、`/api/health`、`/api/audit` | platform | 工作台状态快照、健康检查、审计 |

> 说明：单体采用「读统一走 `/api/state`、写走各资源路径」的模式，没有独立的资源 GET 列表接口（如 `GET /api/users`、`GET /api/beds`），拆分后保持一致。

## 六、Docker 部署

`docker-compose.yml` 编排了 Nacos + 7 个服务镜像（`SPRING_CLOUD_NACOS_DISCOVERY_SERVER_ADDR=nacos:8848` 覆盖注册地址，数据源覆盖到共享卷 `/data`）。构建前先 `mvn package`，再 `docker compose up -d --build`。国内拉取镜像建议配置加速源。

> 注意：H2 文件库多容器共享 + `AUTO_SERVER` 仅作演示，生产建议换 MySQL。

## 七、技术说明

| 项 | 说明 |
|---|---|
| JDK | 21 |
| Spring Boot / Cloud / Alibaba | 3.5.16 / 2025.0.0 / 2025.0.0.0 |
| 注册中心 | Nacos 2.5.5（`nacos-client` 固定 2.5.1 对齐） |
| 技术栈 | Spring JDBC + 元数据驱动 Database 底座（沿用单体） |
| 认证 | BCrypt 密码 + 共享库会话表 `ec_sessions` |
