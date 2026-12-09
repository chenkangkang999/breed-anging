/**
 * AI 膳食安全审查：调用 /api/ai/meals 同步标签、审查排餐与一键替换冲突菜品。
 * 后端三层设计：LLM 抽取标签 -> 本地规则比对冲突 -> LLM 生成替代建议。
 */
import { ref } from "vue";
import { api, message } from "./useApi";

export function useAiMeal() {
  /** 审查请求进行中。 */
  const busy = ref(false);
  /** 最近一次审查结果：{ weekDay, synced, conflicts: [...] }。 */
  const result = ref(null);

  const weekDays = ["周一", "周二", "周三", "周四", "周五", "周六", "周日"];
  /** 今天的星期（与后端 weekDay 取值一致）。 */
  const today = weekDays[(new Date().getDay() + 6) % 7];
  /** 餐次编号 -> 名称。 */
  const mealTypes = { 1: "早餐", 2: "午餐", 3: "晚餐" };

  /** 审查指定星期的排餐（默认今天）。 */
  async function review(weekDay = today) {
    busy.value = true;
    result.value = null;
    try {
      result.value = await api("/ai/meals/review", "POST", { weekDay });
      return result.value;
    } catch (e) {
      message(e.message, true);
      throw e;
    } finally {
      busy.value = false;
    }
  }

  /** 一键把冲突菜品替换为 AI 建议的替代食品。 */
  async function replace(conflict) {
    busy.value = true;
    try {
      await api("/ai/meals/replace", "POST", {
        mealId: conflict.mealId,
        foodId: conflict.suggestFoodId,
      });
      conflict.replaced = true;
      message("冲突菜品已替换，膳食日历已更新");
    } catch (e) {
      message(e.message, true);
    } finally {
      busy.value = false;
    }
  }

  /** 手动重建忌口与食品标签。 */
  async function syncTags() {
    busy.value = true;
    try {
      await api("/ai/meals/sync-tags", "POST");
      message("标签已重新同步");
    } catch (e) {
      message(e.message, true);
    } finally {
      busy.value = false;
    }
  }

  return { busy, result, today, mealTypes, review, replace, syncTags };
}
