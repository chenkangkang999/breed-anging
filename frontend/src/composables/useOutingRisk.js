/**
 * AI 外出风控：拉取外出申请的 MLP 风险评分与 AI 建议（GET /api/ai/outings/{id}/risk）。
 * 结果按 outingId 缓存，避免同一条申请重复调用后端。
 */
import { ref } from "vue";
import { api } from "./useApi";

/** outingId -> 风险评审结果缓存。 */
const cache = new Map();

export function useOutingRisk() {
  const busy = ref(false);

  /** 获取单条申请的风险结果（未评审时后端自动计算，含 LLM 建议）。45 秒超时兜底，防止后端异常时界面无限等待。 */
  async function riskOf(id) {
    if (cache.has(id)) return cache.get(id);
    const ctrl = new AbortController();
    const timer = setTimeout(() => ctrl.abort(), 45000);
    try {
      const r = await api(`/ai/outings/${id}/risk`, "GET", undefined, ctrl.signal);
      cache.set(id, r);
      return r;
    } finally {
      clearTimeout(timer);
    }
  }

  /** 批量拉取待审批（auditStatus=0）申请的风险结果，单条失败不阻塞其余。 */
  async function loadAll(rows) {
    busy.value = true;
    try {
      const pending = rows.filter((r) => Number(r.auditStatus) === 0);
      await Promise.all(
        pending.map(async (r) => {
          try {
            await riskOf(r.id);
          } catch {
            /* 单条失败跳过 */
          }
        }),
      );
    } finally {
      busy.value = false;
    }
  }

  /** 读取缓存中的风险结果。 */
  const get = (id) => cache.get(id);

  /** 等级 -> 中文徽标文案。 */
  const levelText = (r) =>
    r?.riskLevel === "HIGH" ? "高危" : r?.riskLevel === "MID" ? "中危" : "低危";

  return { busy, riskOf, loadAll, get, levelText };
}
