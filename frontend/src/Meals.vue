<script setup>
/**
 * 膳食管理模块：装配统计卡片、页签与各视图组件。
 * 业务逻辑集中在 composables/useMeals.js；
 * 日历 / 食品库与偏好列表 / 弹窗分别拆分为子组件。
 */
import { ref } from "vue";
import {
  CalendarDays,
  Carrot,
  Heart,
  Leaf,
  Plus,
  Sparkles,
} from "lucide-vue-next";
import vReveal from "./revealOnScroll.js";
import { useMeals } from "./composables/useMeals";
import MealsCalendar from "./components/MealsCalendar.vue";
import MealsLibrary from "./components/MealsLibrary.vue";
import MealsModal from "./components/MealsModal.vue";
import AiMealReview from "./components/AiMealReview.vue";

const props = defineProps({
  state: { type: Object, default: () => ({}) },
  isAdmin: Boolean,
});
const emit = defineEmits(["refresh", "message"]);

/** AI 安全审查面板开关。 */
const aiReviewOpen = ref(false);

const {
  tab,
  query,
  foodType,
  page,
  busy,
  error,
  modal,
  confirmDelete,
  form,
  days,
  mealTypes,
  meals,
  foods,
  customers,
  types,
  today,
  weekStats,
  pageCount,
  shownRows,
  modalTitle,
  open,
  close,
  closeDelete,
  remove,
  save,
  doDelete,
  selectTab,
} = useMeals(props, emit);
</script>

<template>
  <div class="meals-management">
    <div class="page-heading">
      <div>
        <h1 tabindex="-1" data-dialog-fallback>膳食管理</h1>
        <p>用心搭配每一餐，让营养与关怀相伴。</p>
      </div>
      <div class="heading-actions">
        <button
          v-if="isAdmin && tab === 'calendar'"
          class="ai-btn"
          @click="aiReviewOpen = !aiReviewOpen"
        >
          <Sparkles :size="17" />检查菜单
        </button>
        <button
          v-if="isAdmin"
          class="primary"
          @click="
            open(
              tab === 'calendar'
                ? 'meal'
                : tab === 'foods'
                  ? 'food'
                  : 'preference',
            )
          "
        >
          <Plus :size="17" />{{
            tab === "calendar"
              ? "安排膳食"
              : tab === "foods"
                ? "新增食品"
                : "新增饮食档案"
          }}
        </button>
      </div>
    </div>

    <!-- 顶部统计卡片 -->
    <div class="meal-stats">
      <div
        v-for="(stat, index) in weekStats"
        :key="stat.label"
        v-reveal="index * 40"
        class="meal-stat panel"
      >
        <div class="meal-stat-icon" :class="`color-${index}`">
          <component :is="stat.icon" :size="21" />
        </div>
        <div>
          <p>{{ stat.label }}</p>
          <strong>{{ stat.value }}</strong>
        </div>
        <Leaf v-if="index === 0" :size="58" class="stat-leaf" />
      </div>
    </div>

    <section class="panel meal-panel">
      <div class="tabs" role="tablist" aria-label="膳食管理分类">
        <button
          :class="{ active: tab === 'calendar' }"
          role="tab"
          :aria-selected="tab === 'calendar'"
          @click="selectTab('calendar')"
        >
          <CalendarDays :size="16" />膳食日历
        </button>
        <button
          :class="{ active: tab === 'foods' }"
          role="tab"
          :aria-selected="tab === 'foods'"
          @click="selectTab('foods')"
        >
          <Carrot :size="16" />食品库
        </button>
        <button
          :class="{ active: tab === 'preferences' }"
          role="tab"
          :aria-selected="tab === 'preferences'"
          @click="selectTab('preferences')"
        >
          <Heart :size="16" />饮食偏好
        </button>
      </div>

      <!-- 膳食日历视图 -->
      <MealsCalendar
        v-if="tab === 'calendar'"
        :days="days"
        :meal-types="mealTypes"
        :today="today"
        :meals="meals"
        :foods="foods"
        :is-admin="isAdmin"
        @add="(day, type) => open('meal', null, day, type)"
        @edit="(meal) => open('meal', meal)"
      />
      <!-- 食品库 / 饮食偏好列表视图 -->
      <MealsLibrary
        v-else
        :tab="tab"
        :types="types"
        :shown-rows="shownRows"
        :meals="meals"
        :customers="customers"
        :is-admin="isAdmin"
        :page-count="pageCount"
        v-model:query="query"
        v-model:food-type="foodType"
        v-model:page="page"
        @edit="(type, row) => open(type, row)"
        @remove="remove"
      />
    </section>

    <!-- AI 膳食安全审查面板：位于页签下方，打开时自动滚动到面板（仅管理员、膳食日历页签下可用） -->
    <AiMealReview
      v-if="aiReviewOpen && tab === 'calendar'"
      @changed="emit('refresh')"
      @close="aiReviewOpen = false"
    />

    <!-- 新增 / 编辑弹窗 与 删除确认弹窗 -->
    <MealsModal
      :modal="modal"
      :confirm-delete="confirmDelete"
      :form="form"
      :busy="busy"
      :error="error"
      :days="days"
      :meal-types="mealTypes"
      :foods="foods"
      :customers="customers"
      :modal-title="modalTitle"
      @save="save"
      @close="close"
      @close-delete="closeDelete"
      @remove-meal="remove('meal', form)"
      @do-delete="doDelete"
    />
  </div>
</template>

<style scoped>
.heading-actions {
  display: flex;
  align-items: center;
  gap: 12px;
}
.heading-actions .ai-btn {
  display: inline-flex;
  align-items: center;
  gap: 7px;
  background: #fdf3e7;
  color: #b07a3d;
  border: 1px solid #f0d9b8;
  border-radius: 9px;
  padding: 10px 16px;
  font-size: 13.5px;
  cursor: pointer;
  font-family: inherit;
}
.heading-actions .ai-btn:hover {
  background: #fae9d4;
}
.meal-stats {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 20px;
  margin-bottom: 24px;
}
.meal-stat {
  position: relative;
  padding: 22px 25px;
  display: flex;
  gap: 17px;
  align-items: center;
  overflow: hidden;
}
.meal-stat-icon {
  width: 47px;
  height: 47px;
  border-radius: 12px;
  background: #edf4e8;
  color: #83a16c;
  display: grid;
  place-items: center;
}
.meal-stat-icon.color-1 {
  background: #fdf2dc;
  color: #c3a361;
}
.meal-stat-icon.color-2 {
  background: #eaf1f9;
  color: #8c9fbc;
}
.meal-stat p {
  font-size: 13px;
  color: #95a699;
  margin-bottom: 8px;
}
.meal-stat strong {
  font-size: 24px;
  font-weight: 550;
  letter-spacing: 1px;
  color: #365d47;
}
.stat-leaf {
  position: absolute;
  right: 16px;
  bottom: -12px;
  color: #dfeade;
  opacity: 0.65;
  transform: rotate(-20deg);
}
.meal-panel {
  overflow: hidden;
}
.tabs button {
  display: flex;
  align-items: center;
  gap: 8px;
}
.meal-stat.panel {
  box-shadow: none;
}
.meal-management button {
  font-family: inherit;
}
@media (max-width: 1150px) {
  .meal-stats {
    gap: 14px;
  }
  .meal-stat {
    padding: 20px 17px;
    gap: 12px;
  }
  .meal-stat-icon {
    width: 42px;
    height: 42px;
  }
}
@media (max-width: 650px) {
  .meal-stats {
    gap: 8px;
    grid-template-columns: repeat(3, minmax(0, 1fr));
  }
  .meal-stat {
    padding: 16px 10px;
    flex-direction: column;
    align-items: start;
    gap: 10px;
  }
  .meal-stat-icon {
    width: 32px;
    height: 32px;
    border-radius: 9px;
  }
  .meal-stat-icon svg {
    width: 17px;
  }
  .meal-stat p {
    font-size: 11px;
    white-space: nowrap;
  }
  .meal-stat strong {
    font-size: 20px;
    letter-spacing: 0;
  }
  .stat-leaf {
    display: none;
  }
  .tabs {
    gap: 19px;
  }
  .tabs button {
    font-size: 12px;
    gap: 6px;
  }
  .tabs svg {
    width: 14px;
  }
}
</style>
