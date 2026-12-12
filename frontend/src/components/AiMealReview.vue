<script setup>
/**
 * AI 膳食安全审查面板：展示忌口冲突告警与 AI 替代建议，支持一键替换。
 * 挂载于膳食管理模块（仅管理员），通过 useAiMeal 与后端 /api/ai/meals 交互。
 */
import { onMounted } from "vue";
import { ShieldAlert, ShieldCheck, Sparkles, X } from "lucide-vue-next";
import { useAiMeal } from "../composables/useAiMeal";

const emit = defineEmits(["changed", "close"]);
const { busy, result, today, mealTypes, review, replace, syncTags } =
  useAiMeal();

/** 打开面板时滚动到可视区域，保证点击按钮后立刻看到反馈。 */
onMounted(() => {
  document
    .querySelector(".ai-meal-review")
    ?.scrollIntoView({ behavior: "smooth" });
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
const mealExplanations = {
  清真: "这位长者需要吃清真餐，这道菜含猪肉。",
  低糖: "这位长者需要少吃糖，这道菜的糖分较多。",
  软食: "这位长者需要吃软一点的食物，这道菜偏硬。",
  少盐: "这位长者需要少吃盐，这道菜偏咸。",
  忌辛辣: "这位长者不吃辣，这道菜有辣味。",
  忌油腻: "这位长者需要吃清淡些，这道菜比较油。",
};
const mealExplanation = (c) =>
  mealExplanations[c.dietTag] || "这道菜可能不合适，请核对长者的饮食要求。";
</script>

<template>
  <section class="ai-meal-review panel">
    <header class="review-head">
      <div>
        <h2><Sparkles :size="18" />AI 菜单检查</h2>
        <p>
          看看今天（{{ today }}）的菜是否合适。换菜会更改这顿饭的公用菜单。
        </p>
      </div>
      <div class="review-actions">
        <button class="ghost small" :disabled="busy" @click="syncTags">
          更新饮食要求
        </button>
        <button
          class="primary small"
          :disabled="busy"
          @click="review(today)"
        >
          {{ busy ? "正在检查，请稍等…" : "开始检查" }}
        </button>
        <button class="icon-btn" title="关闭" @click="emit('close')">
          <X :size="16" />
        </button>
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
        {{
          result.conflicts.length
            ? "菜已换好，可以再检查一次。"
            : `暂时没有发现${result.weekDay}的菜和长者的饮食要求有不合适的地方。`
        }}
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
              >（{{ c.roomNo || "未安排房间" }}） ·
              {{ mealTypes[c.mealType] || "" }} · {{ c.foodName }}
            </p>
            <p class="conflict-tag">{{ mealExplanation(c) }}</p>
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
            换成建议的菜
          </button>
          <span v-else class="no-suggest">暂时没有合适的建议</span>
        </li>
      </ul>
    </div>

    <!-- 未开始审查时的引导文案 -->
    <div v-else class="review-body">
      <p class="hint">
        点「开始检查」，助手会对照长者不能吃的东西，看看今天的菜哪些需要留心。<br />
        如果刚改过长者的饮食要求，先点「更新饮食要求」，再检查菜单。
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
