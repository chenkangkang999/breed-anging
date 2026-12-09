/**
 * 膳食管理逻辑层：膳食日历（一周三餐）、食品库、客户饮食偏好的
 * 筛选 / 表单初始化 / 校验 / 保存 / 删除。Meals.vue 只负责装配视图。
 */
import { computed, nextTick, reactive, ref, watch } from "vue";
import {
  CalendarDays,
  Carrot,
  Heart,
  Moon,
  Sunrise,
  Sun,
} from "lucide-vue-next";

/** 一周七天的顺序（从周一开始）。 */
export const days = ["周一", "周二", "周三", "周四", "周五", "周六", "周日"];
/** 早 / 午 / 晚三餐的配置。 */
export const mealTypes = [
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

/**
 * 创建膳食管理的全部状态与操作。
 * @param {object} props 组件 props（state / isAdmin）
 * @param {Function} emit 组件 emit（refresh / message）
 */
export function useMeals(props, emit) {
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
  /** 本周已安排的「餐次槽位」数量（最多 7×3=21）。 */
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

  /** 打开新增 / 编辑弹窗，并按类型初始化表单。 */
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

  return {
    tab,
    query,
    foodType,
    page,
    pageSize,
    busy,
    error,
    modal,
    confirmDelete,
    form,
    meals,
    foods,
    customers,
    preferences,
    types,
    today,
    foodById,
    customerById,
    foodName,
    customerName,
    customerBed,
    calendarMeals,
    arrangedSlots,
    weekStats,
    filteredFoods,
    filteredPreferences,
    rows,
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
    imageError,
  };
}
