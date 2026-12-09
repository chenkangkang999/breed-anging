/**
 * 导航逻辑：模块 / 页签切换与筛选条件重置。
 * 切换模块后自动回到页面顶部。
 */
import { watch } from "vue";
import {
  section,
  tab,
  query,
  statusFilter,
  page,
  caregiverFilter,
  customerFilter,
  notificationOpen,
  visibleNav,
  tabsFor,
  visibleTabs,
} from "./useAppState";

/** 切换主模块（可指定初始页签），并重置全部筛选条件。 */
export function go(id, target) {
  if (!visibleNav.value.some((n) => n.id === id)) return;
  const available = tabsFor(id);
  section.value = id;
  tab.value = available.some(([key]) => key === target)
    ? target
    : available[0]?.[0] || id;
  query.value = "";
  statusFilter.value = "";
  page.value = 1;
  caregiverFilter.value = "";
  customerFilter.value = "";
  notificationOpen.value = false;
}

/** 切换模块内页签，并重置筛选条件。 */
export function changeTab(id) {
  if (!visibleTabs.value.some(([key]) => key === id)) return;
  tab.value = id;
  query.value = "";
  statusFilter.value = "";
  page.value = 1;
  caregiverFilter.value = "";
  customerFilter.value = "";
}

// 切换模块后滚动回顶部（flush: post 保证在 DOM 更新后执行）。
watch(
  section,
  () => {
    window.scrollTo({ top: 0, behavior: "instant" });
  },
  { flush: "post" },
);

/** 取回导航操作。 */
export function useNavigation() {
  return { go, changeTab };
}
