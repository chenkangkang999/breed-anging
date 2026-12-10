package com.neuedu.eldercare.service;

import static com.neuedu.eldercare.dao.Database.map;
import static com.neuedu.eldercare.dao.Database.number;
import static com.neuedu.eldercare.dao.Database.text;

import com.neuedu.eldercare.config.DeepSeekClient;
import com.neuedu.eldercare.dao.Database;

import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * 外出风险评审服务：把长者档案与外出申请转成模型特征，
 * 用 MLP 打分后由 DeepSeek 生成白话建议，结果落表留痕（ec_outing_risks）。
 *
 * <p>流程：提交/审批外出申请时调用 {@link #assess} -> 特征提取 ->
 * {@link MlpRiskPredictor} 本地推理 -> LLM 生成建议（未配置密钥时走规则模板）-> 落库。
 */
@Service
public class OutingRiskService {

    private final Database db;
    private final MlpRiskPredictor predictor;
    private final DeepSeekClient deepSeek;

    public OutingRiskService(Database db, MlpRiskPredictor predictor, DeepSeekClient deepSeek) {
        this.db = db;
        this.predictor = predictor;
        this.deepSeek = deepSeek;
    }

    /** 查询外出申请的风险评审结果，未评审则自动计算并落库。 */
    public Map<String, Object> riskFor(long outingId) {
        Map<String, Object> outing = db.get("outings", outingId);
        List<Map<String, Object>> rows = db.findBy("outing_risks", "outingId", outingId);
        if (!rows.isEmpty()) return toApi(rows.get(0));
        return assess(outing);
    }

    /** 重新计算并更新风险评审结果。 */
    public Map<String, Object> reassess(long outingId) {
        return assess(db.get("outings", outingId));
    }

    // ---------- 内部实现 ----------

    private Map<String, Object> assess(Map<String, Object> outing) {
        long outingId = number(outing.get("id"));
        Map<String, Object> customer = db.get("customers", number(outing.get("customerId")));
        double[] features = buildFeatures(customer, outing);
        MlpRiskPredictor.RiskResult r = predictor.predict(features);
        String advice = generateAdvice(customer, outing, r);
        double score = r.score();
        String level = r.level();
        db.mutate(
                () -> {
                    List<Map<String, Object>> rows = db.findBy("outing_risks", "outingId", outingId);
                    Map<String, Object> patch =
                            map(
                                    "riskScore", score,
                                    "riskLevel", level,
                                    "aiSuggestion", advice,
                                    "createdAt", LocalDateTime.now().toString());
                    if (rows.isEmpty()) {
                        patch.put("outingId", outingId);
                        db.insert("outing_risks", patch);
                    } else {
                        db.update("outing_risks", number(rows.get(0).get("id")), patch);
                    }
                    return null;
                });
        return map(
                "outingId", outingId,
                "riskScore", score,
                "riskLevel", level,
                "aiSuggestion", advice);
    }

    /** 特征提取：与训练脚本 train_outing_risk.py 的特征定义一一对应。 */
    private double[] buildFeatures(Map<String, Object> customer, Map<String, Object> outing) {
        double age = decimal(customer.get("customerAge"));
        double careLevel = decimal(customer.get("levelId"));
        // 陪同人字段填「无」「独自」等视为无人陪同
        String escort = text(outing.get("escorted")).trim();
        double escorted =
                escort.isBlank() || escort.equals("无") || escort.equals("独自") ? 0 : 1;
        double overdueCount = overdueCount(number(customer.get("id")));
        double psychoNeed = text(customer.get("psychosomaticState")).contains("需") ? 1 : 0;
        double height = decimal(customer.get("height"));
        double weight = decimal(customer.get("weight"));
        return new double[] {age, careLevel, escorted, overdueCount, psychoNeed, height, weight};
    }

    /** 安全的小数解析：身高体重等 DECIMAL 列不能走 Long.parseLong。 */
    private static double decimal(Object value) {
        if (value == null || value.toString().isBlank()) return 0;
        try {
            return Double.parseDouble(value.toString());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** 既往外出超时次数：实际返回时间晚于预计返回时间的记录数。 */
    private double overdueCount(long customerId) {
        return db.findBy("outings", "customerId", customerId).stream()
                .filter(
                        o -> {
                            String actual = text(o.get("actualReturnTime"));
                            String expected = text(o.get("expectedReturnTime"));
                            return !actual.isBlank()
                                    && !expected.isBlank()
                                    && actual.compareTo(expected) > 0;
                        })
                .count();
    }

    /** 生成白话建议：优先 DeepSeek，未配置密钥或调用失败时走规则模板兜底。 */
    private String generateAdvice(
            Map<String, Object> customer,
            Map<String, Object> outing,
            MlpRiskPredictor.RiskResult r) {
        String level = r.level();
        String levelText = "LOW".equals(level) ? "低" : "MID".equals(level) ? "中" : "高";
        try {
            if (deepSeek.configured()) {
                String system =
                        "你是养老机构的安全管理助手。根据长者信息、外出申请与风险评分，"
                                + "用不超过 60 字的白话给出 1-2 条外出安全建议（如是否建议家属陪同、返回时间提醒）。"
                                + "不要输出其他内容。";
                String user =
                        "长者：" + text(customer.get("customerName"))
                                + "，年龄 " + number(customer.get("customerAge"))
                                + "，护理级别 " + number(customer.get("levelId"))
                                + "（1自理/2半自理/3全程），身心状态：" + text(customer.get("psychosomaticState"))
                                + "。外出申请：原因" + text(outing.get("outgoingReason"))
                                + "，陪同人：" + (text(outing.get("escorted")).isBlank() ? "无" : text(outing.get("escorted")))
                                + "，预计返回：" + text(outing.get("expectedReturnTime"))
                                + "。AI 风险评分：" + r.score() + " 分（" + levelText + "风险）。";
                return deepSeek.chat(system, user, false).trim();
            }
        } catch (RuntimeException ignored) {
            // LLM 不可用时降级为规则模板，不阻塞风险评分主流程
        }
        if ("HIGH".equals(level))
            return "高风险：建议要求家属陪同并电话确认行程；无人陪同请谨慎审批，提醒按时返回。";
        if ("MID".equals(level)) return "中等风险：建议与家属确认陪同人员与返回时间后再审批。";
        return "低风险：按流程审批即可，提醒长者按时返回。";
    }

    private Map<String, Object> toApi(Map<String, Object> row) {
        return map(
                "outingId", number(row.get("outingId")),
                // riskScore 落库为小数（如 100.0），必须用 decimal 解析，不能走 number()
                "riskScore", Math.round(decimal(row.get("riskScore"))),
                "riskLevel", text(row.get("riskLevel")),
                "aiSuggestion", text(row.get("aiSuggestion")),
                "createdAt", text(row.get("createdAt")));
    }
}
