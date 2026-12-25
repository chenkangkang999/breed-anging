package com.neuedu.eldercare.pay.controller;

import static com.neuedu.eldercare.pay.dao.Database.map;

import com.neuedu.eldercare.pay.service.AccountService;
import com.neuedu.eldercare.pay.service.PayService;

import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * 在线缴费接口：发起支付宝沙箱缴费、查询订单状态与关闭订单。
 *
 * <p>前端发起缴费后拿到收银台表单并打开付款页，随后轮询
 * {@code GET /api/pay/orders/{orderNo}} 确认到账。
 */
@RestController
@RequestMapping("/api/pay")
public class PayController {

    private final PayService payments;
    private final AccountService accounts;

    public PayController(PayService payments, AccountService accounts) {
        this.payments = payments;
        this.accounts = accounts;
    }

    /** 发起缴费：创建订单并返回支付宝收银台表单。 */
    @PostMapping("/orders")
    Object create(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @RequestBody Map<String, Object> body) {
        return payments.create(accounts.current(auth), body);
    }

    /** 当前用户的缴费订单列表。 */
    @GetMapping("/orders")
    Object list(@RequestHeader(value = "Authorization", required = false) String auth) {
        return payments.list(accounts.current(auth));
    }

    /** 查询订单支付状态（前端轮询接口）。 */
    @GetMapping("/orders/{orderNo}")
    Object status(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable String orderNo) {
        return payments.status(accounts.current(auth), orderNo);
    }

    /** 关闭未支付的订单。 */
    @DeleteMapping("/orders/{orderNo}")
    Object close(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable String orderNo) {
        payments.close(accounts.current(auth), orderNo);
        return map("message", "订单已关闭");
    }
}
