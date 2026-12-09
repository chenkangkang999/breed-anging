<template>
  <div class="calendar-heading">
    <div>
      <h3>一周营养食谱</h3>
      <p>荤素相宜，三餐有序；点击餐食可调整安排。</p>
    </div>
    <span class="calendar-label"
      ><CalendarDays :size="14" />每周循环菜单</span
    >
  </div>
  <div class="calendar-scroll">
    <div class="meal-calendar">
      <div class="calendar-corner">
        <UtensilsCrossed :size="18" /><span>餐次 / 星期</span>
      </div>
      <div
        v-for="day in days"
        :key="day"
        class="day-heading"
        :class="{ 'is-today': day === today }"
      >
        <strong>{{ day }}</strong
        ><small v-if="day === today">今天</small
        ><span v-else>均衡膳食</span>
      </div>
      <template v-for="type in mealTypes" :key="type.id">
        <div class="meal-time" :class="type.class">
          <component :is="type.icon" :size="26" /><strong>{{
            type.name
          }}</strong
          ><small>{{ type.time }}</small>
        </div>
        <div
          v-for="(day, index) in days"
          :key="`${day}-${type.id}`"
          v-reveal="(index % 4) * 30"
          class="meal-slot"
          :class="{ 'today-slot': day === today }"
        >
          <div v-if="!calendarMeals(day, type.id).length" class="slot-empty">
            <span>尚未安排</span
            ><button
              v-if="isAdmin"
              @click="emit('add', day, type.id)"
            >
              <Plus :size="14" />添加餐食
            </button>
          </div>
          <button
            v-for="meal in calendarMeals(day, type.id)"
            :key="meal.id"
            class="meal-chip"
            :class="{ editable: isAdmin }"
            :disabled="!isAdmin"
            :aria-label="`${day}${type.name}：${foodName(meal)}，${meal.taste || '清淡'}`"
            @click="emit('edit', meal)"
          >
            <span class="food-dot"></span
            ><span class="meal-chip-text"
              ><strong>{{ foodName(meal) }}</strong
              ><small
                >{{ meal.taste || "清淡"
                }}<span v-if="Number(foodById(meal.foodId)?.isHalal) === 1">
                  · 清真</span
                ></small
              ></span
            >
          </button>
          <button
            v-if="isAdmin && calendarMeals(day, type.id).length"
            class="slot-add"
            :aria-label="`为${day}${type.name}添加食品`"
            @click="emit('add', day, type.id)"
          >
            <Plus :size="14" />加一道
          </button>
        </div>
      </template>
    </div>
  </div>
  <div v-reveal class="nutrition-note">
    <Leaf :size="17" /><span
      >食谱按周循环展示，特殊饮食需求请在「饮食偏好」中为客户单独记录。</span
    >
  </div>
</template>

<script setup>
/**
 * 膳食日历：一周七天的三餐安排（点击餐食编辑，点击空位添加）。
 * 通过 props 接收数据，通过 emit 把「新增 / 编辑」动作交给父组件处理。
 */
import { CalendarDays, Leaf, Plus, UtensilsCrossed } from "lucide-vue-next";
import vReveal from "../revealOnScroll.js";

const props = defineProps({
  days: { type: Array, required: true },
  mealTypes: { type: Array, required: true },
  today: { type: String, required: true },
  meals: { type: Array, default: () => [] },
  foods: { type: Array, default: () => [] },
  isAdmin: Boolean,
});
const emit = defineEmits(["add", "edit"]);

/** 食品 id -> 食品记录（用于名称与清真标识）。 */
const foodById = (id) => props.foods.find((f) => Number(f.id) === Number(id));
const foodName = (row) => foodById(row.foodId)?.foodName || "食品已移除";
/** 按星期与餐次过滤膳食安排。 */
const calendarMeals = (day, type) =>
  props.meals.filter((m) => m.weekDay === day && Number(m.mealType) === type);
</script>

<style scoped>
.calendar-heading {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 25px 25px 22px;
  gap: 15px;
}
.calendar-heading h3 {
  font-size: 17px;
  font-weight: 550;
  color: #385e49;
}
.calendar-heading p {
  color: #9aab9f;
  font-size: 13px;
  line-height: 1.8;
  margin-top: 8px;
}
.calendar-label {
  display: inline-flex;
  gap: 7px;
  align-items: center;
  color: #83a18d;
  font-size: 12px;
  white-space: nowrap;
  border: 1px solid #e0eade;
  padding: 8px 11px;
  border-radius: 7px;
  background: #f8fbf7;
}
.calendar-scroll {
  overflow-x: auto;
  padding: 0 24px;
}
.meal-calendar {
  display: grid;
  grid-template-columns: 100px repeat(7, minmax(123px, 1fr));
  min-width: 961px;
  border: 1px solid #e5ece4;
  border-radius: 9px;
  overflow: hidden;
}
.calendar-corner,
.day-heading {
  min-height: 69px;
  background: #f7faf6;
  border-right: 1px solid #e5ece4;
  border-bottom: 1px solid #e5ece4;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 7px;
}
.calendar-corner {
  font-size: 12px;
  color: #a0b09e;
  gap: 7px;
}
.day-heading:last-of-type {
  border-right: 0;
}
.day-heading strong {
  font-size: 14px;
  font-weight: 550;
  color: #718b75;
}
.day-heading span {
  font-size: 11px;
  color: #aebba9;
  letter-spacing: 1px;
}
.day-heading small {
  font-size: 11px;
  color: #4e906b;
  background: #e5f0e5;
  border-radius: 10px;
  padding: 2px 9px;
}
.day-heading.is-today {
  background: #edf5eb;
}
.day-heading.is-today strong {
  color: #3e8056;
}
.meal-time {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 9px;
  flex-direction: column;
  border-right: 1px solid #e5ece4;
  border-bottom: 1px solid #e5ece4;
  min-height: 184px;
  background: #fbfcf8;
  color: #b4a15e;
}
.meal-time strong {
  font-size: 14px;
  font-weight: 550;
  color: #8c8e69;
}
.meal-time small {
  font-size: 10px;
  color: #adbaa8;
  letter-spacing: 0.2px;
}
.meal-time.lunch {
  background: #fcfbf6;
  color: #bc9a58;
}
.meal-time.lunch strong {
  color: #a18e63;
}
.meal-time.dinner {
  background: #f9fafc;
  color: #8da0b5;
}
.meal-time.dinner strong {
  color: #8496a8;
}
.meal-slot {
  padding: 13px 9px 10px;
  border-right: 1px solid #e5ece4;
  border-bottom: 1px solid #e5ece4;
  min-height: 184px;
  display: flex;
  flex-direction: column;
  align-items: stretch;
  gap: 7px;
  background: white;
}
.meal-slot:nth-child(8n) {
  border-right: 0;
}
.meal-time.dinner,
.meal-time.dinner ~ .meal-slot {
  border-bottom: 0;
}
.today-slot {
  background: #fcfefb;
}
.meal-chip {
  display: flex;
  gap: 7px;
  align-items: start;
  text-align: left;
  padding: 7px 5px;
  border-radius: 6px;
  width: 100%;
  cursor: default;
  min-width: 0;
}
.meal-chip:disabled {
  opacity: 1;
  color: inherit;
}
.meal-chip.editable {
  cursor: pointer;
}
.meal-chip.editable:hover {
  background: #edf5eb;
}
.food-dot {
  width: 4px;
  height: 4px;
  border-radius: 2px;
  background: #94b28c;
  margin-top: 8px;
  flex-shrink: 0;
}
.meal-chip-text {
  min-width: 0;
}
.meal-chip-text strong {
  display: block;
  font-size: 13px;
  font-weight: 500;
  color: #55735c;
  line-height: 1.65;
  white-space: normal;
  overflow-wrap: anywhere;
}
.meal-chip-text small {
  font-size: 10px;
  color: #a4b2a1;
  display: block;
  margin-top: 3px;
  line-height: 1.6;
}
.slot-add {
  font-size: 12px;
  color: #9bb093;
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 4px;
  padding: 5px 2px;
  border-radius: 5px;
  margin-top: auto;
}
.slot-add:hover {
  color: #4e845d;
  background: #f2f7ee;
}
.slot-empty {
  flex: 1;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 12px;
  color: #bdc7b9;
  font-size: 12px;
}
.slot-empty button {
  display: flex;
  align-items: center;
  gap: 4px;
  color: #91aa87;
  font-size: 12px;
  padding: 7px 8px;
  border: 1px dashed #dbe6d5;
  border-radius: 5px;
}
.slot-empty button:hover {
  background: #f0f7ed;
}
.nutrition-note {
  display: flex;
  align-items: center;
  gap: 9px;
  padding: 18px 25px 23px;
  color: #a1b49b;
  font-size: 12px;
  line-height: 1.8;
}
@media (max-width: 1150px) {
  .meal-calendar {
    grid-template-columns: 84px repeat(7, minmax(118px, 1fr));
    min-width: 910px;
  }
}
@media (max-width: 650px) {
  .calendar-heading {
    padding: 22px 17px 18px;
    align-items: start;
    flex-direction: column;
    gap: 13px;
  }
  .calendar-heading h3 {
    font-size: 16px;
  }
  .calendar-heading p {
    font-size: 12px;
  }
  .calendar-label {
    font-size: 11px;
  }
  .calendar-scroll {
    padding: 0 16px;
  }
  .nutrition-note {
    padding: 16px 17px 20px;
    font-size: 11px;
    align-items: start;
  }
  .nutrition-note svg {
    margin-top: 2px;
  }
}
</style>
