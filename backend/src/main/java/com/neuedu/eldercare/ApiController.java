package com.neuedu.eldercare;

import static com.neuedu.eldercare.Database.map;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.context.annotation.Bean;
import org.springframework.dao.DataAccessException;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.util.Map;
import java.util.function.Function;

/**
 * REST 控制器：对外暴露系统的 HTTP API（路径前缀 /api）。
 *
 * <p>职责仅限"接收请求、解析参数、调用服务、返回结果"，业务规则分布在各业务服务中：
 * {@link AccountService}（鉴权 / 账号）、{@link CustomerService}（客户 / 床位 / 级别）、
 * {@link CareService}（购买 / 护理）、{@link ApprovalService}（外出 / 退住审批）、
 * {@link ResourceService}（通用资源增删改）、{@link OverviewService}（状态快照）。
 * 写操作统一通过 {@link MutationAudit} 做审计。
 */
@RestController
@RequestMapping("/api")
public class ApiController {
    private final AccountService accounts;
    private final CustomerService customers;
    private final CareService care;
    private final ApprovalService approvals;
    private final ResourceService resources;
    private final OverviewService overview;
    private final CareRecordsQuery careRecords;
    private final LoginRateLimiter loginRateLimiter;
    private final DemoAccounts demoAccounts;
    private final MutationAudit audit;

    ApiController(
            AccountService accounts,
            CustomerService customers,
            CareService care,
            ApprovalService approvals,
            ResourceService resources,
            OverviewService overview,
            CareRecordsQuery careRecords,
            LoginRateLimiter loginRateLimiter,
            DemoAccounts demoAccounts,
            MutationAudit audit) {
        this.accounts = accounts;
        this.customers = customers;
        this.care = care;
        this.approvals = approvals;
        this.resources = resources;
        this.overview = overview;
        this.careRecords = careRecords;
        this.loginRateLimiter = loginRateLimiter;
        this.demoAccounts = demoAccounts;
        this.audit = audit;
    }

    /** 配置 CORS：允许本地开发端口访问 /api/**。 */
    @Bean
    WebMvcConfigurer webConfiguration() {
        return new WebMvcConfigurer() {
            @Override
            public void addCorsMappings(CorsRegistry registry) {
                registry.addMapping("/api/**")
                        .allowedOriginPatterns("http://localhost:*", "http://127.0.0.1:*")
                        .allowedMethods("GET", "POST", "PUT", "DELETE", "OPTIONS")
                        .allowedHeaders("Authorization", "Content-Type");
            }
        };
    }

    /** 健康检查接口，返回 {"status":"ok"}。 */
    @GetMapping("/health")
    Object health() {
        return map("status", "ok");
    }

    /** 登录：在限流保护下调用登录服务。 */
    @PostMapping("/auth/login")
    Object login(@RequestBody Map<String, Object> body, HttpServletRequest request) {
        return loginRateLimiter.authenticate(request.getRemoteAddr(), () -> accounts.login(body));
    }

    /** 返回演示账号配置（禁用缓存）。 */
    @GetMapping("/auth/demo")
    ResponseEntity<?> demo() {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(demoAccounts.configuration());
    }

    /** 返回当前登录用户信息（已去除密码哈希）。 */
    @GetMapping("/auth/me")
    Object me(@RequestHeader(value = "Authorization", required = false) String auth) {
        return accounts.safeUser(accounts.current(auth));
    }

    /** 退出登录。 */
    @PostMapping("/auth/logout")
    Object logout(@RequestHeader(value = "Authorization", required = false) String auth) {
        accounts.logout(auth);
        return map("message", "已退出登录");
    }

    /** 查询业务状态快照。 */
    @GetMapping("/state")
    Object state(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @RequestParam(defaultValue = "true") boolean includeCareRecords) {
        return overview.state(accounts.current(auth), includeCareRecords);
    }

    /** 分页 / 关键词查询护理记录，支持导出全部。 */
    @GetMapping("/care-records")
    Object careRecords(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @RequestParam(defaultValue = "") String q,
            @RequestParam(required = false) Long customerId,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "8") int size,
            @RequestParam(defaultValue = "false") boolean export) {
        return careRecords.search(accounts.current(auth), q, customerId, page, size, export);
    }

    /** 查询最近操作审计（仅管理员）。 */
    @GetMapping("/audit")
    Object audit(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @RequestParam(defaultValue = "" + MutationAudit.DEFAULT_LIMIT) int limit) {
        return audit.recent(accounts.current(auth), limit);
    }

    /** 私有辅助：把写操作包装为带审计的事务执行。 */
    private Object mutate(
            String auth,
            String action,
            String resource,
            Function<Map<String, Object>, Object> operation) {
        return audit.write(() -> accounts.current(auth), action, resource, operation);
    }

    /** 新增资源（通用）。 */
    @PostMapping("/{resource}")
    Object create(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable String resource,
            @RequestBody Map<String, Object> body) {
        return mutate(auth, "CREATE", resource, user -> resources.create(user, resource, body));
    }

    /** 修改资源（通用）。 */
    @PutMapping("/{resource}/{id}")
    Object update(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable String resource,
            @PathVariable long id,
            @RequestBody Map<String, Object> body) {
        return mutate(auth, "UPDATE", resource, user -> resources.update(user, resource, id, body));
    }

    /** 删除资源（通用）。 */
    @DeleteMapping("/{resource}/{id}")
    Object delete(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable String resource,
            @PathVariable long id) {
        return mutate(auth, "DELETE", resource, user -> resources.delete(user, resource, id));
    }

    /** 客户调换床位。 */
    @PostMapping("/customers/{id}/transfer")
    Object transfer(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable long id,
            @RequestBody Map<String, Object> body) {
        return mutate(auth, "TRANSFER", "customers", user -> customers.transfer(user, id, body));
    }

    /** 为客户分配健康管家。 */
    @PostMapping("/customers/{id}/assign")
    Object assign(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable long id,
            @RequestBody Map<String, Object> body) {
        return mutate(auth, "ASSIGN", "customers", user -> customers.assign(user, id, body));
    }

    /** 调整客户护理级别。 */
    @PostMapping("/customers/{id}/level")
    Object level(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable long id,
            @RequestBody Map<String, Object> body) {
        return mutate(auth, "SET_LEVEL", "customers", user -> customers.setLevel(user, id, body));
    }

    /** 编辑床位历史记录。 */
    @PutMapping("/bed-history/{id}")
    Object history(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable long id,
            @RequestBody Map<String, Object> body) {
        return mutate(
                auth, "UPDATE", "bed-history", user -> customers.history(user, id, body, false));
    }

    /** 删除床位历史记录。 */
    @DeleteMapping("/bed-history/{id}")
    Object removeHistory(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable long id) {
        return mutate(
                auth, "DELETE", "bed-history", user -> customers.history(user, id, Map.of(), true));
    }

    /** 购买护理服务（单个）。 */
    @PostMapping("/services")
    Object purchase(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @RequestBody Map<String, Object> body) {
        return mutate(auth, "PURCHASE", "services", user -> care.purchase(user, body, false));
    }

    /** 批量购买护理服务。 */
    @PostMapping("/services/batch")
    Object batch(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @RequestBody Map<String, Object> body) {
        return mutate(
                auth, "PURCHASE_BATCH", "services", user -> care.purchase(user, body, true));
    }

    /** 续费护理服务。 */
    @PostMapping("/services/{id}/renew")
    Object renew(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable long id,
            @RequestBody Map<String, Object> body) {
        return mutate(auth, "RENEW", "services", user -> care.renew(user, id, body));
    }

    /** 移除护理服务。 */
    @DeleteMapping("/services/{id}")
    Object removeService(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable long id) {
        return mutate(auth, "DELETE", "services", user -> care.removeService(user, id));
    }

    /** 录入护理记录。 */
    @PostMapping("/care-records")
    Object care(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @RequestBody Map<String, Object> body) {
        return mutate(auth, "CREATE", "care-records", user -> care.care(user, body));
    }

    /** 删除护理记录。 */
    @DeleteMapping("/care-records/{id}")
    Object removeCare(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable long id) {
        return mutate(auth, "DELETE", "care-records", user -> care.removeCare(user, id));
    }

    /** 提交外出申请。 */
    @PostMapping("/outings")
    Object outing(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @RequestBody Map<String, Object> body) {
        return mutate(auth, "APPLY", "outings", user -> approvals.apply(user, "outings", body));
    }

    /** 提交退住申请。 */
    @PostMapping("/checkouts")
    Object checkout(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @RequestBody Map<String, Object> body) {
        return mutate(auth, "APPLY", "checkouts", user -> approvals.apply(user, "checkouts", body));
    }

    /** 审批外出申请。 */
    @PostMapping("/outings/{id}/approve")
    Object approveOuting(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable long id,
            @RequestBody Map<String, Object> body) {
        return mutate(
                auth, "REVIEW", "outings", user -> approvals.approve(user, "outings", id, body));
    }

    /** 审批退住申请。 */
    @PostMapping("/checkouts/{id}/approve")
    Object approveCheckout(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable long id,
            @RequestBody Map<String, Object> body) {
        return mutate(
                auth, "REVIEW", "checkouts", user -> approvals.approve(user, "checkouts", id, body));
    }

    /** 撤回外出申请。 */
    @DeleteMapping("/outings/{id}")
    Object withdrawOuting(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable long id) {
        return mutate(auth, "WITHDRAW", "outings", user -> approvals.withdraw(user, "outings", id));
    }

    /** 撤回退住申请。 */
    @DeleteMapping("/checkouts/{id}")
    Object withdrawCheckout(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable long id) {
        return mutate(
                auth, "WITHDRAW", "checkouts", user -> approvals.withdraw(user, "checkouts", id));
    }

    /** 登记外出客户回院。 */
    @PostMapping("/outings/{id}/return")
    Object returnHome(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable long id,
            @RequestBody(required = false) Map<String, Object> body) {
        return mutate(
                auth,
                "RETURN",
                "outings",
                user -> approvals.returnHome(user, id, body == null ? Map.of() : body));
    }

    /** 统一处理业务异常，返回对应状态码与中文提示。 */
    @ExceptionHandler(ApiException.class)
    ResponseEntity<?> business(ApiException e) {
        return ResponseEntity.status(e.status).body(map("message", e.getMessage()));
    }

    /** 处理请求体解析 / 参数类型错误，统一返回 400。 */
    @ExceptionHandler({
        HttpMessageNotReadableException.class,
        MethodArgumentTypeMismatchException.class
    })
    ResponseEntity<?> badRequest(Exception e) {
        return ResponseEntity.badRequest().body(map("message", "请求参数格式不正确"));
    }

    /** 处理数据库冲突 / 字段超限，统一返回 409。 */
    @ExceptionHandler(DataAccessException.class)
    ResponseEntity<?> database(DataAccessException e) {
        return ResponseEntity.status(409).body(map("message", "数据发生冲突或输入超出字段限制，请刷新后重试"));
    }
}
