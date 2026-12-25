package com.neuedu.eldercare.pay.dao;

import java.util.List;
import java.util.Map;

/**
 * 缴费订单表 DAO：负责 ec_pay_orders（支付宝沙箱缴费订单）的增查改。
 */
public class PayOrderDao {

    private final Database db;

    public PayOrderDao(Database db) {
        this.db = db;
    }

    /** 新增缴费订单。 */
    public Map<String, Object> insert(Map<String, Object> data) {
        return db.insert("pay_orders", data);
    }

    /** 按订单号查询，不存在返回 null。 */
    public Map<String, Object> byOrderNo(String orderNo) {
        List<Map<String, Object>> rows = db.findBy("pay_orders", "orderNo", orderNo);
        return rows.isEmpty() ? null : rows.get(0);
    }

    /** 查询某用户的缴费订单（按创建时间倒序）。 */
    public List<Map<String, Object>> byUser(long userId) {
        return db.jdbc.query(
                "SELECT * FROM ec_pay_orders WHERE user_id=? ORDER BY id DESC",
                db.rowMapper("pay_orders"),
                userId);
    }

    /** 支付成功后回写状态、支付宝流水号与支付时间（仅待支付订单可更新）。 */
    public int markPaid(String orderNo, String tradeNo, String paidAt) {
        return db.jdbc.update(
                "UPDATE ec_pay_orders SET status='PAID', trade_no=?, paid_at=? WHERE order_no=? AND"
                    + " status='CREATED'",
                tradeNo,
                paidAt,
                orderNo);
    }

    /** 只允许关闭待支付订单，保留已到账状态。 */
    public int markClosed(String orderNo) {
        return db.jdbc.update(
                "UPDATE ec_pay_orders SET status='CLOSED' WHERE order_no=? AND status='CREATED'",
                orderNo);
    }
}
