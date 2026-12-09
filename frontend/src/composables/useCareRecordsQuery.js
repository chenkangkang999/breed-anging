/**
 * 护理记录查询：服务端分页（防抖 + 请求取消，避免快速输入时堆积请求），
 * 支持按关键词 / 客户筛选与导出全部匹配记录。
 */
import { ref, watch } from "vue";
import { api, stateVersion } from "./useApi";
import { user, query, customerFilter, page, inCareRecords } from "./useAppState";

/** 每页条数（列表分页统一使用，useTableList 亦从此处取用）。 */
export const PAGE_SIZE = 8;

/** 护理记录（服务端分页）的查询结果。 */
export const careRecords = ref({ rows: [], total: 0 });
export const careRecordsLoading = ref(false);
export const careRecordsError = ref("");

let careRecordsController; // 用于取消进行中的请求
let careRecordsTimer; // 防抖定时器

// 进入护理记录页 / 查询条件变化 / 数据刷新时，防抖重新加载。
watch(
  [
    stateVersion,
    inCareRecords,
    query,
    customerFilter,
    page,
    () => user.value?.id,
  ],
  () => {
    cancelCareRecords();
    if (!inCareRecords.value || !user.value) {
      careRecords.value = { rows: [], total: 0 };
      careRecordsLoading.value = false;
      careRecordsError.value = "";
      return;
    }
    careRecordsLoading.value = true;
    careRecordsError.value = "";
    careRecordsTimer = window.setTimeout(loadCareRecords, 180);
  },
);

/** 构造护理记录查询路径（支持导出全部）。 */
export function careRecordsPath(exportAll = false) {
  const params = new URLSearchParams({
    page: String(page.value),
    size: String(PAGE_SIZE),
  });
  if (query.value.trim()) params.set("q", query.value.trim());
  if (customerFilter.value)
    params.set("customerId", String(customerFilter.value));
  if (exportAll) params.set("export", "true");
  return `/care-records?${params}`;
}

/** 取消进行中的护理记录请求。 */
export function cancelCareRecords() {
  clearTimeout(careRecordsTimer);
  careRecordsController?.abort();
  careRecordsController = null;
}

/** 加载护理记录（带防抖与请求取消）。 */
export async function loadCareRecords() {
  cancelCareRecords();
  if (!inCareRecords.value || !user.value) return;
  const controller = new AbortController();
  careRecordsController = controller;
  careRecordsLoading.value = true;
  careRecordsError.value = "";
  try {
    const result = await api(
      careRecordsPath(),
      "GET",
      undefined,
      controller.signal,
    );
    if (controller === careRecordsController) careRecords.value = result;
  } catch (error) {
    if (controller === careRecordsController)
      careRecordsError.value = error.message || "护理记录加载失败，请重试";
  } finally {
    if (controller === careRecordsController) careRecordsLoading.value = false;
  }
}
