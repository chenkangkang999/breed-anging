# 本地接口约定

微服务和单体均沿用以下 API 路径及字段。微服务调用方使用网关 `http://127.0.0.1:8080`，服务归属见 [微服务路由表](../microservices/README.md#服务与接口)。

基址为 `/api`，响应为 JSON。登录、演示配置和健康检查可以直接访问，其余请求使用 `Authorization: Bearer <token>`。失败时返回 `{message}`。日期使用 `yyyy-MM-dd`，护理和外出等时间使用 `yyyy-MM-ddTHH:mm`。外出时间兼容旧版的纯日期，按当天 00:00 处理。

- `GET /health`：`{status:"ok"}`。
- `POST /auth/login {username,password}` → `{token,user}`。默认管理员 admin / Admin@123；管家 care / Care@123。
- `GET /auth/demo` 返回 `enabled` 和可预填的演示账号。关闭演示模式后没有可预填账号。短时间内多次登录失败会返回 HTTP 429。
- `POST /auth/logout` 销毁token；`GET /auth/me`当前用户。
- `GET /state` → 下列全部集合。CARE的客户、床位使用记录、服务、护理记录、外出、退住、偏好数据只含本人服务对象。CARE返回users仅本人（角色限制前端菜单仍应实现）。
- `GET /state?includeCareRecords=false` 省去 `careRecords` 数组，并返回 `todayCareRecordCount`。统计使用中国标准时间，遵循相同客户权限。
- `GET /audit?limit=50` 供管理员查询操作时间、角色、操作者和操作类型。上限 100 条。审计与业务写入在同一事务中完成。

| state key | 字段 |
|---|---|
|users|id,username,nickname,role(ADMIN/CARE),sex(男/女),email,phoneNumber,status(启用/停用)；密码不返回。创建/修改可传password|
|customers|id,customerName,customerAge,customerSex(男/女),idcard,roomNo,buildingNo,checkinDate,expirationDate,contactTel,bedId,psychosomaticState,attention,birthday,height,weight,bloodType,filepath,userId(管家ID可null),levelId(护理级别可null),status(在住/退住/保留床位)|
|beds|id,roomNo,bedNo,floor,status(空闲/有人/外出),remarks|
|bedHistory|id,customerId,bedId,startDate,endDate,bedDetails,active(boolean)|
|careItems|id,serialNumber,nursingName,servicePrice(number),message,status(启用/停用),executionCycle,executionTimes(number)|
|careLevels|id,levelName,levelStatus(启用/停用),itemIds(number[])|
|services|id,customerId,itemId,levelId(可null),nurseNumber(剩余次数),buyTime,maturityTime|
|careRecords|id,customerId,itemId,nursingTime,nursingContent,nursingCount,userId,serviceId|
|outings|id,customerId,outgoingReason,outgoingTime,expectedReturnTime,actualReturnTime,escorted,relation,escortedTel,auditStatus(0待审批/1已同意/2已拒绝),auditPerson,auditTime,remarks,createdBy|
|checkouts|id,customerId,retreatTime,retreatType(正常退住/死亡退住/保留床位，也接受0/1/2),retreatReason,auditStatus(0待审批/1已同意/2已拒绝),auditPerson,auditTime,remarks,createdBy|
|foods|id,foodName,foodType,price(number),isHalal(0/1),foodImg|
|meals|id,weekDay(周一…周日),foodId,mealType(1早餐/2午餐/3晚餐),taste|
|preferences|id,customerId,preferences,attention,remark|

管理员CRUD集合：`/customers`、`/care-items`、`/care-levels`、`/users`、`/foods`、`/meals`、`/preferences`，路由 `POST /<集合>`, `PUT /<集合>/{id}`, `DELETE /<集合>/{id}`。床位不提供随意增删；演示初始化固定3层24床。

客户入住POST必须有customerName、customerSex、customerAge、idcard、checkinDate、expirationDate、contactTel、bedId。更新客户不允许直接改变bedId/userId/levelId/status，分别走业务接口。

- `POST /customers/{id}/transfer {bedId,reason}` 管理员调床。
- `POST /customers/{id}/assign {caregiverId}` 管理员绑定管家；null移除。
- `POST /customers/{id}/level {levelId}` 管理员设置护理级别；null移除，同时移除原级别关联的服务。
- `PUT /bed-history/{id} {endDate}` 修改结束日期，当前床位同步合同结束日。
- `DELETE /bed-history/{id}` 管理员删除已结束历史，当前占用记录不可删除。
- `POST /services {customerId,itemId,nurseNumber,buyTime,maturityTime,levelId?}` 单项购买；重复项目409提示续费。
- `POST /services/batch {customerId,itemIds:[1,2],nurseNumber,buyTime,maturityTime,levelId?}` 批量购买，整笔事务；返回数组。
- `POST /services/{id}/renew {nurseNumber,maturityTime}` 次数为本次新增次数。
- `DELETE /services/{id}` 管理员移除服务。
- `POST /care-records {customerId,itemId,serviceId?,nursingTime,nursingContent,nursingCount}` 管家给本人客户护理并扣减余量；管理员也可录入。serviceId可省略，按customerId+itemId寻找。
- `GET /care-records?q=&customerId=&page=1&size=8` 返回 `{rows,total,page,size}`。不指定 `customerId` 时检索账号权限范围内的记录，关键词匹配列表显示字段。按记录编号倒序，单页最多 100 条。加 `export=true` 可读取当前筛选范围的全部记录。每行包含原始护理记录字段，并附客户名、项目名和可查看的护理人员名称。
- `DELETE /care-records/{id}` 管理员删除记录（保留已消耗余量，避免删除历史导致额外可用额度）。
- `POST /outings {customerId,outgoingReason,outgoingTime,expectedReturnTime,escorted,relation,escortedTel,remarks}` 提交外出申请。
- `POST /checkouts {customerId,retreatTime,retreatType,retreatReason,remarks}` 提交退住申请。
- `POST /outings/{id}/approve {approved:true|false,remark?}` 管理员审批并更新床态。
- `POST /checkouts/{id}/approve {approved:true|false,remark?}` 管理员审批并释放床位/保留床位。
- `POST /outings/{id}/return {actualReturnTime?}` 管家回院登记，默认当前时间；保留完整时分，禁止早于外出时间或晚于当前时间。
- `DELETE /outings/{id}`、`DELETE /checkouts/{id}` 仅待审申请可撤回；管家仅可撤自己创建的申请。

实现包含服务器字段白名单/角色检查、日期次序、空床校验、余量校验、停用及到期校验、审批状态约束、事务联动、密码哈希。前端显示增强字段请通过ID关联，API返回原始字段。

## 沙箱缴费接口

缴费接口需要有效的管理员令牌，只能访问当前账号的订单。会话无效返回 HTTP 401，健康管家访问返回 403，查找其他管理员的订单返回 404。

| 接口 | 用途 |
|---|---|
| `POST /pay/orders` | 请求 `{subject, amount}`，返回订单号 `orderNo` 和支付宝收银台表单 `form` |
| `GET /pay/orders` | 查询当前管理员的订单 |
| `GET /pay/orders/{orderNo}` | 查询本人订单，待支付订单会向支付宝沙箱查询最新状态，已结束订单可通过本地状态查询 |
| `DELETE /pay/orders/{orderNo}` | 关闭当前管理员的待支付订单，更新时再次校验当前订单状态 |

## AI 接口

以下接口都使用登录令牌，管理员和健康管家均可使用。问答和草稿接口返回 `{answer, source, page}`。有可用业务入口时，`page` 为当前账号可打开的菜单或页签名称。

| 接口 | 请求字段 | 返回来源 |
|---|---|---|
| `POST /ai/service-chat` | `role` 可选 `reception`（默认前台）、`nursing`（护理）、`meals`（膳食），只决定答复方式。登录账号决定权限。`question` 最多 240 字符。可以附带 `history`（最近最多 4 条消息），每条含 `role`（`user` 或 `assistant`）和 `content`（最多 600 字符）。 | `ai` 为 DeepSeek，`knowledge-base` 为院内资料，`system` 为本地业务查询和提示。 |
| `POST /ai/service-chat/{role}/reset` | 选定当前助手，清空当前账号在该助手下的近期聊天。 | 返回 `{"ok": true}`。 |
| `POST /ai/shift-draft` | `completed`、`pending`、`attention` 均为 0–999 的整数。`note` 可省略，最多 160 字符，填写匿名事项。 | `ai` 为 DeepSeek，`template` 为本地模板。 |
| `POST /ai/workbench/activity-plan` | `text` 为活动主题与已确认的安排，最多 300 字符。 | `ai` 或 `template`。 |
| `POST /ai/workbench/family-notice` | `text` 为准备通知家属的公开信息，最多 300 字符。 | `ai` 或 `template`。 |
| `POST /ai/workbench/operation-guide` | `text` 为系统操作问题，最多 300 字符。服务端从会话判断角色。 | `ai` 或 `knowledge-base`。 |

### AI 知识库（RAG）

知识内容来自 `src/main/resources/knowledge/*.md`（院内制度文档），分块后经本地 bge-small-zh 向量化存入 Qdrant。问答会自动检索这些文档并把相关内容拼进提示词；知识库集合为空时首次提问会自动重建索引。

| 接口 | 说明 |
|---|---|
| `POST /ai/knowledge/rebuild` | 仅管理员。重新解析全部 Markdown 文档并重建向量索引，返回 `{chunks, docs}`。 |
| `GET /ai/knowledge/docs` | 登录可用。返回各文档名与分块数。 |
| `POST /ai/knowledge/search` | 登录可用。请求 `{question}`，返回 `[{doc, section, text, score}]` 按相似度降序。 |

### AI 记忆（实训3）

- 短期记忆：模型问答按登录用户与助手角色存入 Redis（AOF 持久化），保留最近 12 条、7 天过期，后端重启不丢。
- 长期记忆：DeepSeek 从对话中抽取稳定事实（忌口/习惯/约定等），向量化后写入 Qdrant（集合 `eldercare_memories`），提问时按语义召回注入提示词。
- 向量化：本地 bge-small-zh-v1.5 服务（`ai/embedding_server.py`，端口 8001，512 维）；Docker 编排见 `docker/docker-compose.yml`（Redis + Qdrant，数据落盘）。
