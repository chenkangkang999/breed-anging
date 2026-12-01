# 本地接口约定

基址 `/api`，JSON，不包裹 data。除登录与 health 外带 `Authorization: Bearer <token>`。失败HTTP 400/401/403/404/409，返回 `{message}`。POST创建返回完整行；PUT更新返回完整行；DELETE返回`{message}`。ID与数量均数字，入住/到期/退住等日期`yyyy-MM-dd`；护理时间和外出/预计回院/实际回院时间`yyyy-MM-ddTHH:mm`（外出时间字段兼容旧版仅日期字符串，按当天00:00解析）。

- `GET /health`：`{status:"ok"}`。
- `POST /auth/login {username,password}` → `{token,user}`。默认管理员 admin / Admin@123；管家 care / Care@123。
- `POST /auth/logout` 销毁token；`GET /auth/me`当前用户。
- `GET /state` → 下列全部集合。CARE的客户、床位使用记录、服务、护理记录、外出、退住、偏好数据只含本人服务对象。CARE返回users仅本人（角色限制前端菜单仍应实现）。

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
- `DELETE /care-records/{id}` 管理员删除记录（保留已消耗余量，避免删除历史导致额外可用额度）。
- `POST /outings {customerId,outgoingReason,outgoingTime,expectedReturnTime,escorted,relation,escortedTel,remarks}` 提交外出申请。
- `POST /checkouts {customerId,retreatTime,retreatType,retreatReason,remarks}` 提交退住申请。
- `POST /outings/{id}/approve {approved:true|false,remark?}` 管理员审批并更新床态。
- `POST /checkouts/{id}/approve {approved:true|false,remark?}` 管理员审批并释放床位/保留床位。
- `POST /outings/{id}/return {actualReturnTime?}` 管家回院登记，默认当前时间；保留完整时分，禁止早于外出时间或晚于当前时间。
- `DELETE /outings/{id}`、`DELETE /checkouts/{id}` 仅待审申请可撤回；管家仅可撤自己创建的申请。

实现包含服务器字段白名单/角色检查、日期次序、空床校验、余量校验、停用及到期校验、审批状态约束、事务联动、密码哈希。前端显示增强字段请通过ID关联，API返回原始字段。
