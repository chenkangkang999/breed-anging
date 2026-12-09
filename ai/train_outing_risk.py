# -*- coding: utf-8 -*-
"""
外出风险评分模型训练脚本（离线训练，运行时零 Python 依赖）。

数据来源说明（答辩口径）：
  外出走失风险没有现成公开数据集，本项目采用养老行业「冷启动」标准做法——
  以国标 GB 38600-2019《养老机构服务安全基本规范》的「九防（含防走失）」和
  机构外出管理制度为依据构建专家评分卡，用评分卡为合成样本生成标签，
  再训练 MLP 逼近该风险函数（知识蒸馏思路）。

特征（与系统数据库字段一一对应）：
  age          客户年龄        ec_customers.customer_age
  careLevel    护理级别 1-3    ec_customers.level_id（1自理/2半自理/3全程）
  escorted     是否有人陪同    ec_outings.escorted 非空=1
  overdueCount 既往超时次数    ec_outings 中 actual_return_time > expected_return_time 的条数
  psychoNeed   身心是否需照护  ec_customers.psychosomatic_state 含「需」=1
  height/weight 身高体重       ec_customers.height / weight

输出：
  backend/src/main/resources/ai/outing_risk_model.json
  （权重 + 归一化参数 + 阈值元数据，Java 侧 MlpRiskPredictor 直接加载推理）
"""
import json
import os

import numpy as np
from sklearn.metrics import accuracy_score, classification_report
from sklearn.model_selection import train_test_split
from sklearn.neural_network import MLPClassifier

# ---------------- 专家评分卡（标签生成依据，阈值同时写入模型元数据） ----------------
# 总分 >= HIGH_THRESHOLD 高危；>= MID_THRESHOLD 中危；否则低危
MID_THRESHOLD = 4
HIGH_THRESHOLD = 7


def score_card(age, care_level, escorted, overdue_count, psycho_need):
    score = 0.0
    if age >= 80:
        score += 3
    elif age >= 75:
        score += 2
    elif age >= 70:
        score += 1
    if care_level >= 3:        # 全程照护
        score += 3
    elif care_level == 2:      # 半自理照护
        score += 2
    if escorted == 0:          # 无人陪同
        score += 4
    if overdue_count >= 1:     # 既往有外出超时记录
        score += 2
    if psycho_need == 1:       # 身心状态需日常照护
        score += 1
    return score


def label_of(score):
    if score >= HIGH_THRESHOLD:
        return 2  # HIGH
    if score >= MID_THRESHOLD:
        return 1  # MID
    return 0      # LOW


# ---------------- 合成样本生成（分布贴近养老机构真实人群） ----------------
def make_dataset(n=5000, seed=42):
    rng = np.random.default_rng(seed)
    age = np.clip(np.round(rng.normal(78, 7, n)), 65, 98).astype(float)
    care_level = rng.choice([1, 2, 3], size=n, p=[0.55, 0.30, 0.15]).astype(float)
    escorted = rng.choice([0, 1], size=n, p=[0.30, 0.70]).astype(float)  # 30% 无人陪同
    overdue_count = np.clip(rng.poisson(0.35, n), 0, 5).astype(float)
    psycho_need = rng.choice([0, 1], size=n, p=[0.65, 0.35]).astype(float)
    height = np.round(rng.normal(165, 8, n), 1)
    weight = np.round(rng.normal(62, 10, n), 1)
    X = np.column_stack([age, care_level, escorted, overdue_count, psycho_need, height, weight])
    y = np.array(
        [label_of(score_card(*row[:5])) for row in X], dtype=int
    )
    return X, y


# ---------------- 训练与导出 ----------------
def main():
    X, y = make_dataset()
    # 3% 标签噪声模拟真实标注误差，提升模型泛化
    rng = np.random.default_rng(7)
    flip = rng.random(len(y)) < 0.03
    y_noisy = y.copy()
    y_noisy[flip] = (y_noisy[flip] + rng.choice([1, 2], size=flip.sum())) % 3

    X_train, X_test, y_train, y_test = train_test_split(
        X, y_noisy, test_size=0.2, random_state=42, stratify=y_noisy
    )
    mean, std = X_train.mean(axis=0), X_train.std(axis=0) + 1e-8
    Xs_train, Xs_test = (X_train - mean) / std, (X_test - mean) / std

    model = MLPClassifier(
        hidden_layer_sizes=(16, 8),
        activation="relu",
        solver="adam",
        max_iter=1200,
        random_state=42,
    )
    model.fit(Xs_train, y_train)
    acc = accuracy_score(y_test, model.predict(Xs_test))
    print("测试集准确率: %.4f" % acc)
    print(classification_report(y_test, model.predict(Xs_test), target_names=["LOW", "MID", "HIGH"]))

    payload = {
        "name": "outing_risk_mlp",
        "version": "1.0",
        "description": "养老机构长者外出风险评分（评分卡生成标签 + MLP 知识蒸馏）",
        "features": ["age", "careLevel", "escorted", "overdueCount", "psychoNeed", "height", "weight"],
        "featureNotes": {
            "age": "长者年龄",
            "careLevel": "护理级别 1自理/2半自理/3全程",
            "escorted": "外出是否有人陪同 0/1",
            "overdueCount": "既往外出超时次数",
            "psychoNeed": "身心状态是否需日常照护 0/1",
            "height": "身高 cm",
            "weight": "体重 kg",
        },
        "classes": ["LOW", "MID", "HIGH"],
        "hidden": [16, 8],
        "weights": [w.tolist() for w in model.coefs_],
        "biases": [b.tolist() for b in model.intercepts_],
        "normalization": {"mean": mean.tolist(), "std": std.tolist()},
        "scoreCard": {
            "midThreshold": MID_THRESHOLD,
            "highThreshold": HIGH_THRESHOLD,
            "rules": [
                "年龄>=80 +3；75-79 +2；70-74 +1",
                "护理级别：全程照护 +3；半自理 +2；自理 +0",
                "无人陪同 +4",
                "既往有外出超时记录 +2",
                "身心状态需日常照护 +1",
            ],
            "basis": "国标 GB 38600-2019《养老机构服务安全基本规范》九防（含防走失）及机构外出管理制度",
        },
    }
    out_path = os.path.join(
        os.path.dirname(os.path.abspath(__file__)),
        "..", "backend", "src", "main", "resources", "ai", "outing_risk_model.json",
    )
    out_path = os.path.abspath(out_path)
    os.makedirs(os.path.dirname(out_path), exist_ok=True)
    with open(out_path, "w", encoding="utf-8") as f:
        json.dump(payload, f, ensure_ascii=False, indent=2)
    print("模型已导出:", out_path)


if __name__ == "__main__":
    main()
