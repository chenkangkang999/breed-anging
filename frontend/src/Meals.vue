<script setup>
/**
 * 膳食管理：膳食日历（一周三餐）、食品库、客户饮食偏好三大模块的增删改查与筛选分页。
 */
import { computed, nextTick, reactive, ref, watch } from "vue";
import {
  CalendarDays,
  Carrot,
  Check,
  Heart,
  Leaf,
  Moon,
  Plus,
  Search,
  Sunrise,
  Sun,
  Trash2,
  UtensilsCrossed,
  X,
} from "lucide-vue-next";
import vReveal from "./revealOnScroll.js";
import vDialogFocus from "./dialogFocus.js";

const props = defineProps({
  state: { type: Object, default: () => ({}) },
  isAdmin: Boolean,
});
const emit = defineEmits(["refresh", "message"]);
const tab = ref("calendar");
const query = ref("");
const foodType = ref("");
const page = ref(1);
const pageSize = 8;
const busy = ref(false);
const error = ref("");
const modal = ref(null);
const confirmDelete = ref(null);
const form = reactive({});
/** 一周七天的顺序（从周一开始）。 */
const days = ["周一", "周二", "周三", "周四", "周五", "周六", "周日"];
/** 早 / 午 / 晚三餐的配置。 */
const mealTypes = [
  {
    id: 1,
    name: "早餐",
    time: "07:00 — 08:30",
    icon: Sunrise,
    class: "breakfast",
  },
  { id: 2, name: "午餐", time: "11:30 — 13:00", icon: Sun, class: "lunch" },
  { id: 3, name: "晚餐", time: "17:00 — 18:30", icon: Moon, class: "dinner" },
];
/** 各业务数据取自父组件传入的 state。 */
const meals = computed(() => props.state.meals || []);
const foods = computed(() => props.state.foods || []);
const customers = computed(() => props.state.customers || []);
const preferences = computed(() => props.state.preferences || []);
/** 食品类型去重后的下拉选项。 */
const types = computed(() => [
  ...new Set(foods.value.map((f) => f.foodType).filter(Boolean)),
]);
/** 今天是星期几（用于日历高亮）。 */
const today = days[(new Date().getDay() + 6) % 7];
const foodById = (id) => foods.value.find((f) => Number(f.id) === Number(id));
const customerById = (id) =>
  customers.value.find((c) => Number(c.id) === Number(id));
const foodName = (row) => foodById(row.foodId)?.foodName || "食品已移除";
const customerName = (id) => customerById(id)?.customerName || "客户已移除";
const customerBed = (id) =>
  customerById(id)?.roomNo ? `${customerById(id).roomNo} 房间` : "暂无房间";
/** 按星期与餐次过滤膳食安排。 */
const calendarMeals = (day, type) =>
  meals.value.filter((m) => m.weekDay === day && Number(m.mealType) === type);
/** 本周已安排的"餐次槽位"数量（最多 7×3=21）。 */
const arrangedSlots = computed(
  () => new Set(meals.value.map((m) => `${m.weekDay}-${m.mealType}`)).size,
);
/** 顶部统计卡片数据。 */
const weekStats = computed(() => [
  { value: foods.value.length, label: "食品种类", icon: Carrot },
  {
    value: `${arrangedSlots.value} / 21`,
    label: "本周已安排餐次",
    icon: CalendarDays,
  },
  { value: preferences.value.length, label: "专属饮食档案", icon: Heart },
]);
/** 按关键词与类型筛选食品库。 */
const filteredFoods = computed(() =>
  foods.value.filter(
    (f) =>
      (!query.value ||
        `${f.foodName || ""} ${f.foodType || ""}`
          .toLowerCase()
          .includes(query.value.trim().toLowerCase())) &&
      (!foodType.value || f.foodType === foodType.value),
  ),
);
/** 按关键词筛选客户饮食档案。 */
const filteredPreferences = computed(() =>
  preferences.value.filter((p) =>
    `${customerName(p.customerId)} ${p.preferences || ""} ${p.attention || ""}`
      .toLowerCase()
      .includes(query.value.trim().toLowerCase()),
  ),
);
/** 当前页签对应的数据行。 */
const rows = computed(() =>
  tab.value === "foods" ? filteredFoods.value : filteredPreferences.value,
);
const pageCount = computed(() =>
  Math.max(1, Math.ceil(rows.value.length / pageSize)),
);
/** 当前页展示的行（前端分页）。 */
const shownRows = computed(() =>
  rows.value.slice((page.value - 1) * pageSize, page.value * pageSize),
);
/** 弹窗标题：新增 / 编辑 + 业务名称。 */
const modalTitle = computed(() => {
  const name =
    { meal: "膳食安排", food: "食品", preference: "饮食档案" }[
      modal.value?.type
    ] || "";
  return `${modal.value?.id ? "编辑" : "新增"}${name}`;
});
watch([tab, query, foodType], () => {
  page.value = 1;
});
watch(pageCount, (value) => {
  if (page.value > value) page.value = value;
});

/** 统一封装后端请求：自动携带 token，失败时抛出错误信息。 */
async function api(path, method, body) {
  const response = await fetch(`/api${path}`, {
    method,
    headers: {
      "Content-Type": "application/json",
      Authorization: `Bearer ${sessionStorage.getItem("eldercare-token") || ""}`,
    },
    ...(body ? { body: JSON.stringify(body) } : {}),
  });
  const result = await response.json().catch(() => ({}));
  if (!response.ok) throw new Error(result.message || "操作未完成，请稍后重试");
  return result;
}
/** 打开新增/编辑弹窗，并按类型初始化表单。 */
function open(type, row = null, day = today, mealType = 1) {
  if (!props.isAdmin) return;
  error.value = "";
  for (const key of Object.keys(form)) delete form[key];
  if (type === "meal")
    Object.assign(
      form,
      { weekDay: day, mealType, foodId: "", taste: "清淡" },
      row || {},
    );
  if (type === "food")
    Object.assign(
      form,
      { foodName: "", foodType: "主食", price: 0, isHalal: 0, foodImg: "" },
      row || {},
    );
  if (type === "preference")
    Object.assign(
      form,
      { customerId: "", preferences: "", attention: "", remark: "" },
      row || {},
    );
  modal.value = { type, id: row?.id };
}
/** 关闭主弹窗（请求进行中不允许关闭）。 */
function close() {
  if (!busy.value) {
    modal.value = null;
    error.value = "";
  }
}
/** 关闭删除确认弹窗。 */
function closeDelete() {
  if (!busy.value) {
    confirmDelete.value = null;
    error.value = "";
  }
}
/** 打开删除确认弹窗。 */
function remove(type, row) {
  if (!props.isAdmin) return;
  const name =
    type === "meal"
      ? `${row.weekDay}${mealTypes.find((t) => t.id === Number(row.mealType))?.name || ""} · ${foodName(row)}`
      : type === "food"
        ? row.foodName
        : `${customerName(row.customerId)}的饮食档案`;
  confirmDelete.value = { type, row, name };
  error.value = "";
}
/** 业务类型到后端资源路径的映射。 */
const endpoint = (type) =>
  ({ meal: "/meals", food: "/foods", preference: "/preferences" })[type];
/** 保存表单：前端校验后调用新增或修改接口。 */
async function save() {
  if (busy.value || !modal.value) return;
  if (error.value) {
    error.value = "";
    await nextTick();
  }
  const { type, id } = modal.value;
  const payload = { ...form };
  delete payload.id;
  if (type === "meal") {
    if (!payload.foodId) {
      error.value = "请选择食品。";
      return;
    }
    payload.foodId = Number(payload.foodId);
    payload.mealType = Number(payload.mealType);
    if (
      meals.value.some(
        (m) =>
          m.id !== id &&
          m.weekDay === payload.weekDay &&
          Number(m.mealType) === payload.mealType &&
          Number(m.foodId) === payload.foodId,
      )
    ) {
      error.value = "这道食品已安排在该餐次，可编辑原安排。";
      return;
    }
  }
  if (type === "food") {
    payload.foodName = payload.foodName?.trim();
    if (!payload.foodName || !payload.foodType?.trim()) {
      error.value = "请填写食品名称和类型。";
      return;
    }
    payload.price = Number(payload.price);
    if (!Number.isFinite(payload.price) || payload.price < 0) {
      error.value = "价格必须为不小于 0 的数字。";
      return;
    }
    payload.isHalal = Number(payload.isHalal);
  }
  if (type === "preference") {
    if (!payload.customerId) {
      error.value = "请选择客户。";
      return;
    }
    payload.customerId = Number(payload.customerId);
    if (
      preferences.value.some(
        (p) => p.id !== id && Number(p.customerId) === payload.customerId,
      )
    ) {
      error.value = "该客户已有饮食档案，请在列表中编辑。";
      return;
    }
    if (!payload.preferences?.trim() && !payload.attention?.trim()) {
      error.value = "请至少填写一项饮食喜好或注意事项。";
      return;
    }
  }
  busy.value = true;
  try {
    await api(
      `${endpoint(type)}${id ? `/${id}` : ""}`,
      id ? "PUT" : "POST",
      payload,
    );
    modal.value = null;
    emit("message", id ? "修改已保存" : "添加成功", false);
    emit("refresh");
  } catch (err) {
    error.value = err.message;
  } finally {
    busy.value = false;
  }
}
/** 执行删除并刷新数据。 */
async function doDelete() {
  if (!confirmDelete.value || busy.value) return;
  busy.value = true;
  error.value = "";
  try {
    const { type, row } = confirmDelete.value;
    await api(`${endpoint(type)}/${row.id}`, "DELETE");
    if (modal.value?.id === row.id && modal.value?.type === type)
      modal.value = null;
    confirmDelete.value = null;
    emit("message", "已删除", false);
    emit("refresh");
  } catch (err) {
    error.value = err.message;
  } finally {
    busy.value = false;
  }
}
/** 切换页签并重置筛选条件。 */
function selectTab(next) {
  tab.value = next;
  query.value = "";
  foodType.value = "";
}
/** 食品图片加载失败时隐藏图片，回退为图标。 */
function imageError(event) {
  event.target.style.display = "none";
}
</script>

<template>
  <div class="meals-management">
    <div class="page-heading">
      <div>
        <h1 tabindex="-1" data-dialog-fallback>膳食管理</h1>
        <p>用心搭配每一餐，让营养与关怀相伴。</p>
      </div>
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
      <template v-if="tab === 'calendar'">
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
                <div
                  v-if="!calendarMeals(day, type.id).length"
                  class="slot-empty"
                >
                  <span>尚未安排</span
                  ><button
                    v-if="isAdmin"
                    @click="open('meal', null, day, type.id)"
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
                  @click="open('meal', meal)"
                >
                  <span class="food-dot"></span
                  ><span class="meal-chip-text"
                    ><strong>{{ foodName(meal) }}</strong
                    ><small
                      >{{ meal.taste || "清淡"
                      }}<span
                        v-if="Number(foodById(meal.foodId)?.isHalal) === 1"
                      >
                        · 清真</span
                      ></small
                    ></span
                  >
                </button>
                <button
                  v-if="isAdmin && calendarMeals(day, type.id).length"
                  class="slot-add"
                  :aria-label="`为${day}${type.name}添加食品`"
                  @click="open('meal', null, day, type.id)"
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

      <!-- 食品库 / 饮食偏好列表视图 -->
      <template v-else>
        <div class="filterbar">
          <label class="search-box"
            ><span>{{ tab === "foods" ? "食品搜索" : "客户 / 饮食搜索" }}</span>
            <div class="meal-search">
              <Search :size="16" /><input
                v-model="query"
                :placeholder="
                  tab === 'foods'
                    ? '输入食品名称或类型'
                    : '输入客户姓名、喜好或注意事项'
                "
              /></div
          ></label>
          <label v-if="tab === 'foods'"
            ><span>食品类型</span
            ><select v-model="foodType">
              <option value="">全部类型</option>
              <option v-for="type in types" :key="type">{{ type }}</option>
            </select></label
          >
          <button
            class="secondary reset-filter"
            @click="
              query = '';
              foodType = '';
            "
          >
            重置
          </button>
          <span class="filter-hint">{{
            tab === "foods"
              ? "营养搭配，健康每一餐"
              : "每一份喜好，都值得被记住"
          }}</span>
        </div>
        <div :key="tab" class="table-scroll">
          <table v-if="tab === 'foods'" class="foods-table">
            <thead>
              <tr>
                <th>食品名称</th>
                <th>类型</th>
                <th>单价</th>
                <th>清真食品</th>
                <th>已安排餐次</th>
                <th v-if="isAdmin">操作</th>
              </tr>
            </thead>
            <tbody>
              <tr
                v-for="(food, index) in shownRows"
                :key="food.id"
                v-reveal="(index % 4) * 24"
              >
                <td>
                  <div class="food-name-cell">
                    <span class="food-thumbnail"
                      ><Carrot :size="21" /><img
                        v-if="food.foodImg"
                        :src="food.foodImg"
                        :alt="food.foodName"
                        @error="imageError" /></span
                    ><strong>{{ food.foodName }}</strong>
                  </div>
                </td>
                <td>
                  <span class="badge">{{ food.foodType || "未分类" }}</span>
                </td>
                <td class="food-price">
                  ¥ {{ Number(food.price || 0).toFixed(2) }}
                </td>
                <td>
                  <span v-if="Number(food.isHalal) === 1" class="halal-label"
                    ><Leaf :size="14" />清真</span
                  ><span v-else class="muted">普通食品</span>
                </td>
                <td>
                  {{
                    meals.filter((m) => Number(m.foodId) === Number(food.id))
                      .length
                  }}
                  餐
                </td>
                <td v-if="isAdmin">
                  <div class="actions">
                    <button class="link" @click="open('food', food)">
                      编辑</button
                    ><button class="link danger" @click="remove('food', food)">
                      删除
                    </button>
                  </div>
                </td>
              </tr>
            </tbody>
          </table>
          <table v-else class="preferences-table">
            <thead>
              <tr>
                <th>客户</th>
                <th>饮食喜好</th>
                <th>注意事项</th>
                <th>备注</th>
                <th v-if="isAdmin">操作</th>
              </tr>
            </thead>
            <tbody>
              <tr
                v-for="(preference, index) in shownRows"
                :key="preference.id"
                v-reveal="(index % 4) * 24"
              >
                <td>
                  <div class="preference-customer">
                    <span class="avatar">{{
                      customerName(preference.customerId).slice(-2)
                    }}</span
                    ><span
                      ><strong>{{ customerName(preference.customerId) }}</strong
                      ><small>{{
                        customerBed(preference.customerId)
                      }}</small></span
                    >
                  </div>
                </td>
                <td class="wrap-cell">{{ preference.preferences || "—" }}</td>
                <td class="wrap-cell">
                  <span :class="{ 'attention-text': preference.attention }">{{
                    preference.attention || "—"
                  }}</span>
                </td>
                <td class="wrap-cell muted">{{ preference.remark || "—" }}</td>
                <td v-if="isAdmin">
                  <div class="actions">
                    <button
                      class="link"
                      @click="open('preference', preference)"
                    >
                      编辑</button
                    ><button
                      class="link danger"
                      @click="remove('preference', preference)"
                    >
                      删除
                    </button>
                  </div>
                </td>
              </tr>
            </tbody>
          </table>
          <div v-if="!shownRows.length" class="empty">
            <component :is="tab === 'foods' ? Carrot : Heart" :size="34" />
            <p>
              {{
                query || foodType
                  ? "没有找到匹配记录"
                  : tab === "foods"
                    ? "食品库尚无记录"
                    : "还没有客户饮食档案"
              }}
            </p>
            <span>{{
              query || foodType
                ? "试试调整搜索条件。"
                : isAdmin
                  ? "点击右上角按钮，添加第一条记录。"
                  : "请联系管理员添加。"
            }}</span>
          </div>
        </div>
        <div class="table-footer">
          <span>共 {{ rows.length }} 条记录</span>
          <div class="pagination">
            <button :disabled="page <= 1" @click="page--">上一页</button
            ><span>{{ page }} / {{ pageCount }}</span
            ><button :disabled="page >= pageCount" @click="page++">
              下一页
            </button>
          </div>
        </div>
      </template>
    </section>

    <!-- 新增/编辑弹窗 与 删除确认弹窗 -->
    <Teleport to="body">
      <Transition name="surface-dialog">
        <div
          v-if="modal"
          class="modal-backdrop motion-dialog"
          @click.self="close"
        >
          <form
            v-dialog-focus="{
              close,
              kind: modal.type,
              error: confirmDelete ? '' : error,
            }"
            class="modal meal-modal"
            @submit.prevent="save"
            role="dialog"
            aria-modal="true"
            tabindex="-1"
            :aria-label="modalTitle"
            :aria-describedby="
              error && !confirmDelete ? 'meal-dialog-error' : undefined
            "
            :aria-hidden="confirmDelete ? true : undefined"
          >
            <div class="modal-header">
              <h2>{{ modalTitle }}</h2>
              <button
                type="button"
                class="meal-close"
                aria-label="关闭"
                :disabled="busy"
                @click="close"
              >
                <X :size="21" />
              </button>
            </div>
            <div class="modal-content">
              <div
                v-if="error && !confirmDelete"
                id="meal-dialog-error"
                class="modal-error"
                role="alert"
                tabindex="-1"
                data-dialog-error
              >
                {{ error }}
              </div>
              <template v-if="modal.type === 'meal'">
                <p class="form-help">
                  每个餐次可安排多道食品；食品名称与价格在食品库中统一维护。
                </p>
                <div class="form-grid">
                  <label class="field"
                    ><span>星期 <b>*</b></span
                    ><select v-model="form.weekDay" required>
                      <option v-for="day in days" :key="day">{{ day }}</option>
                    </select></label
                  >
                  <label class="field"
                    ><span>餐次 <b>*</b></span
                    ><select v-model="form.mealType" required>
                      <option
                        v-for="type in mealTypes"
                        :key="type.id"
                        :value="type.id"
                      >
                        {{ type.name }}
                      </option>
                    </select></label
                  >
                  <label class="field full"
                    ><span>食品 <b>*</b></span
                    ><select v-model="form.foodId" required>
                      <option disabled value="">请选择食品</option>
                      <option
                        v-for="food in foods"
                        :key="food.id"
                        :value="food.id"
                      >
                        {{ food.foodName }} · {{ food.foodType }} · ¥{{
                          Number(food.price || 0).toFixed(2)
                        }}
                      </option></select
                    ><small v-if="!foods.length" class="no-foods"
                      >食品库为空，请先在「食品库」中添加食品。</small
                    ></label
                  >
                  <label class="field full"
                    ><span>口味</span
                    ><input
                      v-model="form.taste"
                      maxlength="30"
                      list="meal-tastes"
                      placeholder="如：少盐、少糖、清淡"
                    /><datalist id="meal-tastes">
                      <option>清淡</option>
                      <option>少盐</option>
                      <option>少糖</option>
                      <option>多糖</option>
                      <option>多盐</option>
                    </datalist></label
                  >
                </div>
                <div
                  v-if="form.foodId && foodById(form.foodId)"
                  class="meal-selection-preview"
                >
                  <span><UtensilsCrossed :size="21" /></span>
                  <div>
                    <strong>{{ foodById(form.foodId).foodName }}</strong
                    ><small
                      >{{ form.weekDay }} ·
                      {{
                        mealTypes.find((t) => t.id === Number(form.mealType))
                          ?.name
                      }}
                      · {{ form.taste || "清淡" }}</small
                    >
                  </div>
                  <Leaf
                    v-if="Number(foodById(form.foodId).isHalal) === 1"
                    :size="18"
                  />
                </div>
              </template>
              <template v-else-if="modal.type === 'food'">
                <div class="form-grid">
                  <label class="field full"
                    ><span>食品名称 <b>*</b></span
                    ><input
                      v-model="form.foodName"
                      required
                      maxlength="30"
                      placeholder="如：山药小米粥"
                  /></label>
                  <label class="field"
                    ><span>食品类型 <b>*</b></span
                    ><input
                      v-model="form.foodType"
                      required
                      maxlength="30"
                      list="food-categories"
                      placeholder="如：主食、荤菜、素菜"
                    /><datalist id="food-categories">
                      <option>主食</option>
                      <option>荤菜</option>
                      <option>素菜</option>
                      <option>汤羹</option>
                      <option>水果</option>
                      <option>饮品</option>
                      <option>点心</option>
                    </datalist></label
                  >
                  <label class="field"
                    ><span>单价（元） <b>*</b></span
                    ><input
                      v-model="form.price"
                      required
                      type="number"
                      min="0"
                      max="99999"
                      step="0.01"
                      inputmode="decimal"
                  /></label>
                  <label class="field full"
                    ><span>清真食品</span
                    ><select v-model="form.isHalal">
                      <option :value="0">否 · 普通食品</option>
                      <option :value="1">是 · 清真食品</option>
                    </select></label
                  >
                  <label class="field full"
                    ><span>食品图片地址（选填）</span
                    ><input
                      v-model="form.foodImg"
                      maxlength="500"
                      placeholder="https://… 或项目中的图片路径"
                    /><small class="field-caption"
                      >留空时显示食品图标。</small
                    ></label
                  >
                </div>
              </template>
              <template v-else>
                <p class="form-help">
                  记录客户的饮食喜好、过敏和忌口信息，便于制定更贴心的餐食安排。
                </p>
                <div class="form-grid">
                  <label class="field full"
                    ><span>客户 <b>*</b></span
                    ><select
                      v-model="form.customerId"
                      required
                      :disabled="!!modal.id"
                    >
                      <option disabled value="">请选择客户</option>
                      <option
                        v-for="customer in customers"
                        :key="customer.id"
                        :value="customer.id"
                      >
                        {{ customer.customerName
                        }}{{
                          customer.roomNo ? ` · ${customer.roomNo} 房间` : ""
                        }}
                      </option>
                    </select></label
                  >
                  <label class="field full"
                    ><span>饮食喜好</span
                    ><textarea
                      v-model="form.preferences"
                      maxlength="255"
                      placeholder="如：喜欢软食、清蒸鱼，偏好清淡口味"
                    />
                  </label>
                  <label class="field full"
                    ><span>注意事项</span
                    ><textarea
                      v-model="form.attention"
                      maxlength="255"
                      placeholder="如：花生过敏、低盐少糖、不宜食用过硬食物"
                    />
                  </label>
                  <label class="field full"
                    ><span>备注</span
                    ><input
                      v-model="form.remark"
                      maxlength="255"
                      placeholder="补充说明（选填）"
                  /></label>
                </div>
              </template>
            </div>
            <div class="modal-footer meal-modal-footer">
              <button
                v-if="modal.type === 'meal' && modal.id"
                type="button"
                class="delete-schedule"
                :disabled="busy"
                @click="remove('meal', form)"
              >
                <Trash2 :size="16" />删除安排</button
              ><button
                type="button"
                class="secondary"
                :disabled="busy"
                @click="close"
              >
                取消</button
              ><button
                class="primary"
                type="submit"
                :disabled="busy || (modal.type === 'meal' && !foods.length)"
              >
                <Check :size="16" />{{ busy ? "正在保存…" : "确认保存" }}
              </button>
            </div>
          </form>
        </div>
      </Transition>
      <Transition name="surface-dialog">
        <div
          v-if="confirmDelete"
          class="modal-backdrop motion-dialog delete-overlay"
          @click.self="closeDelete"
        >
          <div
            v-dialog-focus="{ close: closeDelete, error }"
            class="modal delete-modal"
            role="alertdialog"
            aria-modal="true"
            tabindex="-1"
            aria-label="确认删除"
            :aria-describedby="
              error
                ? 'meal-delete-error meal-delete-question'
                : 'meal-delete-question'
            "
          >
            <div class="modal-header">
              <h2>确认删除</h2>
              <button
                class="meal-close"
                aria-label="关闭"
                :disabled="busy"
                @click="closeDelete"
              >
                <X :size="21" />
              </button>
            </div>
            <div class="modal-content">
              <div
                v-if="error"
                id="meal-delete-error"
                class="modal-error"
                role="alert"
                tabindex="-1"
                data-dialog-error
              >
                {{ error }}
              </div>
              <p id="meal-delete-question" class="delete-question">
                确定删除「{{ confirmDelete.name }}」吗？
              </p>
              <p class="delete-description">
                {{
                  confirmDelete.type === "food"
                    ? "已在食谱中使用的食品不可直接删除，请先移除相关膳食安排。"
                    : "删除后将无法恢复，请确认后继续。"
                }}
              </p>
            </div>
            <div class="modal-footer">
              <button
                class="secondary"
                data-dialog-initial
                :disabled="busy"
                @click="closeDelete"
              >
                取消</button
              ><button
                class="danger-primary"
                :disabled="busy"
                @click="doDelete"
              >
                {{ busy ? "正在删除…" : "确认删除" }}
              </button>
            </div>
          </div>
        </div>
      </Transition>
    </Teleport>
  </div>
</template>

<style scoped>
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
.meal-search {
  position: relative;
}
.meal-search svg {
  position: absolute;
  left: 11px;
  top: 12px;
  color: #a0b29e;
}
.meal-search input {
  padding-left: 35px;
}
.reset-filter {
  font-size: 13px;
}
.filter-hint {
  font-size: 12px;
  color: #adbaab;
  margin-left: auto;
  padding-bottom: 10px;
}
.food-name-cell {
  display: flex;
  align-items: center;
  gap: 12px;
}
.food-name-cell strong {
  font-size: 14px;
  font-weight: 500;
  color: #50745a;
}
.food-thumbnail {
  position: relative;
  display: grid;
  place-items: center;
  width: 39px;
  height: 39px;
  border-radius: 9px;
  background: #f2f4e8;
  color: #a9b880;
  overflow: hidden;
}
.food-thumbnail img {
  position: absolute;
  inset: 0;
  width: 100%;
  height: 100%;
  object-fit: cover;
  background: #f2f4e8;
}
.food-price {
  font-variant-numeric: tabular-nums;
  color: #5b7e61;
  font-weight: 500;
}
.halal-label {
  display: flex;
  align-items: center;
  gap: 5px;
  color: #89a46e;
  font-size: 12px;
}
.preference-customer {
  display: flex;
  align-items: center;
  gap: 10px;
}
.preference-customer .avatar {
  margin: 0;
  flex-shrink: 0;
  background: #eaf2e7;
  font-size: 12px;
}
.preference-customer strong {
  display: block;
  font-size: 14px;
  font-weight: 500;
  color: #52735c;
}
.preference-customer small {
  display: block;
  font-size: 11px;
  color: #a7b5a4;
  margin-top: 5px;
}
.wrap-cell {
  white-space: normal;
  min-width: 145px;
  max-width: 260px;
  line-height: 1.8;
}
.attention-text {
  color: #b59866;
}
.pagination {
  gap: 12px;
}
.pagination button {
  padding: 3px 9px;
  height: 30px;
}
.empty span {
  font-size: 12px;
  display: block;
}
.meal-modal {
  width: 590px;
}
.meal-close {
  display: flex;
  color: #a0ada2;
  padding: 5px;
  border-radius: 6px;
}
.meal-close:hover {
  background: #f1f5ef;
  color: #517c59;
}
.field b {
  font-size: 12px;
  color: #bd8b77;
  font-weight: 400;
}
.field-caption,
.no-foods {
  display: block;
  font-size: 11px;
  color: #a5b09d;
  margin-top: 9px;
  line-height: 1.7;
}
.no-foods {
  color: #b88c60;
}
.meal-selection-preview {
  display: flex;
  align-items: center;
  gap: 13px;
  background: #f1f6ed;
  border: 1px solid #e4edde;
  border-radius: 10px;
  padding: 16px 18px;
  margin-top: 23px;
  color: #84a06c;
}
.meal-selection-preview > span {
  width: 37px;
  height: 37px;
  display: grid;
  place-items: center;
  border-radius: 9px;
  background: #e5eedb;
}
.meal-selection-preview strong {
  display: block;
  font-size: 14px;
  font-weight: 550;
  color: #6d8860;
}
.meal-selection-preview small {
  display: block;
  margin-top: 6px;
  font-size: 12px;
  color: #9eaf92;
}
.meal-selection-preview > svg {
  margin-left: auto;
}
.meal-modal-footer {
  align-items: center;
}
.delete-schedule {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 13px;
  color: #c17b6c;
  margin-right: auto;
  padding: 8px 0;
}
.delete-schedule:hover {
  color: #aa5c4b;
}
.delete-overlay {
  z-index: 110;
}
.delete-modal {
  width: 470px;
}
.delete-question {
  font-size: 15px;
  line-height: 1.9;
  color: #5b7862;
  overflow-wrap: anywhere;
}
.delete-description {
  font-size: 13px;
  color: #a2b09f;
  line-height: 1.9;
  margin-top: 10px;
}
.danger-primary {
  background: #bc7465;
  color: white;
  padding: 11px 20px;
  border-radius: 8px;
}
.danger-primary:hover {
  background: #a86456;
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
  .filter-hint {
    display: none;
  }
  .meal-calendar {
    grid-template-columns: 84px repeat(7, minmax(118px, 1fr));
    min-width: 910px;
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
  .meal-modal-footer {
    flex-wrap: wrap;
    gap: 9px;
  }
  .delete-schedule {
    font-size: 12px;
  }
  .modal-footer .primary,
  .modal-footer .secondary {
    font-size: 13px;
    padding: 10px 13px;
  }
  .meal-modal {
    width: 100%;
  }
}
</style>
