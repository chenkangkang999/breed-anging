/**
 * 列表与护理记录：
 * 1. 通用列表的筛选 / 分页 / CSV 导出；
 * 2. 护理记录的服务端分页查询（防抖 + 请求取消，避免快速输入时堆积请求）；
 * 3. 床位平面图的数据准备（楼层、房间分组）。
 */
import { computed, ref, watch } from "vue";
import { api, message, stateVersion } from "./useApi";
import {
  user,
  state,
  section,
  tab,
  query,
  statusFilter,
  caregiverFilter,
  customerFilter,
  page,
  floor,
  loading,
  table,
  isAdmin,
} from "./useAppState";
import { value, badgeKeys, today } from "./useLookup";
import { open } from "./useModal";

/** 每页条数。 */
export const PAGE_SIZE = 8;

/** 护理记录（服务端分页）的查询结果。 */
export const careRecords = ref({ rows: [], total: 0 });
export const careRecordsLoading = ref(false);
export const careRecordsError = ref("");
export const exporting = ref(false);
/** 当前是否在「护理记录」页签。 */
export const inCareRecords = computed(
  () => section.value === "nursing" && tab.value === "careRecords",
);

let careRecordsController; // 用于取消进行中的请求
let careRecordsTimer; // 防抖定时器

/** 当前列表的数据行：按关键字、状态、管家、客户做前端过滤。 */
export const rows = computed(() => {
  if (!table.value) return [];
  let list = [...(state.value[table.value.state] || [])].reverse();
  if (["customerCare", "assignments", "daily"].includes(tab.value))
    list = list.filter((c) => c.status !== "退住");
  if (query.value.trim()) {
    const q = query.value.trim().toLowerCase();
    list = list.filter((r) =>
      table.value.columns.some(([key]) =>
        String(value(r, key)).toLowerCase().includes(q),
      ),
    );
  }
  if (statusFilter.value) {
    const key = table.value.columns.find(([k]) => badgeKeys.includes(k))?.[0];
    list = list.filter((r) => String(value(r, key)) === statusFilter.value);
  }
  if (caregiverFilter.value === "unassigned")
    list = list.filter((c) => !c.userId);
  else if (caregiverFilter.value)
    list = list.filter(
      (c) => Number(c.userId) === Number(caregiverFilter.value),
    );
  if (customerFilter.value)
    list = list.filter(
      (c) => Number(c.customerId) === Number(customerFilter.value),
    );
  return list;
});

/** 当前列表可用的状态筛选选项。 */
export const statusOptions = computed(() => {
  if (!table.value) return [];
  const key = table.value.columns.find(([k]) => badgeKeys.includes(k))?.[0];
  return key
    ? [
        ...new Set(
          (state.value[table.value.state] || []).map((r) => value(r, key)),
        ),
      ]
    : [];
});

export const totalRows = computed(() =>
  inCareRecords.value ? careRecords.value.total : rows.value.length,
);
export const pageCount = computed(() =>
  Math.max(1, Math.ceil(totalRows.value / PAGE_SIZE)),
);
/** 当前页要渲染的行。 */
export const pageRows = computed(() => {
  if (inCareRecords.value)
    return careRecordsLoading.value || careRecordsError.value
      ? []
      : careRecords.value.rows;
  return rows.value.slice((page.value - 1) * PAGE_SIZE, page.value * PAGE_SIZE);
});
export const tableLoading = computed(() =>
  inCareRecords.value ? careRecordsLoading.value : loading.value,
);
export const tableError = computed(() =>
  inCareRecords.value ? careRecordsError.value : "",
);

// 筛选条件变化时回到第一页。
watch([query, statusFilter, caregiverFilter, customerFilter], () => {
  page.value = 1;
});
// 页码越界时收回到最后一页。
watch(pageCount, () => {
  if (page.value > pageCount.value) page.value = pageCount.value;
});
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

/** 提交搜索：翻回第一页或重新加载护理记录。 */
export function submitSearch() {
  if (page.value !== 1) page.value = 1;
  else if (inCareRecords.value) loadCareRecords();
}

/** 导出当前筛选结果为 CSV 文件。 */
export async function exportRows() {
  const current = table.value;
  if (!current || exporting.value) return;
  exporting.value = true;
  try {
    const data = inCareRecords.value
      ? (await api(careRecordsPath(true))).rows
      : rows.value;
    const csv =
      "\uFEFF" +
      [
        current.columns.map((x) => x[1]),
        ...data.map((row) => current.columns.map(([key]) => value(row, key))),
      ]
        .map((a) =>
          a
            .map((v) => '"' + String(v ?? "").replaceAll('"', '""') + '"')
            .join(","),
        )
        .join("\r\n");
    const url = URL.createObjectURL(
      new Blob([csv], { type: "text/csv;charset=utf-8;" }),
    );
    const link = document.createElement("a");
    link.href = url;
    link.download = current.name + "_" + today() + ".csv";
    link.click();
    URL.revokeObjectURL(url);
    message("已导出当前筛选结果");
  } catch (error) {
    message(error.message, true);
  } finally {
    exporting.value = false;
  }
}

/** 床位平面图：可用楼层列表。 */
export const floors = computed(() =>
  [...new Set(state.value.beds.map((b) => String(b.floor)))].sort(),
);
// 楼层列表变化时，若当前楼层不存在则切到第一个楼层。
watch(floors, (fs) => {
  if (!fs.includes(floor.value) && fs.length) floor.value = fs[0];
});
/** 当前楼层的房间分组（房间号 -> 床位列表）。 */
export const roomGroups = computed(() => {
  const map = {};
  state.value.beds
    .filter((b) => String(b.floor) === floor.value)
    .forEach((b) => (map[b.roomNo] ??= []).push(b));
  return Object.entries(map);
});

/** 当前页签的「新增」按钮文案。 */
export const newLabel = computed(
  () =>
    ({
      customers: "新增入住",
      checkouts: "提交退住申请",
      outings: "提交外出申请",
      careItems: "新增护理项目",
      careLevels: "新增护理级别",
      services: "购买护理服务",
      daily: "录入日常护理",
      careRecords: "录入护理",
      users: "新增用户",
    })[section.value === "users" ? "users" : tab.value],
);
/** 当前页签是否允许新增。 */
export const canAdd = computed(
  () =>
    !!newLabel.value &&
    (isAdmin.value ||
      ["checkouts", "outings", "daily", "careRecords"].includes(tab.value)),
);

/** 根据当前页签打开对应的新增表单。 */
export function add() {
  const kind = section.value === "users" ? "users" : tab.value;
  open(
    kind === "services"
      ? "buy"
      : ["daily", "careRecords"].includes(kind)
        ? "record"
        : kind,
  );
}

/** 取回列表层的状态与操作。 */
export function useRecords() {
  return {
    PAGE_SIZE,
    careRecords,
    careRecordsLoading,
    careRecordsError,
    exporting,
    inCareRecords,
    rows,
    statusOptions,
    totalRows,
    pageCount,
    pageRows,
    tableLoading,
    tableError,
    careRecordsPath,
    cancelCareRecords,
    loadCareRecords,
    submitSearch,
    exportRows,
    floors,
    roomGroups,
    newLabel,
    canAdd,
    add,
  };
}
