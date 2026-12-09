package com.neuedu.eldercare.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.neuedu.eldercare.ApiException;

import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * MLP 外出风险推理器：加载训练脚本导出的模型 JSON，用纯 Java 完成前向传播。
 *
 * <p>训练在 Python 离线完成（ai/train_outing_risk.py，专家评分卡生成标签 +
 * 合成扩增 + sklearn MLP），权重导出为 JSON 随资源打包；运行时零 Python 依赖，
 * 答辩可讲「模型部署轻量化：Java 原生推理」。
 */
@Service
public class MlpRiskPredictor {

    /** 特征顺序（与训练脚本一致）。 */
    public static final String[] FEATURES = {
        "age", "careLevel", "escorted", "overdueCount", "psychoNeed", "height", "weight"
    };

    private final double[] mean;
    private final double[] std;
    /** 每层权重：[层][输入维度][输出维度]。 */
    private final double[][][] weights;
    /** 每层偏置：[层][输出维度]。 */
    private final double[][] biases;
    /** 输出类别顺序（LOW/MID/HIGH）。 */
    private final String[] classes;

    public MlpRiskPredictor(ObjectMapper json) {
        try {
            JsonNode model =
                    json.readTree(
                            new ClassPathResource("ai/outing_risk_model.json")
                                    .getInputStream());
            mean = asDoubleArray(model.path("normalization").path("mean"));
            std = asDoubleArray(model.path("normalization").path("std"));
            classes = new String[3];
            for (int i = 0; i < 3; i++)
                classes[i] = model.path("classes").path(i).asText();
            int layers = model.path("weights").size();
            weights = new double[layers][][];
            biases = new double[layers][];
            for (int l = 0; l < layers; l++) {
                JsonNode wl = model.path("weights").path(l);
                JsonNode bl = model.path("biases").path(l);
                int in = wl.size();
                int out = wl.get(0).size();
                weights[l] = new double[in][out];
                biases[l] = new double[out];
                for (int i = 0; i < in; i++)
                    for (int o = 0; o < out; o++) weights[l][i][o] = wl.get(i).get(o).asDouble();
                for (int o = 0; o < out; o++) biases[l][o] = bl.get(o).asDouble();
            }
        } catch (IOException e) {
            throw new ApiException(500, "外出风险模型加载失败：" + e.getMessage());
        }
    }

    /** 风险预测结果。 */
    public record RiskResult(double score, String level, double low, double mid, double high) {}

    /** 前向传播：标准化 -> ReLU 隐层 -> Softmax 输出。 */
    public RiskResult predict(double[] x) {
        if (x.length != FEATURES.length)
            throw new ApiException(500, "风险特征数量不匹配");
        double[] v = new double[x.length];
        for (int i = 0; i < x.length; i++) v[i] = (x[i] - mean[i]) / std[i];
        // 隐层 ReLU
        for (int l = 0; l < weights.length - 1; l++) {
            double[] next = new double[weights[l][0].length];
            for (int o = 0; o < next.length; o++) {
                double s = biases[l][o];
                for (int i = 0; i < v.length; i++) s += v[i] * weights[l][i][o];
                next[o] = Math.max(0, s);
            }
            v = next;
        }
        // 输出层 + Softmax
        int last = weights.length - 1;
        double[] z = new double[weights[last][0].length];
        for (int o = 0; o < z.length; o++) {
            double s = biases[last][o];
            for (int i = 0; i < v.length; i++) s += v[i] * weights[last][i][o];
            z[o] = s;
        }
        double max = Math.max(z[0], Math.max(z[1], z[2]));
        double sum = 0;
        for (int o = 0; o < 3; o++) {
            z[o] = Math.exp(z[o] - max);
            sum += z[o];
        }
        double low = z[0] / sum, mid = z[1] / sum, high = z[2] / sum;
        int idx = high >= low && high >= mid ? 2 : (mid >= low ? 1 : 0);
        // 风险分：中危概率折半 + 高危概率，映射到 0-100
        double score = Math.round(100 * (mid * 0.5 + high));
        return new RiskResult(score, classes[idx], low, mid, high);
    }

    private static double[] asDoubleArray(JsonNode node) {
        double[] a = new double[node.size()];
        for (int i = 0; i < a.length; i++) a[i] = node.get(i).asDouble();
        return a;
    }
}
