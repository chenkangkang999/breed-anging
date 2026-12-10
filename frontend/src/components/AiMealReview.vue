<script setup>
/**
 * AI 膳食安全审查面板：展示忌口冲突告警与 AI 替代建议，支持一键替换。
 * 挂载于膳食管理模块（仅管理员），通过 useAiMeal 与后端 /api/ai/meals 交互。
 */
import { onMounted } from "vue";
import { ShieldAlert, ShieldCheck, Sparkles, X } from "lucide-vue-next";
import { useAiMeal } from "../composables/useAiMeal";

const emit = defineEmits(["changed", "close"]);
const { busy, result, today, mealTypes, review, replace, syncTags } = useAiMeal();

/** 打开面板时滚动到可视区域，保证点击按钮后立刻看到反馈。 */
onMounted(() => {
  document.querySelector(".ai-meal-review")?.scrollIntoView({ behavior: "smooth" });
});

/** 未替换的冲突数。 */
const pending = () =>
  (result.value?.conflicts || []).filter((c) => !c.replaced).length;

/** 执行替换并通知父组件刷新膳食数据。 */
async function doReplace(conflict) {
  await replace(conflict);
  if (conflict.replaced) emit("changed");
}

/** 冲突卡片内展示的忌口与菜品标签对照文案。 */
const tagText = (c) => `忌口「${c.dietTag}」 × 菜品含「${c.foodTag}」`;
</script>

<template>
  <section class="ai-meal-review panel">
    <header class="review-head">
      <div>
        <h2><Sparkles :size="18" />AI 膳食安全审查</h2>
        <p>自动对照 {{ today }}排餐与在住长者的忌口标签，揪出安全隐患</p>
      </div>
      <div class="review-actions">
        <button class="ghost small" :disabled="busy" @click="syncTags">同步标签</button>
        <button class="primary small" :disabled="busy" @click="review(today)">
          {{ busy ? "AI 分析中…" : "开始审查" }}
        </button>
        <button class="icon-btn" title="关闭" @click="emit('close')"><X :size="16" /></button>
      </div>
    </header>

    <!-- 审查结果：冲突告警列表 / 全部安全 -->
    <div v-if="result" class="review-body">
      <p
        v-if="!result.conflicts.length || pending() === 0"
        class="all-clear"
        role="status"
      >
        <ShieldCheck :size="20" />
        {{ result.conflicts.length ? "所有冲突已处理，排餐安全" : `${result.weekDay}排餐与全体在住长者忌口无冲突` }}
      </p>
      <ul v-else class="conflict-list">
        <li
          v-for="c in result.conflicts.filter((x) => !x.replaced)"
          :key="c.mealId + '-' + c.customerId"
          class="conflict-card"
        >
          <div class="conflict-icon"><ShieldAlert :size="20" /></div>
          <div class="conflict-main">
            <p class="conflict-title">
              <strong>{{ c.customerName }}</strong
              >（{{ c.roomNo || "未安排房间" }}） · {{ mealTypes[c.mealType] || "" }}
              · {{ c.foodName }}
            </p>
            <p class="conflict-tag">{{ tagText(c) }}</p>
            <p v-if="c.reason" class="conflict-advice">
              <Sparkles :size="14" />{{ c.reason }}
            </p>
          </div>
          <button
            v-if="Number(c.suggestFoodId) > 0"
            class="replace-btn"
            :disabled="busy"
            @click="doReplace(c)"
          >
            一键替换
          </button>
          <span v-else class="no-suggest">暂无合适替代</span>
        </li>
      </ul>
    </div>

    <!-- 未开始审查时的引导文案 -->
    <div v-else class="review-body">
      <p class="hint">
        点击「开始审查」，AI 会读取在住长者的饮食偏好档案，检查 {{ today }}三餐的每一道菜是否触碰忌口红线（清真、低糖、软食、少盐、忌辛辣、忌油腻）。<br />
        新增长者偏好或新食品后，下次审查会<strong>自动</strong>为它们抽取标签；修改过已有偏好，请点「同步标签」刷新后再审查。
      </p>
    </div>
  </section>
</template>

<style scoped>
.ai-meal-review {
  margin-bottom: 24px;
  border-left: 4px solid #b34b4b;
}
.review-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 16px;
  padding: 18px 22px;
  border-bottom: 1px solid #f0e2e2;
  background: linear-gradient(90deg, #fdf6f6, #ffffff);
}
.review-head h2 {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 16px;
  color: #8c3a3a;
  margin-bottom: 4px;
}
.review-head p {
  font-size: 12.5px;
  color: #b98a8a;
}
.review-actions {
  display: flex;
  gap: 10px;
  align-items: center;
}
button.small {
  padding: 7px 14px;
  font-size: 12.5px;
}
.icon-btn {
  border: none;
  background: transparent;
  color: #c9a5a5;
  cursor: pointer;
  padding: 4px;
  border-radius: 6px;
}
.icon-btn:hover {
  color: #8c3a3a;
  background: #f7eded;
}
.review-body {
  padding: 18px 22px;
}
.hint {
  font-size: 13px;
  color: #8a7a6a;
  line-height: 1.8;
}
.all-clear {
  display: flex;
  align-items: center;
  gap: 8px;
  color: #4f7d5c;
  font-size: 13.5px;
  background: #f0f7f1;
  border: 1px solid #d5e8d8;
  border-radius: 8px;
  padding: 12px 14px;
}
.conflict-list {
  list-style: none;
  display: flex;
  flex-direction: column;
  gap: 12px;
  /* 冲突较多时限制高度、内部滚动，避免把下方内容挤得太远 */
  max-height: 380px;
  overflow-y: auto;
  padding-right: 4px;
}
.conflict-card {
  display: flex;
  gap: 12px;
  align-items: flex-start;
  background: #fff8f6;
  border: 1px solid #f2d3ce;
  border-left: 4px solid #d9644e;
  border-radius: 8px;
  padding: 13px 15px;
}
.conflict-icon {
  color: #d9644e;
  margin-top: 2px;
  flex-shrink: 0;
}
.conflict-main {
  flex: 1;
  min-width: 0;
}
.conflict-title {
  font-size: 13.5px;
  color: #5c463f;
  margin-bottom: 5px;
}
.conflict-title strong {
  color: #a4473a;
}
.conflict-tag {
  font-size: 12.5px;
  color: #c05643;
  font-weight: 550;
  margin-bottom: 5px;
}
.conflict-advice {
  font-size: 12.5px;
  color: #8a7a6a;
  line-height: 1.6;
  display: flex;
  align-items: flex-start;
  gap: 5px;
}
.conflict-advice svg {
  margin-top: 2px;
  color: #b98a4f;
  flex-shrink: 0;
}
.replace-btn {
  flex-shrink: 0;
  background: #b34b4b;
  color: #fff;
  border: none;
  border-radius: 7px;
  padding: 7px 13px;
  font-size: 12.5px;
  cursor: pointer;
}
.replace-btn:hover {
  background: #9a3d3d;
}
.replace-btn:disabled {
  opacity: 0.55;
  cursor: not-allowed;
}
.no-suggest {
  flex-shrink: 0;
  font-size: 12px;
  color: #b98a8a;
}
@media (max-width: 650px) {
  .review-head {
    flex-direction: column;
    align-items: stretch;
  }
  .review-actions {
    justify-content: flex-end;
  }
}
</style>
