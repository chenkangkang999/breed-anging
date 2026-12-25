# 颐养中心后端

本目录保留单体版本和课程业务实现。根目录脚本默认启动微服务，网关、部署和旧库接入见 [微服务启动说明](../microservices/README.md)。

Java 17、Spring Boot 3.5.16、Spring JDBC。默认使用本地H2文件数据库，无需另装数据库。MySQL是可选部署配置。项目指导书中的Spring Boot/Vue业务结构保留，教程中的Java8及旧版依赖改为本机可运行版本。

## 启动

在本目录执行 `java -jar target/eldercare.jar`，监听 `http://127.0.0.1:8080`。启动脚本位于项目根目录。前端生产文件从 `../frontend/dist/` 读取，因此前后端共用一个端口。

数据库保存在 `backend/data/eldercare.mv.db`，重启保留。首次启动自动建表并初始化24床、12位长者、4个用户、护理级别/项目/已购服务、护理记录、外出及退住样例、食品与一周膳食。只有用户表为空时才初始化，不覆盖后续数据。

默认演示账户：管理员 `admin / Admin@123`；健康管家 `care / Care@123`（其他管家 `care02`、`care03` 密码同为 `Care@123`）。密码以BCrypt哈希保存。会话令牌保存在数据库的 `ec_sessions` 表中，有效期为 12 小时。

## 从源码构建

需要 Java 17+ 和 Maven 3.6+。从本目录执行：

```powershell
mvn clean package
```

构建结果 `target/eldercare.jar`。真实HTTP集成测试使用独立内存数据库和随机端口，不修改演示数据库。测试覆盖入住与床位冲突、调床、服务购买/重复购买、续费、护理扣减/余量不足、角色越权、外出审批/回院、退住释放/保留床位、旧客户删除后床位复用、级别服务级联、食品膳食关联、申请撤回和退出登录。

## 可选MySQL8

先创建UTF-8数据库：

```sql
CREATE DATABASE eldercare CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
```

设置 `DB_USER`、`DB_PASSWORD`（非默认地址时另设置 `DB_URL`），执行：

```powershell
java -jar target/eldercare.jar --spring.profiles.active=mysql
```

MySQL 配置文件为 `src/main/resources/application-mysql.properties`。应用负责自动建表与首次初始化，核心表字段见 `schema.sql`，完整建表与升级逻辑见 `dao/SchemaInitializer.java`，接口见 `API.md`。自动化测试使用 H2。另在隔离的 MySQL 8.0.43 实例验证了首次建表、入住、调床、护理扣减、外出回院、退住和重复膳食校验。使用 `mysqldump` 将测试库备份后恢复到另一个测试库，并核对了客户、护理记录和审计记录的数量。

## 业务与权限

后端按业务拆成三层。

- `controller/` 接收 HTTP 请求，校验登录并调用对应的业务层。
- `service/` 处理入住、床位、护理、审批和膳食等业务规则。
- `dao/` 负责读写数据库。这里的 `Database.java` 封装参数化 SQL 和事务，`SchemaInitializer.java` 初始化和升级表结构，`DemoDataSeeder.java` 准备演示数据。

跨域配置位于 `config/WebConfig.java`。院务问答和护理交班草稿共用 DeepSeek 客户端，本地答复来源和请求字段见 [API.md](API.md)。

管理员可维护全部业务和审批；健康管家仅可读取自己的服务对象、提交/撤回本人申请、登记回院及录入自己客户的护理记录。后端独立检查权限，不依赖前端隐藏菜单。护理数量、服务到期及项目状态、日期次序、重复购买、空床占用等均由后端校验。调床、审批床态变化、护理记录和余量扣减在同一数据库事务中完成。

删除护理记录只移除历史展示，不返还已消耗的服务次数。移除客户护理级别同时移除原级别关联的服务；自购且未关联级别的服务保留。保留床位退住不释放床位。删除已经退住的旧客户不会释放后来入住者使用的同一床位。
