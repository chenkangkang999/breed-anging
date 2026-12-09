/**
 * 全局共享的应用状态（组合式函数单例）。
 *
 * 设计说明：本项目是单页应用，且所有界面共享同一份业务数据，
 * 因此把「会话 / 业务数据 / 导航与筛选状态」集中在这里，借助 ES
 * 模块的单例特性全局共享——任何组件 import 后拿到的都是同一个
 * ref，避免了多层级 props 传参。
 */
import { computed, ref } from "vue";
import { navigation, tabs, tables } from "../config";

/** 与后端 /api/state 返回结构一一对应的空状态。 */
export const emptyState = () => ({
  customers: [],
  beds: [],
  bedHistory: [],
  careItems: [],
  careLevels: [],
  services: [],
  outings: [],
  checkouts: [],
  meals: [],
  foods: [],
  preferences: [],
  users: [],
  todayCareRecordCount: 0,
});

/** 当前登录用户（null 表示未登录）。 */
export const user = ref(null);
/** 业务数据快照。 */
export const state = ref(emptyState());

/** 当前主模块。 */
export const section = ref("dashboard");
/** 当前模块内的页签。 */
export const tab = ref("customers");

/** 列表筛选条件（关键字 / 状态 / 页码 / 楼层 / 管家 / 客户）。 */
export const query = ref("");
export const statusFilter = ref("");
export const page = ref(1);
export const floor = ref("1");
export const caregiverFilter = ref("");
export const customerFilter = ref("");

/** 全局 UI 状态：整页加载 / 通知浮层 / 弹窗描述。 */
export const loading = ref(false);
export const notificationOpen = ref(false);
export const modal = ref(null);

/** 是否管理员（决定导航与操作按钮的可见性）。 */
export const isAdmin = computed(() => user.value?.role === "ADMIN");
/** 当前模块在导航中的配置项。 */
export const currentNav = computed(
  () => navigation.find((n) => n.id === section.value) || navigation[0],
);
/** 按角色过滤后的可见导航。 */
export const visibleNav = computed(() =>
  navigation.filter((n) => !n.admin || isAdmin.value),
);

/** 模块内可见页签（健康管家看不到管理员专属页签）。 */
export function tabsFor(sectionId) {
  let list = tabs[sectionId] || [];
  if (!isAdmin.value) {
    if (sectionId === "customers")
      list = list.filter((t) => t[0] !== "customers");
    if (sectionId === "nursing")
      list = list.filter((t) => t[0] === "careRecords");
    if (sectionId === "steward")
      list = list.filter((t) => t[0] !== "assignments");
  }
  return list;
}

export const visibleTabs = computed(() => tabsFor(section.value));
/** 当前页签对应的表格配置（含列定义与数据来源）。 */
export const table = computed(
  () => tables[section.value === "users" ? "users" : tab.value],
);
/** 在住客户（过滤掉已退住的）。 */
export const activeCustomers = computed(() =>
  state.value.customers.filter((c) => c.status !== "退住"),
);
/** 当前是否在「护理记录」页签（该页签使用服务端分页）。 */
export const inCareRecords = computed(
  () => section.value === "nursing" && tab.value === "careRecords",
);
/** 待审批申请数（外出 + 退住）。 */
export const pendingCount = computed(
  () =>
    [...state.value.outings, ...state.value.checkouts].filter(
      (x) => Number(x.auditStatus) === 0,
    ).length,
);

/** 取回全局状态（所有引用均为模块级单例）。 */
export function useAppState() {
  return {
    emptyState,
    user,
    state,
    section,
    tab,
    query,
    statusFilter,
    page,
    floor,
    caregiverFilter,
    customerFilter,
    loading,
    notificationOpen,
    modal,
    isAdmin,
    currentNav,
    visibleNav,
    tabsFor,
    visibleTabs,
    table,
    activeCustomers,
    pendingCount,
  };
}
