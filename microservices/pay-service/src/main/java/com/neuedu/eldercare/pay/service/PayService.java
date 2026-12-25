package com.neuedu.eldercare.pay.service;

import static com.neuedu.eldercare.pay.dao.Database.map;
import static com.neuedu.eldercare.pay.dao.Database.number;
import static com.neuedu.eldercare.pay.dao.Database.text;

import com.alipay.api.AlipayApiException;
import com.alipay.api.AlipayClient;
import com.alipay.api.request.AlipayTradeCloseRequest;
import com.alipay.api.request.AlipayTradePagePayRequest;
import com.alipay.api.request.AlipayTradeQueryRequest;
import com.alipay.api.response.AlipayTradePagePayResponse;
import com.alipay.api.response.AlipayTradeQueryResponse;
import com.neuedu.eldercare.pay.ApiException;
import com.neuedu.eldercare.pay.config.AlipayConfiguration.AlipayProperties;
import com.neuedu.eldercare.pay.dao.Database;
import com.neuedu.eldercare.pay.dao.PayOrderDao;

import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 在线缴费服务：对接支付宝沙箱的电脑网站支付。
 *
 * <p>流程：{@link #create} 创建订单并生成收银台表单 -> 用户跳转支付宝付款 ->
 * 前端轮询 {@link #status} 调用交易查询接口确认到账 -> 到账后回写订单状态。
 * 本地开发不需要公网回调地址，用「主动查询」代替异步通知。
 */
@Service
public class PayService {

    /** 单笔缴费金额上限（元）。 */
    private static final double MAX_AMOUNT = 100000;

    private final Database db;
    private final PayOrderDao orders;
    private final AlipayClient alipay;
    private final AlipayProperties properties;

    public PayService(Database db, AlipayClient alipay, AlipayProperties properties) {
        this.db = db;
        this.orders = new PayOrderDao(db);
        this.alipay = alipay;
        this.properties = properties;
    }

    /** 发起缴费：校验金额、创建订单并生成支付宝收银台表单。 */
    public Map<String, Object> create(Map<String, Object> actor, Map<String, Object> data) {
        AccountService.adminOnly(actor);
        checkConfigured();
        String subject = text(data.get("subject"));
        if (subject.isBlank()) throw new ApiException(400, "请填写缴费项目");
        double amount = number(data.get("amount"));
        if (amount <= 0 || amount > MAX_AMOUNT)
            throw new ApiException(400, "缴费金额需在 0.01 ~ 100000 元之间");

        String orderNo = nextOrderNo();
        orders.insert(
                map(
                        "orderNo",
                        orderNo,
                        "userId",
                        actor.get("id"),
                        "subject",
                        subject,
                        "amount",
                        amount,
                        "status",
                        "CREATED",
                        "createdAt",
                        LocalDateTime.now().toString()));

        AlipayTradePagePayRequest request = new AlipayTradePagePayRequest();
        // 支付完成后跳回本系统，并带上订单号以便前端恢复轮询
        request.setReturnUrl(properties.returnUrl() + "?orderNo=" + orderNo);
        request.setBizContent(
                "{"
                        + "\"out_trade_no\":\"" + orderNo + "\","
                        + "\"total_amount\":\"" + String.format("%.2f", amount) + "\","
                        + "\"subject\":\"东软颐养中心-" + subject + "\","
                        + "\"product_code\":\"FAST_INSTANT_TRADE_PAY\""
                        + "}");
        try {
            AlipayTradePagePayResponse response = alipay.pageExecute(request);
            if (!response.isSuccess())
                throw new ApiException(502, "支付宝下单失败：" + response.getSubMsg());
            return map("orderNo", orderNo, "form", response.getBody());
        } catch (AlipayApiException e) {
            throw new ApiException(502, "支付宝下单失败：" + e.getErrMsg());
        }
    }

    /** 查询订单支付状态（前端轮询接口），到账后自动回写订单。 */
    public Map<String, Object> status(Map<String, Object> actor, String orderNo) {
        Map<String, Object> order = ownedOrder(actor, orderNo);
        if (!"CREATED".equals(order.get("status"))) return order;
        checkConfigured();

        AlipayTradeQueryRequest request = new AlipayTradeQueryRequest();
        request.setBizContent("{\"out_trade_no\":\"" + orderNo + "\"}");
        try {
            AlipayTradeQueryResponse response = alipay.execute(request);
            if (response.isSuccess()) {
                String tradeStatus = response.getTradeStatus();
                if ("TRADE_SUCCESS".equals(tradeStatus) || "TRADE_FINISHED".equals(tradeStatus)) {
                    db.mutate(
                            () ->
                                    orders.markPaid(
                                            orderNo,
                                            response.getTradeNo(),
                                            LocalDateTime.now().toString()));
                } else if ("TRADE_CLOSED".equals(tradeStatus)) {
                    orders.markClosed(orderNo);
                }
            }
            // 支付宝侧还没有这笔交易（用户未支付）时，保持订单原状态返回
            return orders.byOrderNo(orderNo);
        } catch (AlipayApiException e) {
            throw new ApiException(502, "支付宝查询失败：" + e.getErrMsg());
        }
    }

    /** 当前用户的缴费订单列表。 */
    public List<Map<String, Object>> list(Map<String, Object> actor) {
        AccountService.adminOnly(actor);
        return orders.byUser(number(actor.get("id")));
    }

    /** 关闭未支付的订单（同步通知支付宝关单，失败不阻塞本地关闭）。 */
    public void close(Map<String, Object> actor, String orderNo) {
        Map<String, Object> order = ownedOrder(actor, orderNo);
        if (!"CREATED".equals(order.get("status")))
            throw new ApiException(400, "仅待支付订单可以关闭");
        AlipayTradeCloseRequest request = new AlipayTradeCloseRequest();
        request.setBizContent("{\"out_trade_no\":\"" + orderNo + "\"}");
        try {
            alipay.execute(request);
        } catch (AlipayApiException ignored) {
            // 沙箱关单偶发失败时允许本地直接关闭，避免用户无法取消订单
        }
        if (orders.markClosed(orderNo) == 0)
            throw new ApiException(409, "订单状态已变更，请刷新后重试");
    }

    /** 按当前管理员的订单范围读取订单。 */
    private Map<String, Object> ownedOrder(Map<String, Object> actor, String orderNo) {
        AccountService.adminOnly(actor);
        Map<String, Object> order = orders.byOrderNo(orderNo);
        if (order == null || number(order.get("userId")) != number(actor.get("id")))
            throw new ApiException(404, "订单不存在");
        return order;
    }

    /** 生成订单号：PY + 年月日时分秒 + 3 位随机数。 */
    private static String nextOrderNo() {
        return "PY"
                + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMddHHmmss"))
                + String.format("%03d", ThreadLocalRandom.current().nextInt(1000));
    }

    /** 未配置沙箱参数时给出明确提示，避免出现难以排查的底层报错。 */
    private void checkConfigured() {
        if (properties.appId().isBlank()
                || properties.privateKey().isBlank()
                || properties.alipayPublicKey().isBlank())
            throw new ApiException(
                    503,
                    "请先在 application.properties 中配置支付宝沙箱参数（eldercare.pay.*）");
    }
}
