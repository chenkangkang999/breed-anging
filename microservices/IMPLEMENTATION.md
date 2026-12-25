# 专业方向强化课程3 · 颐养微服务实施与验收

本说明沿用「颐养」项目的功能划分、字段和业务场景。项目入口、端口和运行参数见 [微服务启动说明](README.md)，接口详细字段见 [后端 API 约定](../backend/API.md)。

## 改造备注

| 组员已有实现 | 本次完善 |
|---|---|
| Vue 页面和 Windows 桌面壳 | 通过网关提供同一入口，继续使用现有页面及 `/api` 请求 |
| 网关和客户、护理、膳食、审批、缴费、平台服务 | 保留服务划分，补齐可移植配置、就绪检查和部署脚本 |
| 单体颐养助手及知识库 | 增加独立 AI 服务，复用原控制器、知识文档和降级逻辑 |
| 事务和角色校验 | 沿用现有数据库及会话设计，统一由客户服务初始化共享库 |
| 支付沙箱和开发数据库 | 运行配置改由环境提供，Git 版本追踪源代码及配置模板 |

### 业务关系

| 业务 | 主要数据 | 一致性要求 |
|---|---|---|
| 入住、调床 | `ec_customers`、`ec_beds`、`ec_bed_history` | 占床、客户信息与床位历史一并提交，防止重复占床 |
| 护理购买及记录 | `ec_care_items`、`ec_care_levels`、`ec_services`、`ec_care_records` | 录入时核对剩余次数和有效期，护理记录与扣次一并提交 |
| 外出和退住 | `ec_outings`、`ec_checkouts`、床位及历史 | 审批状态、床位状态及相关历史按业务类型联动 |
| 膳食 | `ec_foods`、`ec_meals`、`ec_preferences` | 拦截同一星期、餐次及食品的重复安排 |
| 登录和审计 | `ec_users`、`ec_sessions`、`ec_audit_events` | 跨服务核对同一登录状态，审计记录随对应业务写入 |
| 沙箱缴费 | `ec_pay_orders` | 管理员查看本人订单，查询沙箱状态并更新本地记录 |

共享库保留了已有原子操作和工作台读模型。因此各业务进程可以独立部署，数据表、数据库可用性和模式升级仍由相关服务共享。

## 本地旧库接入

1. 停止正在使用旧库的单体及微服务，在另一个位置完整备份旧数据目录。单体路径默认是 `backend/data`，组内已有微服务数据时核对其旧 JDBC 地址。
2. 使用备份副本进行迁移演练。本地 H2 可将备份中的 `eldercare.mv.db` 复制到空的 `microservices/shared-data/`。如果目标已有数据，先另行备份并核对库版本，保留二者，避免覆盖同名文件。仅复制数据库文件，锁文件和跟踪文件由运行环境生成。
3. 启动后检查客户服务的建表和升级日志，用管理员核对旧账号、客户数量、床位历史、护理余量、膳食及审计。院内账号和数据仅在授权环境中使用。
4. Docker Compose 的 MySQL 是独立存储。H2 向 MySQL 的历史数据搬迁需先在隔离库演练转换和导入，再按旧库核对主键、记录数和业务流程。

## 网关联调

本次改造使用 Java 17 执行 Maven `clean package`，43 项测试通过，并完成 Vue 生产构建。Windows 静态发现模式实测了网关静态资源、入住调床、护理扣次、外出回院、退住释放床位和重复排餐拦截。另用本机 Nacos 2.4.3 验证了八个应用的注册和网关转发。使用隔离的 MySQL 8.0.43 库验证了首次建表和演示数据，以及跨服务登录、AI 院务查询和注销失效。

Docker Compose 配置通过校验，编排使用 Nacos 2.5.5。当前环境缺少 Docker 引擎，容器运行待验证。

以下 PowerShell 命令使用本地演示库，从网关检查登录、工作台、护理记录查询、缴费订单列表、审计、AI 和会话注销。健康响应由 platform-service 提供。脚本创建并注销一个演示会话。

```powershell
$base = 'http://127.0.0.1:8080/api'
$health = Invoke-RestMethod "$base/health"
if ($health.status -ne 'ok') { throw '网关健康检查失败' }

$body = @{ username = 'admin'; password = 'Admin@123' } | ConvertTo-Json
$session = Invoke-RestMethod "$base/auth/login" -Method Post -ContentType 'application/json' -Body $body
if (-not $session.token) { throw '登录未返回令牌' }

$headers = @{ Authorization = "Bearer $($session.token)" }
try {
    $state = Invoke-RestMethod "$base/state?includeCareRecords=false" -Headers $headers
    if (-not $state.beds) { throw '工作台未返回床位' }
    $null = Invoke-RestMethod "$base/care-records?page=1&size=8" -Headers $headers
    $null = Invoke-RestMethod "$base/pay/orders" -Headers $headers
    $null = Invoke-RestMethod "$base/audit?limit=5" -Headers $headers

    $question = @{ role = 'reception'; question = '现在有几张空床？' } | ConvertTo-Json
    $reply = Invoke-RestMethod "$base/ai/service-chat" -Headers $headers -Method Post -ContentType 'application/json; charset=utf-8' -Body ([System.Text.Encoding]::UTF8.GetBytes($question))
    if (-not $reply.answer) { throw 'AI 服务未返回答复' }
} finally {
    $null = Invoke-RestMethod "$base/auth/logout" -Headers $headers -Method Post
}

try {
    $null = Invoke-RestMethod "$base/state" -Headers $headers
    throw '已注销的会话仍可访问工作台'
} catch {
    if ([int]$_.Exception.Response.StatusCode -ne 401) { throw }
}
```

### 界面验收清单

| 演示操作 | 预期结果 |
|---|---|
| 管理员新建入住并调床，再尝试选择占用床位 | 列表与床位图同步，历史显示前后床位，重复占用被拒绝 |
| 分配健康管家、设置护理级别、购买护理服务，管家登录录入护理 | 管家只看到本人服务对象，护理记录与余量更新，超量或过期护理被拒绝 |
| 管家申请外出，管理员审批，管家登记回院 | 审批列表与床态更新，回院后床态恢复 |
| 管理员新增排餐后再次安排同日餐次的同一食品 | 新增成功，重复安排被拒绝 |
| 管理员审批正常退住和保留床位退住 | 正常退住释放床位，保留床位类型保持占用 |
| 用管理员和健康管家分别询问今日护理记录数 | 统计按各自客户范围计算，问答入口继续使用原页面 |
| 重启后查看刚才的客户、护理、审批和膳食变更 | 业务变更保留 |

支付联调需自行配置支付宝沙箱账号，验证下单、浏览器回跳、查询到账和关单。Redis、Qdrant 和向量服务接通后可另外验证对话续记、清空历史、知识库重建和检索。
