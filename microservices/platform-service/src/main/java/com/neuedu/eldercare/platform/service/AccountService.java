package com.neuedu.eldercare.platform.service;

import static com.neuedu.eldercare.platform.dao.Database.*;
import static com.neuedu.eldercare.platform.service.Validations.*;

import com.neuedu.eldercare.platform.ApiException;
import com.neuedu.eldercare.platform.dao.CustomerDao;
import com.neuedu.eldercare.platform.dao.Database;
import com.neuedu.eldercare.platform.dao.UserDao;

import jakarta.annotation.PostConstruct;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.*;

/**
 * 账户服务：负责登录鉴权、会话管理和账号（用户）的新增 / 修改 / 删除。
 *
 * <p>会话使用「数据库会话表 + 身份快照」方案：登录令牌写入共享库的 {@code ec_sessions}
 * 表，任何连同一共享库的服务进程都能校验同一令牌（微服务拆分后跨服务认证）；
 * 每次请求都会比对账号快照，账号被修改或停用后，旧会话立刻失效。</p>
 */
@Service
public class AccountService {

    private final Database db;
    private final UserDao users;
    private final CustomerDao customers;
    private final DemoAccounts demoAccounts;
    private final BCryptPasswordEncoder passwords;

    /** 账号身份快照，用于会话校验时对比账号是否被修改。 */
    private record AccountIdentity(
            String username, String role, String status, String passwordHash) {}

    /** 登录会话：用户 id、过期时间与身份快照。 */
    private record Session(long userId, Instant expiresAt, AccountIdentity identity) {}

    /** 安全随机数生成器，用于生成会话令牌。 */
    private final SecureRandom random = new SecureRandom();

    @Autowired
    public AccountService(Database db, DemoAccounts demoAccounts, BCryptPasswordEncoder passwords) {
        this.db = db;
        this.users = new UserDao(db);
        this.customers = new CustomerDao(db);
        this.demoAccounts = demoAccounts;
        this.passwords = passwords;
    }

    /** 测试用便捷构造：使用默认演示配置与独立密码编码器。 */
    public AccountService(Database db) {
        this(db, new DemoAccounts(db.demoEnabled), new BCryptPasswordEncoder());
    }

    /** 初始化会话表（幂等）：会话落在共享库，供各微服务进程校验同一令牌。 */
    @PostConstruct
    void initialize() {
        if (!db.initializesDatabase()) return;
        db.jdbc.execute(
                """
                CREATE TABLE IF NOT EXISTS ec_sessions (
                  token VARCHAR(64) PRIMARY KEY,
                  user_id BIGINT NOT NULL,
                  expires_at VARCHAR(40) NOT NULL,
                  username VARCHAR(255),
                  role VARCHAR(255),
                  status VARCHAR(255),
                  password_hash VARCHAR(255)
                )
                """);
    }

    /** 判断用户是否为管理员。 */
    static boolean admin(Map<String, Object> user) {
        return "ADMIN".equals(user.get("role"));
    }

    /** 仅允许管理员，否则抛 403。 */
    public static void adminOnly(Map<String, Object> user) {
        if (!admin(user)) throw new ApiException(403, "仅管理员可执行此操作");
    }

    /** 返回去除密码哈希后的用户信息，避免敏感字段泄露给前端。 */
    public Map<String, Object> safeUser(Map<String, Object> user) {
        Map<String, Object> clean = new LinkedHashMap<>(user);
        clean.remove("passwordHash");
        return clean;
    }

    /** 用户登录：校验账号密码与状态，成功后签发 12 小时有效的会话令牌。 */
    public Map<String, Object> login(Map<String, Object> data) {
        db.jdbc.update("DELETE FROM ec_sessions WHERE expires_at < ?", Instant.now().toString());
        String username = text(data.get("username")), pass = text(data.get("password"));
        if (demoAccounts.blocksPassword(pass)
                || pass.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw invalidCredentials();
        }
        var user =
                users.byUsername(username).stream()
                        .filter(account -> username.equals(text(account.get("username"))))
                        .findFirst()
                        .orElseThrow(AccountService::invalidCredentials);
        var verified = accountIdentity(user);
        if (!passwords.matches(pass, verified.passwordHash())) throw invalidCredentials();
        if (!"启用".equals(verified.status())) throw new ApiException(403, "该用户已停用");
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        long id = number(user.get("id"));
        // 在账号写入的同一把监视锁下复核身份并签发令牌，避免与账号修改并发竞争
        synchronized (db) {
            var latest = findAccount(id).orElseThrow(AccountService::invalidCredentials);
            if (!verified.equals(accountIdentity(latest))) throw invalidCredentials();
            String expiresAt = Instant.now().plus(Duration.ofHours(12)).toString();
            db.jdbc.update(
                    "INSERT INTO ec_sessions"
                        + " (token,user_id,expires_at,username,role,status,password_hash)"
                        + " VALUES (?,?,?,?,?,?,?)",
                    token,
                    id,
                    expiresAt,
                    verified.username(),
                    verified.role(),
                    verified.status(),
                    verified.passwordHash());
            return map("token", token, "user", safeUser(latest));
        }
    }

    /** 解析并校验 Authorization 头中的令牌，返回当前登录用户。 */
    public Map<String, Object> current(String authorization) {
        String token =
                authorization != null && authorization.startsWith("Bearer ")
                        ? authorization.substring(7)
                        : "";
        Session session = findSession(token).orElse(null);
        if (session == null) throw new ApiException(401, "登录已过期，请重新登录");
        if (!Instant.now().isBefore(session.expiresAt())) {
            db.jdbc.update("DELETE FROM ec_sessions WHERE token=?", token);
            throw new ApiException(401, "登录已过期，请重新登录");
        }
        var user = findAccount(session.userId());
        if (user.isEmpty() || !session.identity().equals(accountIdentity(user.get()))) {
            db.jdbc.update("DELETE FROM ec_sessions WHERE token=?", token);
            throw new ApiException(401, "登录用户已失效，请重新登录");
        }
        return user.get();
    }

    /** 构造统一的"账号或密码不正确"异常。 */
    private static ApiException invalidCredentials() {
        return new ApiException(401, "账号或密码不正确");
    }

    /** 按 id 查询账号。 */
    private Optional<Map<String, Object>> findAccount(long id) {
        return users.findById(id);
    }

    /** 提取账号身份快照。 */
    private static AccountIdentity accountIdentity(Map<String, Object> user) {
        return new AccountIdentity(
                text(user.get("username")),
                text(user.get("role")),
                text(user.get("status")),
                text(user.get("passwordHash")));
    }

    /** 从共享会话表读取令牌对应的会话。 */
    private Optional<Session> findSession(String token) {
        List<Session> rows =
                db.jdbc.query(
                        "SELECT user_id,expires_at,username,role,status,password_hash"
                            + " FROM ec_sessions WHERE token=?",
                        (rs, n) ->
                                new Session(
                                        rs.getLong("user_id"),
                                        Instant.parse(rs.getString("expires_at")),
                                        new AccountIdentity(
                                                rs.getString("username"),
                                                rs.getString("role"),
                                                rs.getString("status"),
                                                rs.getString("password_hash"))),
                        token);
        return rows.stream().findFirst();
    }

    /** 事务提交后强制下线指定用户的所有会话（账号被修改 / 停用 / 删除时调用）。 */
    void revokeSessionsAfterCommit(long userId) {
        TransactionSynchronizationManager.registerSynchronization(
                new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        db.jdbc.update("DELETE FROM ec_sessions WHERE user_id=?", userId);
                    }
                });
    }

    /** 退出登录：移除当前令牌对应的会话。 */
    public void logout(String auth) {
        if (auth != null && auth.startsWith("Bearer "))
            db.jdbc.update("DELETE FROM ec_sessions WHERE token=?", auth.substring(7));
    }

    // ---------- 账号管理（管理员） ----------

    /** 新增用户账号（仅管理员）。 */
    public Object createUser(Map<String, Object> actor, Map<String, Object> data) {
        adminOnly(actor);
        return db.mutate(() -> safeUser(saveUser(actor, null, data)));
    }

    /** 修改用户账号（仅管理员）：身份信息变化时，事务提交后强制下线该账号旧会话。 */
    public Object changeUser(Map<String, Object> actor, long id, Map<String, Object> data) {
        adminOnly(actor);
        return db.mutate(
                () -> {
                    db.lockRow("users", id);
                    Map<String, Object> m = new LinkedHashMap<>(users.byId(id));
                    m.putAll(data);
                    m.remove("id");
                    return updateUser(actor, id, m);
                });
    }

    /** 删除用户账号（仅管理员）：不能删除自己，仍服务客户的管家不能删除。 */
    public Object deleteUser(Map<String, Object> actor, long id) {
        adminOnly(actor);
        return db.mutate(
                () -> {
                    require(number(actor.get("id")) != id, "不能删除当前登录用户");
                    require(customers.byCaregiver(id).isEmpty(), "请先移除该管家服务的客户");
                    users.delete(id);
                    revokeSessionsAfterCommit(id);
                    return map("message", "已删除");
                });
    }

    /** 新增或修改用户账号，处理密码加密与唯一性校验。 */
    Map<String, Object> saveUser(Map<String, Object> actor, Long id, Map<String, Object> m) {
        required(m, "username", "nickname", "role", "phoneNumber");
        require(text(m.get("username")).matches("[a-zA-Z0-9_-]{3,30}"), "账号应为3至30位字母、数字、下划线");
        oneOf(m.get("role"), "角色", "ADMIN", "CARE");
        m.putIfAbsent("status", "启用");
        oneOf(m.get("status"), "状态", "启用", "停用");
        if (!text(m.get("sex")).isEmpty()) oneOf(m.get("sex"), "性别", "男", "女");
        require(text(m.get("phoneNumber")).matches("[0-9+() -]{6,20}"), "电话号码格式不正确");
        require(
                users.all().stream()
                        .noneMatch(
                                u ->
                                        (id == null || number(u.get("id")) != id)
                                                && text(u.get("username"))
                                                        .equals(text(m.get("username")))),
                "账号已存在");
        if (id != null && id == number(actor.get("id")))
            require(
                    "ADMIN".equals(m.get("role")) && "启用".equals(m.get("status")),
                    "当前管理员不能停用自己或修改自己的角色");
        if (id != null && (!"CARE".equals(m.get("role")) || !"启用".equals(m.get("status"))))
            require(customers.byCaregiver(id).isEmpty(), "请先移除该管家服务的客户");
        m.remove("passwordHash");
        String pass = text(m.remove("password"));
        if (id == null || !pass.isEmpty()) {
            require(
                    pass.length() >= 8 && pass.getBytes(StandardCharsets.UTF_8).length <= 72,
                    "密码至少为8个字符，编码后不可超过72字节");
            require(!demoAccounts.blocksPassword(pass), "演示密码已禁用，请设置其他密码");
            m.put("passwordHash", passwords.encode(pass));
        }
        return id == null ? users.insert(m) : users.update(id, m);
    }

    /** 修改账号：身份信息变化时，事务提交后强制下线该账号的旧会话。 */
    Map<String, Object> updateUser(Map<String, Object> actor, long id, Map<String, Object> m) {
        var old = users.byId(id);
        var updated = saveUser(actor, id, m);
        if (!accountIdentity(old).equals(accountIdentity(updated))) revokeSessionsAfterCommit(id);
        return safeUser(updated);
    }
}
