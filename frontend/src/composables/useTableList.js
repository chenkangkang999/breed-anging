/**
 * 通用业务列表：关键词 / 状态 / 管家 / 客户筛选、前端分页、CSV 导出，
 * 以及各页签的「新增」入口（映射到对应弹窗）。
 *
 * <p>护理记录的服务端分页查询在 useCareRecordsQuery.js，床位平面图数据在
 * useBedsMap.js，三个文件职责互不重叠，最终由 useRecords.js 统一出口给视图。
 */
import { computed, ref, watch } from "vue";
import { api, message } from "./useApi";
import {
  state,
  section,
  tab,
  table,
  query,
  statusFilter,
  caregiverFilter,
  customerFilter,
  page,
  loading,
  isAdmin,
  inCareRecords,
} from "./useAppState";
import { value, badgeKeys, today } from "./useLookup";
import { open } from "./useModal";
import {
  PAGE_SIZE,
  careRecords,
  careRecordsLoading,
  careRecordsError,
  careRecordsPath,
  loadCareRecords,
} from "./useCareRecordsQuery";

/** 每页条数（定义于 useCareRecordsQuery，此处转发给视图层）。 */
export { PAGE_SIZE };
/** 导出请求进行中。 */
export const exporting = ref(false);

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
