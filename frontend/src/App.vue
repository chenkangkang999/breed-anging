<script setup>
/**
 * 应用主组件：负责登录态管理、侧边栏导航、工作台概览与各业务模块的列表 / 弹窗交互。
 * 界面通过 config.js 中的元数据驱动渲染，减少重复模板代码。
 */
import { computed, nextTick, ref, onMounted, onUnmounted, watch } from "vue";
import {
  Sprout,
  CalendarDays,
  ChevronRight,
  ChevronLeft,
  LogOut,
  Bell,
  Plus,
  Search,
  RotateCcw,
  Download,
  Users,
  BedDouble,
  HeartPulse,
  HandHeart,
  UserPlus,
  ClipboardCheck,
  CalendarCheck,
  ShieldCheck,
  X,
  Check,
  Inbox,
  Eye,
  Info,
  CheckCircle2,
  LoaderCircle,
  Menu,
  CircleHelp,
} from "lucide-vue-next";
import Login from "./Login.vue";
import Meals from "./Meals.vue";
import CareScene from "./CareScene.vue";
import DashboardHero from "./DashboardHero.vue";
import vReveal from "./revealOnScroll.js";
import vDialogFocus from "./dialogFocus.js";
import { getLocalGreeting } from "./localGreeting.js";
import { navigation, tabs, forms, tables } from "./config";

/** 初始化空的状态数据结构。 */
const emptyState = () => ({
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
const user = ref(null),
  state = ref(emptyState());
const section = ref("dashboard"),
  tab = ref("customers"),
  query = ref(""),
  statusFilter = ref(""),
  page = ref(1),
  floor = ref("1"),
  caregiverFilter = ref(""),
  customerFilter = ref("");
const busy = ref(false),
  loading = ref(false),
  notificationOpen = ref(false),
  toast = ref(null),
  modal = ref(null),
  form = ref({}),
  modalError = ref(""),
  showPassword = ref(false);
const loginTransition = ref(false);
const PAGE_SIZE = 8;
const careRecords = ref({ rows: [], total: 0 });
const careRecordsLoading = ref(false),
  careRecordsError = ref(""),
  exporting = ref(false);
const inCareRecords = computed(
  () => section.value === "nursing" && tab.value === "careRecords",
);
let careRecordsController;
let careRecordsTimer;
watch(
  section,
  () => {
    window.scrollTo({ top: 0, behavior: "instant" });
  },
  { flush: "post" },
);
let toastTimer;
const isAdmin = computed(() => user.value?.role === "ADMIN");
const currentNav = computed(
  () => navigation.find((n) => n.id === section.value) || navigation[0],
);
const visibleNav = computed(() =>
  navigation.filter((n) => !n.admin || isAdmin.value),
);

function tabsFor(sectionId) {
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

const visibleTabs = computed(() => tabsFor(section.value));
const table = computed(
  () => tables[section.value === "users" ? "users" : tab.value],
);
const activeCustomers = computed(() =>
  state.value.customers.filter((c) => c.status !== "退住"),
);
const pendingCount = computed(
  () =>
    [...state.value.outings, ...state.value.checkouts].filter(
      (x) => Number(x.auditStatus) === 0,
    ).length,
);
const nearServices = computed(() =>
  state.value.services.filter((x) => serviceStatus(x) !== "正常服务"),
);
const today = () => {
  const d = new Date();
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}-${String(d.getDate()).padStart(2, "0")}`;
};
const localDateTime = () => {
  const d = new Date();
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}-${String(d.getDate()).padStart(2, "0")}T${String(d.getHours()).padStart(2, "0")}:${String(d.getMinutes()).padStart(2, "0")}`;
};
const datePlus = (days = 365) => {
  const d = new Date();
  d.setDate(d.getDate() + days);
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}-${String(d.getDate()).padStart(2, "0")}`;
};
const localClock = ref(new Date());
const greeting = computed(() => getLocalGreeting(localClock.value));
const todayLabel = computed(() =>
  localClock.value
    .toLocaleDateString("zh-CN", {
      year: "numeric",
      month: "long",
      day: "numeric",
      weekday: "long",
    })
    .replace("日星期", "日\u2004星期"),
);
let localClockTimer;

function updateLocalClock() {
  localClock.value = new Date();
}

onMounted(() => {
  updateLocalClock();
  localClockTimer = window.setInterval(updateLocalClock, 1000);
  document.addEventListener("visibilitychange", updateLocalClock);
});
onUnmounted(() => {
  window.clearInterval(localClockTimer);
  document.removeEventListener("visibilitychange", updateLocalClock);
  cancelCareRecords();
});
const find = (key, id) =>
  state.value[key]?.find((x) => Number(x.id) === Number(id));
const customerName = (id) =>
  find("customers", id)?.customerName || "已归档客户";
const itemName = (id) => find("careItems", id)?.nursingName || "已归档项目";
const bedName = (id) => {
  const b = find("beds", id);
  return b ? `${b.roomNo} / ${b.bedNo}` : "—";
};
const levelName = (id) => find("careLevels", id)?.levelName || "未设置";
const caregiverName = (id) =>
  find("users", id)?.nickname ||
  (user.value?.id === id ? user.value.nickname : "未分配");

function message(text, error = false) {
  toast.value = { text, error };
  clearTimeout(toastTimer);
  toastTimer = setTimeout(() => (toast.value = null), 4000);
}

/** 统一封装后端请求：携带 token，401 时自动登出，失败时抛出错误。 */
async function api(path, method = "GET", body, signal) {
  const res = await fetch(`/api${path}`, {
    method,
    signal,
    headers: {
      "Content-Type": "application/json",
      Authorization: `Bearer ${sessionStorage.getItem("eldercare-token") || ""}`,
    },
    ...(body !== undefined ? { body: JSON.stringify(body) } : {}),
  });
  let data;
  try {
    data = await res.json();
  } catch {
    data = { message: "服务器返回异常，请稍后重试" };
  }
  if (!res.ok) {
    if (res.status === 401 && !signal?.aborted) {
      user.value = null;
      sessionStorage.removeItem("eldercare-token");
      sessionStorage.removeItem("eldercare-user");
      modal.value = null;
      notificationOpen.value = false;
      state.value = emptyState();
      section.value = "dashboard";
      message("登录已过期，请重新登录", true);
    }
    throw new Error(data.message || "操作失败");
  }
  return data;
}

/** 拉取最新业务状态（不含护理记录明细），必要时同步加载护理记录。 */
async function refresh() {
  loading.value = true;
  try {
    state.value = await api("/state?includeCareRecords=false");
    if (inCareRecords.value) await loadCareRecords();
  } catch (e) {
    message(e.message, true);
  } finally {
    loading.value = false;
  }
}

/** 登录成功回调：保存用户并加载数据。 */
async function beginLogin(u) {
  loginTransition.value = true;
  user.value = u;
  toast.value = null;
  await refresh();
}

/** 登录过渡动画结束回调。 */
function finishLogin() {
  loginTransition.value = false;
}

/** 退出登录：调用后端并清理本地会话。 */
async function logout() {
  try {
    await api("/auth/logout", "POST");
  } catch {}
  user.value = null;
  sessionStorage.removeItem("eldercare-token");
  sessionStorage.removeItem("eldercare-user");
  modal.value = null;
  section.value = "dashboard";
}

onMounted(async () => {
  if (sessionStorage.getItem("eldercare-token")) {
    try {
      user.value = await api("/auth/me");
      await refresh();
    } catch {
      sessionStorage.removeItem("eldercare-token");
    }
  }
});

/** 切换模块并重置筛选条件。 */
function go(id, target) {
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

/** 切换模块内的页签。 */
function changeTab(id) {
  if (!visibleTabs.value.some(([key]) => key === id)) return;
  tab.value = id;
  query.value = "";
  statusFilter.value = "";
  page.value = 1;
  caregiverFilter.value = "";
  customerFilter.value = "";
}

/** 计算服务的状态标签（正常 / 即将到期 / 余量不足 / 次数用尽 / 已到期）。 */
function serviceStatus(s) {
  if (s.maturityTime < today()) return "已到期";
  if (Number(s.nurseNumber) <= 0) return "次数用尽";
  if (Number(s.nurseNumber) < 10) return "余量不足";
  if (s.maturityTime <= datePlus(10)) return "即将到期";
  return "正常服务";
}

/** 把行数据按列 key 渲染成展示文本（关联对象、日期、状态等）。 */
function value(row, key) {
  if (key === "customer")
    return row.customerName ?? customerName(row.customerId);
  if (key === "item") return row.itemName ?? itemName(row.itemId);
  if (key === "bed") return bedName(row.bedId);
  if (key === "level") return levelName(row.levelId);
  if (key === "caregiver")
    return row.caregiverName ?? caregiverName(row.userId);
  if (key === "serviceCount")
    return (
      state.value.services.filter((s) => s.customerId === row.id).length + " 项"
    );
  if (key === "itemSummary")
    return row.itemIds?.map(itemName).join("、") || "暂未配置项目";
  if (key === "role") return row.role === "ADMIN" ? "管理员" : "健康管家";
  if (key === "auditStatus")
    return (
      ["待审批", "已同意", "已拒绝"][Number(row.auditStatus)] || row.auditStatus
    );
  if (key === "active") return row.active ? "使用中" : "已结束";
  if (key === "serviceStatus") return serviceStatus(row);
  if (key === "servicePrice") return Number(row[key]).toFixed(2);
  if (/(?:Time|Date)$/.test(key))
    return row[key] == null || row[key] === ""
      ? "—"
      : String(row[key]).replace("T", " ").slice(0, 16);
  return row[key] ?? "—";
}

const badgeKeys = [
  "status",
  "levelStatus",
  "auditStatus",
  "active",
  "role",
  "serviceStatus",
];

/** 根据状态值返回对应的徽章颜色类名。 */
function badgeClass(v) {
  if (["待审批", "外出", "保留床位", "即将到期", "余量不足"].includes(v))
    return "amber";
  if (["已拒绝", "停用", "已到期", "次数用尽", "退住"].includes(v))
    return "red";
  if (["管理员", "已结束"].includes(v)) return "blue";
  return "";
}

/** 当前列表的数据行：按关键字、状态、管家、客户做前端过滤。 */
const rows = computed(() => {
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
const statusOptions = computed(() => {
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
const totalRows = computed(() =>
  inCareRecords.value ? careRecords.value.total : rows.value.length,
);
const pageCount = computed(() =>
  Math.max(1, Math.ceil(totalRows.value / PAGE_SIZE)),
);
const pageRows = computed(() => {
  if (inCareRecords.value)
    return careRecordsLoading.value || careRecordsError.value
      ? []
      : careRecords.value.rows;
  return rows.value.slice((page.value - 1) * PAGE_SIZE, page.value * PAGE_SIZE);
});
const tableLoading = computed(() =>
  inCareRecords.value ? careRecordsLoading.value : loading.value,
);
const tableError = computed(() =>
  inCareRecords.value ? careRecordsError.value : "",
);
watch(
  [query, statusFilter, caregiverFilter, customerFilter],
  () => (page.value = 1),
);
watch(pageCount, () => {
  if (page.value > pageCount.value) page.value = pageCount.value;
});
watch(
  [inCareRecords, query, customerFilter, page, () => user.value?.id],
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
function careRecordsPath(exportAll = false) {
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
function cancelCareRecords() {
  clearTimeout(careRecordsTimer);
  careRecordsController?.abort();
  careRecordsController = null;
}

/** 加载护理记录（带防抖与请求取消）。 */
async function loadCareRecords() {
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
function submitSearch() {
  if (page.value !== 1) page.value = 1;
  else if (inCareRecords.value) loadCareRecords();
}

/** 工作台顶部统计卡片数据。 */
const stats = computed(() => [
  {
    title: isAdmin.value ? "在住长者" : "我的服务客户",
    value: activeCustomers.value.length,
    unit: "位",
    note: isAdmin.value ? "每一份关怀，都认真对待" : "让陪伴成为日常",
    icon: Users,
  },
  {
    title: isAdmin.value ? "床位使用率" : "可用护理服务",
    value: isAdmin.value
      ? (state.value.beds.length
          ? Math.round(
              (state.value.beds.filter((b) => b.status !== "空闲").length /
                state.value.beds.length) *
                100,
            )
          : 0) + "%"
      : state.value.services.filter((s) => serviceStatus(s) === "正常服务")
          .length,
    unit: isAdmin.value ? "" : "项",
    note: isAdmin.value
      ? `空闲床位 ${state.value.beds.filter((b) => b.status === "空闲").length} 张`
      : "服务余量与有效期实时更新",
    icon: BedDouble,
  },
  {
    title: "今日护理记录",
    value: state.value.todayCareRecordCount ?? 0,
    unit: "次",
    note: "每一次服务，都有迹可循",
    icon: HeartPulse,
  },
  {
    title: isAdmin.value ? "待审批事项" : "待处理申请",
    value: pendingCount.value,
    unit: "项",
    note: isAdmin.value ? "外出与退住申请等待处理" : "申请处理进度实时可查",
    icon: ClipboardCheck,
  },
]);
/** 床位使用率。 */
const occupancy = computed(() =>
  state.value.beds.length
    ? Math.round(
        (state.value.beds.filter((x) => x.status !== "空闲").length /
          state.value.beds.length) *
          100,
      )
    : 0,
);
const chartMonths = computed(() =>
  Array.from({ length: 6 }, (_, i) => {
    const d = new Date();
    d.setMonth(d.getMonth() - 5 + i);
    return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}`;
  }),
);
const chartCounts = computed(() =>
  chartMonths.value.map(
    (m) =>
      state.value.customers.filter((c) => c.checkinDate?.startsWith(m)).length,
  ),
);
const chartOuts = computed(() =>
  chartMonths.value.map(
    (m) =>
      state.value.checkouts.filter(
        (c) => c.retreatTime?.startsWith(m) && Number(c.auditStatus) === 1,
      ).length,
  ),
);
const chartMax = computed(() =>
  Math.max(4, ...chartCounts.value, ...chartOuts.value),
);
const chartPoints = (counts) =>
  counts
    .map((v, i) => `${i * 100},${120 - (v / chartMax.value) * 105}`)
    .join(" ");
/** 今日待办 / 服务提醒列表。 */
const taskList = computed(() =>
  [
    ...state.value.outings
      .filter((o) => Number(o.auditStatus) === 0)
      .slice(0, 2)
      .map((o) => ({
        title: `${customerName(o.customerId)}的外出申请`,
        sub: o.outgoingReason,
        label: "待审批",
        section: "customers",
        tab: "outings",
      })),
    ...state.value.checkouts
      .filter((o) => Number(o.auditStatus) === 0)
      .slice(0, 2)
      .map((o) => ({
        title: `${customerName(o.customerId)}的退住申请`,
        sub: o.retreatReason,
        label: "待审批",
        section: "customers",
        tab: "checkouts",
      })),
    ...nearServices.value.slice(0, 2).map((s) => ({
      title: `${customerName(s.customerId)} · ${itemName(s.itemId)}`,
      sub: `剩余 ${s.nurseNumber} 次 · ${s.maturityTime} 到期`,
      label: serviceStatus(s),
      section: "steward",
      tab: "services",
    })),
  ].slice(0, 4),
);
const floors = computed(() =>
  [...new Set(state.value.beds.map((b) => String(b.floor)))].sort(),
);
watch(floors, (fs) => {
  if (!fs.includes(floor.value) && fs.length) floor.value = fs[0];
});
/** 当前楼层的房间分组（房间号 -> 床位列表）。 */
const roomGroups = computed(() => {
  const map = {};
  state.value.beds
    .filter((b) => String(b.floor) === floor.value)
    .forEach((b) => (map[b.roomNo] ??= []).push(b));
  return Object.entries(map);
});
const newLabel = computed(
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
const canAdd = computed(
  () =>
    !!newLabel.value &&
    (isAdmin.value ||
      ["checkouts", "outings", "daily", "careRecords"].includes(tab.value)),
);

/** 根据当前页签打开对应的新增表单。 */
function add() {
  const kind = section.value === "users" ? "users" : tab.value;
  open(
    kind === "services"
      ? "buy"
      : ["daily", "careRecords"].includes(kind)
        ? "record"
        : kind,
  );
}

/** 打开弹窗，并按表单配置初始化默认值。 */
function open(kind, row = null, extra = {}) {
  modalError.value = "";
  busy.value = false;
  modal.value = { kind, row, ...extra };
  const data = {};
  for (const field of forms[kind] || []) {
    data[field.key] = field.default ?? (field.type === "checkboxes" ? [] : "");
    if (field.type === "date" && field.key !== "birthday")
      data[field.key] = today();
    if (field.type === "datetime-local") data[field.key] = localDateTime();
  }
  if (["customers", "buy", "renew"].includes(kind))
    data.expirationDate = data.maturityTime = datePlus();
  if (kind === "users" && row) {
    data.password = "";
  }
  if (
    row &&
    ["customers", "careItems", "careLevels", "users", "bedHistory"].includes(
      kind,
    )
  )
    Object.assign(data, JSON.parse(JSON.stringify(row)));
  if (kind === "users") data.password = "";
  if (kind === "assign") data.caregiverId = row?.userId || "";
  if (kind === "customerLevel") data.levelId = row?.levelId || "";
  if (kind === "renew") {
    const renewed = new Date(
      (row.maturityTime > today() ? row.maturityTime : today()) + "T12:00:00",
    );
    renewed.setFullYear(renewed.getFullYear() + 1);
    data.maturityTime = renewed.toLocaleDateString("en-CA");
  }
  if (kind === "transfer") data.bedId = "";
  if (["record", "buy"].includes(kind) && row)
    data.customerId = row.customerId || row.id;
  if (kind === "buy" && row) data.levelId = row.levelId || "";
  if (kind === "record" && extra.service) data.serviceId = extra.service.id;
  form.value = data;
}

/** 关闭弹窗（保存中不允许关闭）。 */
function closeModal() {
  if (!busy.value) modal.value = null;
}

const modalFields = computed(() => {
  const kind = modal.value?.kind;
  let list = forms[kind] || [];
  if (kind === "customers" && modal.value.row)
    list = list.filter((f) => !["bedId", "userId", "levelId"].includes(f.key));
  return list;
});
const modalTitle = computed(() => {
  if (!modal.value) return "";
  const { kind, row } = modal.value;
  return (
    {
      detail: "客户详细资料",
      bedDetail: "床位使用详情",
      recordDetail: "护理记录详情",
      application: "申请详情",
      delete: "确认移除",
      transfer: "调换床位",
      assign: "设置服务对象",
      customerLevel: "设置护理级别",
      buy: "购买护理服务",
      renew: "服务续费",
      record: "录入日常护理",
      approval: "申请审批",
      return: "登记实际回院",
    }[kind] || `${row ? "修改" : "新增"}${tables[kind]?.name || ""}`
  );
});

/** 根据字段配置动态生成下拉 / 复选选项。 */
function optionList(field) {
  if (field.options)
    return field.options.map((x) =>
      typeof x === "object" ? x : { value: x, label: x },
    );
  const s = state.value;
  if (field.source === "customerLevelBuy") {
    const l = find(
      "careLevels",
      find("customers", form.value.customerId)?.levelId,
    );
    return l && l.levelStatus === "启用"
      ? [{ value: l.id, label: l.levelName + " · 按级别购买" }]
      : [];
  }
  if (field.source === "buyItems")
    return s.careItems
      .filter(
        (i) =>
          i.status === "启用" &&
          (!form.value.levelId ||
            find("careLevels", form.value.levelId)?.itemIds?.includes(i.id)),
      )
      .map((i) => ({
        value: i.id,
        label: `${i.nursingName}（¥${i.servicePrice}/次）`,
      }));
  return (
    {
      emptyBeds: s.beds
        .filter((b) => b.status === "空闲")
        .map((b) => ({
          value: b.id,
          label: `${String(b.floor).replace("F", "")}楼 · ${b.roomNo}房 ${b.bedNo}`,
        })),
      levels: s.careLevels
        .filter((l) => l.levelStatus === "启用")
        .map((l) => ({ value: l.id, label: l.levelName })),
      caregivers: s.users
        .filter((u) => u.role === "CARE")
        .map((u) => ({ value: u.id, label: u.nickname })),
      activeCustomers: activeCustomers.value.map((c) => ({
        value: c.id,
        label: `${c.customerName} · ${bedName(c.bedId)}`,
      })),
      activeItems: s.careItems
        .filter(
          (i) =>
            i.status === "启用" ||
            (modal.value?.kind === "careLevels" &&
              form.value.itemIds?.includes(i.id)),
        )
        .map((i) => ({
          value: i.id,
          label: `${i.nursingName}（¥${i.servicePrice}/次）`,
        })),
      availableServices: s.services
        .filter(
          (s) =>
            Number(s.customerId) === Number(form.value.customerId) &&
            s.maturityTime >= today() &&
            Number(s.nurseNumber) > 0 &&
            find("careItems", s.itemId)?.status === "启用",
        )
        .map((s) => ({
          value: s.id,
          label: `${itemName(s.itemId)} · 剩余${s.nurseNumber}次`,
        })),
    }[field.source] || []
  );
}

watch(
  () => form.value.customerId,
  () => {
    if (
      modal.value?.kind === "record" &&
      form.value.serviceId &&
      Number(find("services", form.value.serviceId)?.customerId) !==
        Number(form.value.customerId)
    )
      form.value.serviceId = "";
    if (
      modal.value?.kind === "buy" &&
      form.value.levelId &&
      Number(find("customers", form.value.customerId)?.levelId) !==
        Number(form.value.levelId)
    )
      form.value.levelId = "";
  },
);
watch(
  () => form.value.levelId,
  () => {
    if (modal.value?.kind === "buy") form.value.itemIds = [];
  },
);

/** 保存弹窗数据：校验必填、类型转换后调用对应接口。 */
async function save() {
  if (busy.value) return;
  busy.value = true;
  if (modalError.value) {
    modalError.value = "";
    await nextTick();
  }
  try {
    const { kind, row, collection } = modal.value;
    const data = { ...form.value };
    for (const f of modalFields.value) {
      if (
        f.required &&
        ((!data[f.key] && data[f.key] !== 0 && data[f.key] !== false) ||
          (Array.isArray(data[f.key]) && !data[f.key].length)) &&
        !(kind === "users" && row && f.key === "password")
      )
        throw new Error(`请填写${f.label}`);
    }
    for (const key of [
      "customerId",
      "bedId",
      "levelId",
      "userId",
      "caregiverId",
      "serviceId",
      "customerAge",
      "height",
      "weight",
      "servicePrice",
      "executionTimes",
      "nurseNumber",
      "nursingCount",
    ])
      if (key in data) data[key] = data[key] === "" ? null : Number(data[key]);
    if (kind === "users" && row && !data.password) delete data.password;
    if (kind === "record") {
      const service = find("services", data.serviceId);
      if (!service) throw new Error("请选择有效的护理服务");
      data.itemId = service.itemId;
    }
    if (kind === "delete") {
      await api(`/${collection}/${row.id}`, "DELETE");
    } else if (kind === "transfer")
      await api(`/customers/${row.id}/transfer`, "POST", data);
    else if (kind === "assign")
      await api(`/customers/${row.id}/assign`, "POST", data);
    else if (kind === "customerLevel")
      await api(`/customers/${row.id}/level`, "POST", data);
    else if (kind === "buy") await api("/services/batch", "POST", data);
    else if (kind === "renew")
      await api(`/services/${row.id}/renew`, "POST", data);
    else if (kind === "record") await api("/care-records", "POST", data);
    else if (kind === "approval")
      await api(`/${collection}/${row.id}/approve`, "POST", data);
    else if (kind === "return")
      await api(`/outings/${row.id}/return`, "POST", data);
    else {
      const endpoint = tables[kind]?.api || kind;
      await api(
        `/${endpoint}${row ? `/${row.id}` : ""}`,
        row ? "PUT" : "POST",
        data,
      );
    }
    modal.value = null;
    await refresh();
    message("操作成功，数据已保存");
  } catch (e) {
    modalError.value = e.message;
  } finally {
    busy.value = false;
  }
}

/** 打开删除确认弹窗。 */
function askDelete(row, collection) {
  open("delete", row, { collection });
}

/** 打开客户详情弹窗。 */
function detail(row) {
  open("detail", row);
}

/** 打开床位详情弹窗（附带当前入住客户）。 */
function bedDetail(bed) {
  const customer = activeCustomers.value.find(
    (c) => Number(c.bedId) === Number(bed.id),
  );
  open("bedDetail", bed, { customer });
}

/** 从床位详情跳转到新增入住并预填床位。 */
function checkinBed() {
  const bedId = modal.value.row.id;
  go("customers", "customers");
  open("customers");
  form.value.bedId = bedId;
}

/** 导出当前筛选结果为 CSV 文件。 */
async function exportRows() {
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

const infoFields = [
  ["idcard", "身份证号"],
  ["birthday", "出生日期"],
  ["contactTel", "联系电话"],
  ["checkinDate", "入住日期"],
  ["expirationDate", "合同到期"],
  ["buildingNo", "楼栋"],
  ["height", "身高（cm）"],
  ["weight", "体重（kg）"],
  ["bloodType", "血型"],
  ["psychosomaticState", "身心状况"],
  ["attention", "注意事项"],
];
const moduleGuides = {
  customers: [
    "一份档案，一路安心",
    "从入住到出入院，把每一个重要时刻妥善记录。",
  ],
  beds: ["窗有风景，居有所安", "看见每一张床位的状态，安排每一份舒适与安心。"],
  nursing: ["照护有章，关怀入微", "将专业融入日常，让每一次用心都有迹可循。"],
  steward: [
    "让每一份关怀，都有人回应",
    "把服务交给熟悉的人，让陪伴融入长者的每一天。",
  ],
  users: ["同心相伴，守护日常", "每一个认真服务的人，都让这里多一份温暖。"],
};
</script>

<template>
  <Transition name="surface-toast">
    <div
      v-if="toast"
      class="toast"
      :class="{ error: toast.error }"
      role="status"
    >
      <CheckCircle2 v-if="!toast.error" :size="17" />
      <Info v-else :size="17" />
      {{ toast.text }}
    </div>
  </Transition>
  <!-- 登录视图（未登录或登录过渡中） -->
  <Login
    v-if="!user || loginTransition"
    :preparing="loading"
    @authenticated="beginLogin"
    @login="finishLogin"
  />
  <!-- 已登录后的主界面：侧边栏 + 顶栏 + 工作区 -->
  <div v-if="user" class="app-shell" :inert="loginTransition">
    <aside class="sidebar">
      <div class="brand">
        <div class="brand-mark">
          <Sprout :size="25" :stroke-width="1.7" />
        </div>
        <div>
          <h2>东软颐养中心</h2>
          <small>NEUSOFT ELDERCARE</small>
        </div>
      </div>
      <div class="nav-caption">康养服务管理</div>
      <nav class="primary-navigation" aria-label="主要功能">
        <button
          v-for="n in visibleNav"
          :key="n.id"
          class="nav-item"
          :class="{ active: section === n.id }"
          :aria-current="section === n.id ? 'page' : undefined"
          @click="go(n.id)"
          :title="n.name"
        >
          <component :is="n.icon" :stroke-width="1.65" />
          <span>{{ n.name }}</span>
        </button>
      </nav>
      <div class="sidebar-tip">
        <Sprout :size="23" :stroke-width="1.4" />
        <h4>让每一天，都被温柔以待</h4>
        <p>用专业守护健康<br />用陪伴传递温度</p>
      </div>
      <div class="sidebar-bottom">
        <i class="connection-dot"></i>智慧康养 · 用心守护
      </div>
    </aside>
    <div class="main-wrap">
      <header class="topbar">
        <div class="breadcrumbs">
          <span>智慧康养平台</span>
          <ChevronRight :size="12" />
          <span>{{ currentNav.name }}</span>
        </div>
        <div class="top-actions">
          <span class="today"
            ><CalendarDays :size="19" aria-hidden="true" />{{
              todayLabel
            }}</span
          >
          <button
            class="notification"
            title="查看待办提醒"
            @click="notificationOpen = !notificationOpen"
          >
            <Bell :size="19" />
            <i v-if="taskList.length"></i>
          </button>
          <div class="user-block">
            <div class="avatar">{{ user.nickname?.slice(-2) }}</div>
            <div>
              <strong>{{ user.nickname }}</strong
              ><small>{{ isAdmin ? "系统管理员" : "健康管家" }}</small>
            </div>
            <button class="logout" title="退出登录" @click="open('logout')">
              <LogOut :size="16" />
            </button>
          </div>
        </div>
      </header>
      <Transition name="surface-pop">
        <div v-if="notificationOpen" class="notification-pop panel">
          <div class="panel-header">
            <h3>待办与服务提醒</h3>
            <button @click="notificationOpen = false">
              <X :size="16" />
            </button>
          </div>
          <div class="panel-body">
            <button
              v-for="(t, i) in taskList"
              :key="i"
              class="task-row"
              style="width: 100%; text-align: left"
              @click="go(t.section, t.tab)"
            >
              <ClipboardCheck :size="19" />
              <div>
                <strong>{{ t.title }}</strong
                ><small>{{ t.sub }}</small>
              </div>
            </button>
            <div v-if="!taskList.length" class="empty">暂时没有待办事项</div>
          </div>
        </div>
      </Transition>
      <main class="workspace">
        <div :key="section">
          <div v-if="section !== 'meals'" class="page-heading">
            <div>
              <h1 tabindex="-1" data-dialog-fallback>
                {{
                  section === "dashboard"
                    ? `${user.nickname}，${greeting}`
                    : currentNav.name
                }}
              </h1>
              <p>
                {{
                  section === "dashboard"
                    ? "从每一件小事开始，守护长者的安心日常。"
                    : {
                        customers: "用心记录每一位长者的颐养旅程",
                        beds: "让每一处居所，都承载安心与温暖",
                        nursing: "专业护理，细致关怀，每一次服务都有迹可循",
                        steward: "一对一的陪伴，让关怀及时抵达",
                        meals: "三餐四季，营养与温度兼得",
                        users: "让每位服务者，各司其职，用心同行",
                      }[section]
                }}
              </p>
            </div>
            <button
              v-if="section === 'dashboard'"
              class="secondary"
              @click="refresh"
              :disabled="loading"
            >
              <RotateCcw :size="14" :class="{ spinning: loading }" />
              刷新概览
            </button>
            <button
              v-else-if="canAdd && section !== 'meals'"
              class="primary"
              @click="add"
            >
              <Plus :size="16" />
              {{ newLabel }}
            </button>
          </div>

          <!-- 工作台概览（统计卡片、趋势图、常用服务、今日关注） -->
          <template v-if="section === 'dashboard'">
            <DashboardHero />
            <div class="stats-grid">
              <div
                v-for="(s, index) in stats"
                :key="s.title"
                v-reveal="index * 45"
                class="stat-card"
              >
                <div class="stat-title">{{ s.title }}</div>
                <div class="stat-value">
                  {{ s.value }}<small>{{ s.unit }}</small>
                </div>
                <div class="stat-note">{{ s.note }}</div>
                <div class="stat-icon">
                  <component :is="s.icon" :size="19" :stroke-width="1.6" />
                </div>
              </div>
            </div>
            <div class="dashboard-grid">
              <section v-reveal class="panel">
                <div class="panel-header">
                  <h3>入住动态<small>近六个月</small></h3>
                  <div class="chart-legend">
                    <span><i></i>入住人数</span><span><i></i>退住人数</span>
                  </div>
                </div>
                <div class="panel-body">
                  <div class="line-chart">
                    <svg
                      viewBox="-20 -5 540 150"
                      preserveAspectRatio="none"
                      role="img"
                      aria-label="近六个月入住和退住人数趋势"
                    >
                      <defs>
                        <linearGradient id="area" x1="0" y1="0" x2="0" y2="1">
                          <stop
                            offset="0%"
                            stop-color="#90bba0"
                            stop-opacity=".25"
                          />
                          <stop
                            offset="100%"
                            stop-color="#90bba0"
                            stop-opacity="0"
                          />
                        </linearGradient>
                      </defs>
                      <g v-for="i in 4" :key="i">
                        <line
                          x1="0"
                          :y1="i * 30"
                          x2="500"
                          :y2="i * 30"
                          stroke="#edf2ed"
                          stroke-dasharray="4 4"
                        />
                        <text
                          x="-19"
                          :y="i * 30 + 3"
                          fill="#a6b3a7"
                          font-size="8"
                        >
                          {{ Math.round(chartMax * (1 - i / 4)) }}
                        </text>
                      </g>
                      <polygon
                        :points="
                          '0,120 ' + chartPoints(chartCounts) + ' 500,120'
                        "
                        fill="url(#area)"
                      />
                      <polyline
                        :points="chartPoints(chartOuts)"
                        fill="none"
                        stroke="#c8dccb"
                        stroke-width="2"
                        stroke-linecap="round"
                        stroke-linejoin="round"
                      />
                      <polyline
                        :points="chartPoints(chartCounts)"
                        fill="none"
                        stroke="#5b997c"
                        stroke-width="2.2"
                        stroke-linecap="round"
                        stroke-linejoin="round"
                      />
                      <circle
                        v-for="(n, i) in chartCounts"
                        :key="i"
                        :cx="i * 100"
                        :cy="120 - (n / chartMax) * 105"
                        r="3"
                        fill="#fff"
                        stroke="#5b997c"
                        stroke-width="2"
                      >
                        <title>{{ chartMonths[i] }} 入住 {{ n }} 位</title>
                      </circle>
                    </svg>
                  </div>
                  <div class="chart-months">
                    <span v-for="m in chartMonths" :key="m"
                      >{{ Number(m.slice(5)) }}月</span
                    >
                  </div>
                  <div class="inhabit-note">
                    <Sprout :size="16" />
                    <span>每一个新的相遇，都值得用心迎接</span>
                  </div>
                </div>
              </section>
              <section v-reveal="55" class="panel home-occupancy">
                <CareScene class="mini-plant" variant="garden" />
                <div class="panel-header">
                  <h3>{{ isAdmin ? "床位使用概览" : "我的服务提醒" }}</h3>
                  <button
                    class="link"
                    @click="
                      go(
                        isAdmin ? 'beds' : 'steward',
                        isAdmin ? 'map' : 'services',
                      )
                    "
                  >
                    查看详情
                  </button>
                </div>
                <div v-if="isAdmin" class="panel-body">
                  <div class="occupancy">
                    <div class="donut">
                      <svg viewBox="0 0 100 100">
                        <circle
                          cx="50"
                          cy="50"
                          r="39"
                          stroke="#edf3ed"
                          stroke-width="11"
                          fill="none"
                        />
                        <circle
                          cx="50"
                          cy="50"
                          r="39"
                          stroke="#639c7d"
                          stroke-width="11"
                          fill="none"
                          :stroke-dasharray="`${(occupancy / 100) * 245} 245`"
                          stroke-linecap="round"
                        />
                      </svg>
                      <div class="donut-center">
                        <strong
                          >{{ occupancy
                          }}<span style="font-size: 14px">%</span></strong
                        ><span>当前使用率</span>
                      </div>
                    </div>
                    <div class="donut-legend">
                      <div>
                        <i></i>在院床位<b
                          >{{
                            state.beds.filter((b) => b.status === "有人").length
                          }}
                          张</b
                        >
                      </div>
                      <div>
                        <i style="background: #b5ccb4"></i>外出床位<b
                          >{{
                            state.beds.filter((b) => b.status === "外出").length
                          }}
                          张</b
                        >
                      </div>
                      <div>
                        <i style="background: #e7eee6"></i>空闲床位<b
                          >{{
                            state.beds.filter((b) => b.status === "空闲").length
                          }}
                          张</b
                        >
                      </div>
                    </div>
                  </div>
                  <div class="occupancy-note">
                    共 {{ state.beds.length }} 张床位 · {{ floors.length }}
                    个楼层，静候温暖相遇
                  </div>
                  <div class="inhabit-note">
                    <Sprout :size="16" />
                    <span
                      ><strong>安心居所</strong> ·
                      每一处风景，都有温暖相伴</span
                    >
                  </div>
                </div>
                <div v-else class="panel-body">
                  <div
                    v-for="s in nearServices.slice(0, 3)"
                    :key="s.id"
                    class="task-row"
                  >
                    <HandHeart :size="20" />
                    <div>
                      <strong
                        >{{ customerName(s.customerId) }} ·
                        {{ itemName(s.itemId) }}</strong
                      ><small
                        >剩余 {{ s.nurseNumber }} 次 ·
                        {{ s.maturityTime }} 到期</small
                      >
                    </div>
                    <span class="badge amber">{{ serviceStatus(s) }}</span>
                  </div>
                  <div v-if="!nearServices.length" class="empty">
                    所有服务均在正常进行中
                  </div>
                </div>
              </section>
            </div>
            <section
              class="panel quick-panel"
              aria-labelledby="quick-services-title"
            >
              <div class="panel-header">
                <h3 id="quick-services-title">常用服务</h3>
                <span>高效处理每一天的工作</span>
                <CareScene class="quick-header-art" variant="reading" />
              </div>
              <div class="quick-grid">
                <button
                  v-reveal="0"
                  class="quick-item"
                  @click="
                    isAdmin
                      ? (go('customers', 'customers'), open('customers'))
                      : (go('steward', 'daily'), open('record'))
                  "
                >
                  <UserPlus
                    class="quick-icon"
                    :size="21"
                    :stroke-width="1.6"
                    aria-hidden="true"
                  />
                  <span class="quick-title">{{
                    isAdmin ? "长者入住" : "日常护理"
                  }}</span>
                  <span class="quick-description">{{
                    isAdmin ? "开启安心颐养生活" : "记录每一次关怀"
                  }}</span>
                  <ChevronRight
                    class="quick-arrow"
                    :size="15"
                    aria-hidden="true"
                  />
                </button>
                <button
                  v-reveal="45"
                  class="quick-item"
                  @click="go('customers', 'outings')"
                >
                  <CalendarCheck
                    class="quick-icon"
                    :size="21"
                    :stroke-width="1.6"
                    aria-hidden="true"
                  />
                  <span class="quick-title">外出登记</span>
                  <span class="quick-description">出入有记录，关怀不间断</span>
                  <ChevronRight
                    class="quick-arrow"
                    :size="15"
                    aria-hidden="true"
                  />
                </button>
                <button
                  v-reveal="90"
                  class="quick-item"
                  @click="go('nursing', 'careRecords')"
                >
                  <HeartPulse
                    class="quick-icon"
                    :size="21"
                    :stroke-width="1.6"
                    aria-hidden="true"
                  />
                  <span class="quick-title">护理记录</span>
                  <span class="quick-description">让专业服务有迹可循</span>
                  <ChevronRight
                    class="quick-arrow"
                    :size="15"
                    aria-hidden="true"
                  />
                </button>
                <button
                  v-reveal="135"
                  class="quick-item"
                  @click="go('steward', 'services')"
                >
                  <HandHeart
                    class="quick-icon"
                    :size="21"
                    :stroke-width="1.6"
                    aria-hidden="true"
                  />
                  <span class="quick-title">服务关注</span>
                  <span class="quick-description">每一份需求，及时回应</span>
                  <ChevronRight
                    class="quick-arrow"
                    :size="15"
                    aria-hidden="true"
                  />
                </button>
              </div>
            </section>
            <div class="attention-layout">
              <section v-reveal class="panel today-list">
                <div class="panel-header">
                  <h3>
                    今日关注<small>{{ taskList.length }} 项提醒</small>
                  </h3>
                  <span>用细心，照见需要</span>
                </div>
                <div class="panel-body">
                  <button
                    v-for="(t, i) in taskList"
                    :key="i"
                    class="task-row"
                    style="width: 100%; text-align: left"
                    @click="go(t.section, t.tab)"
                  >
                    <div class="task-symbol">
                      <ClipboardCheck :size="17" />
                    </div>
                    <div>
                      <strong>{{ t.title }}</strong
                      ><small>{{ t.sub }}</small>
                    </div>
                    <span class="badge amber">{{ t.label }}</span>
                  </button>
                  <div v-if="!taskList.length" class="empty">
                    <CareScene class="empty-scene" variant="care" />
                    今日暂无待处理提醒，继续用心守护。
                  </div>
                </div>
              </section>
              <aside v-reveal="55" class="slow-living-card">
                <div class="slow-living-copy">
                  <div class="eyebrow">MOMENTS THAT MATTER</div>
                  <h3>关怀藏在细节里，<br />温暖落在日常中。</h3>
                  <p>一杯温茶，一次倾听，<br />都是值得被认真对待的好时光。</p>
                </div>
                <CareScene variant="reading" />
              </aside>
            </div>
          </template>

          <!-- 膳食管理独立组件 -->
          <Meals
            v-else-if="section === 'meals'"
            :state="state"
            :is-admin="isAdmin"
            @refresh="refresh"
            @message="message"
          />
          <!-- 通用业务列表模块（客户/床位/护理/管家/用户等） -->
          <section v-else class="panel records-panel">
            <div v-if="moduleGuides[section]" class="module-ribbon">
              <span class="module-ribbon-icon"
                ><component
                  :is="currentNav.icon"
                  :size="26"
                  :stroke-width="1.4"
              /></span>
              <div class="module-ribbon-copy">
                <strong>{{ moduleGuides[section][0] }}</strong>
                <p>{{ moduleGuides[section][1] }}</p>
              </div>
              <div
                v-if="section === 'steward' && isAdmin"
                class="section-summaries"
              >
                <span
                  ><b>{{
                    state.users.filter((u) => u.role === "CARE").length
                  }}</b
                  >位管家</span
                ><span
                  ><b>{{ activeCustomers.filter((c) => !c.userId).length }}</b
                  >位待分配</span
                >
              </div>
              <CareScene
                class="module-ribbon-art"
                :variant="
                  section === 'steward' || section === 'nursing'
                    ? 'care'
                    : 'garden'
                "
              />
            </div>
            <div v-if="visibleTabs.length" class="tabs">
              <button
                v-for="t in visibleTabs"
                :key="t[0]"
                :class="{ active: tab === t[0] }"
                @click="changeTab(t[0])"
              >
                {{ t[1] }}
              </button>
            </div>
            <template v-if="section === 'beds' && tab === 'map'">
              <div class="beds-head">
                <div class="floor-tabs">
                  <button
                    v-for="f in floors"
                    :key="f"
                    :class="{ active: floor === f }"
                    @click="floor = f"
                  >
                    {{ f.replace("F", "") }} 楼
                  </button>
                </div>
                <div class="bed-legend">
                  <span
                    ><i></i>空闲
                    {{
                      state.beds.filter((b) => b.status === "空闲").length
                    }}</span
                  ><span
                    ><i></i>有人
                    {{
                      state.beds.filter((b) => b.status === "有人").length
                    }}</span
                  ><span
                    ><i style="background: #f3dfb3; border-color: #e0c992"></i
                    >外出
                    {{
                      state.beds.filter((b) => b.status === "外出").length
                    }}</span
                  >
                </div>
              </div>
              <div :key="floor" class="rooms-grid">
                <div
                  v-for="([room, beds], index) in roomGroups"
                  :key="room"
                  v-reveal="(index % 3) * 45"
                  class="room-card"
                >
                  <div class="room-label">
                    <strong>{{ room }} 房间</strong><span>温馨双人间</span>
                  </div>
                  <div class="room-beds">
                    <button
                      v-for="b in beds"
                      :key="b.id"
                      class="bed-tile"
                      :class="{
                        occupied: b.status !== '空闲',
                        away: b.status === '外出',
                      }"
                      @click="bedDetail(b)"
                    >
                      <BedDouble :size="26" :stroke-width="1.4" />
                      <strong>{{ b.bedNo }}</strong
                      ><span>{{
                        activeCustomers.find((c) => c.bedId === b.id)
                          ?.customerName || "待入住"
                      }}</span
                      ><small>{{ b.status }}</small>
                    </button>
                  </div>
                </div>
              </div>
            </template>
            <template v-else-if="table">
              <form class="filterbar" @submit.prevent="submitSearch">
                <label class="search-box"
                  ><span>关键词查询</span
                  ><input
                    v-model="query"
                    type="search"
                    :placeholder="
                      [
                        'customers',
                        'assignments',
                        'daily',
                        'customerCare',
                      ].includes(tab)
                        ? '搜索客户姓名、床位或管家'
                        : '搜索姓名、项目或相关内容'
                    " /></label
                ><label v-if="statusOptions.length"
                  ><span>状态筛选</span
                  ><select v-model="statusFilter">
                    <option value="">全部状态</option>
                    <option v-for="s in statusOptions" :key="s">{{ s }}</option>
                  </select></label
                ><label v-if="tab === 'assignments'"
                  ><span>健康管家</span
                  ><select v-model="caregiverFilter">
                    <option value="">全部管家</option>
                    <option value="unassigned">未分配管家</option>
                    <option
                      v-for="u in state.users.filter((u) => u.role === 'CARE')"
                      :key="u.id"
                      :value="u.id"
                    >
                      {{ u.nickname }}
                    </option>
                  </select></label
                ><label
                  v-if="
                    [
                      'services',
                      'careRecords',
                      'outings',
                      'checkouts',
                      'bedHistory',
                    ].includes(tab)
                  "
                  ><span>服务客户</span
                  ><select v-model="customerFilter">
                    <option value="">全部客户</option>
                    <option
                      v-for="c in state.customers"
                      :key="c.id"
                      :value="c.id"
                    >
                      {{ c.customerName }}
                    </option>
                  </select></label
                >
                <button class="primary" type="submit">
                  <Search :size="14" />
                  查询
                </button>
                <button
                  class="secondary"
                  type="button"
                  @click="
                    query = '';
                    statusFilter = '';
                    customerFilter = '';
                    caregiverFilter = '';
                  "
                >
                  重置
                </button>
                <button
                  class="icon-button"
                  type="button"
                  title="导出当前筛选结果"
                  :disabled="exporting"
                  @click="exportRows"
                >
                  <Download :size="16" />
                </button>
              </form>
              <div
                v-if="['services', 'customerCare', 'daily'].includes(tab)"
                class="inline-notice"
              >
                <Info :size="14" />
                {{
                  tab === "services"
                    ? "余量不足 10 次或到期不足 10 天的服务会显示提醒，重复项目请使用续费。"
                    : tab === "customerCare"
                      ? "移除或更换护理级别时，将同步移除原级别关联的已购服务。"
                      : "选择已购买且有效的护理服务录入，保存后会自动扣减服务次数。"
                }}
              </div>
              <div :key="tab" class="table-scroll">
                <table>
                  <thead>
                    <tr>
                      <th v-for="[, label] in table.columns" :key="label">
                        {{ label }}
                      </th>
                      <th style="text-align: right">操作</th>
                    </tr>
                  </thead>
                  <tbody>
                    <tr
                      v-for="(row, index) in pageRows"
                      :key="row.id"
                      v-reveal="(index % 4) * 24"
                    >
                      <td
                        v-for="([key], i) in table.columns"
                        :key="key"
                        :class="{ 'name-cell': i === 0 }"
                      >
                        <span
                          v-if="key === 'customerName' || key === 'nickname'"
                          class="avatar"
                          >{{ String(row[key]).slice(-1) }}</span
                        ><span
                          v-if="badgeKeys.includes(key)"
                          class="badge"
                          :class="badgeClass(value(row, key))"
                          >{{ value(row, key) }}</span
                        ><span
                          v-else-if="key === 'itemSummary'"
                          class="wrap-cell"
                          >{{ value(row, key) }}</span
                        ><span v-else>{{ value(row, key) }}</span>
                      </td>
                      <td>
                        <div class="actions" style="justify-content: flex-end">
                          <template v-if="tab === 'customers'">
                            <button class="link" @click="detail(row)">
                              详情
                            </button>
                            <button
                              v-if="isAdmin"
                              class="link"
                              @click="open('customers', row)"
                            >
                              修改
                            </button>
                            <button
                              v-if="isAdmin && row.status !== '退住'"
                              class="link"
                              @click="open('transfer', row)"
                            >
                              调床
                            </button>
                            <button
                              v-if="isAdmin"
                              class="link danger"
                              @click="askDelete(row, 'customers')"
                            >
                              删除
                            </button>
                          </template>
                          <template
                            v-else-if="['outings', 'checkouts'].includes(tab)"
                          >
                            <button
                              class="link"
                              @click="
                                open('application', row, { collection: tab })
                              "
                            >
                              详情
                            </button>
                            <button
                              v-if="Number(row.auditStatus) === 0 && isAdmin"
                              class="link"
                              @click="
                                open('approval', row, { collection: tab })
                              "
                            >
                              审批
                            </button>
                            <button
                              v-if="
                                Number(row.auditStatus) === 0 &&
                                (isAdmin || row.createdBy === user.id)
                              "
                              class="link danger"
                              @click="askDelete(row, tab)"
                            >
                              撤回
                            </button>
                            <button
                              v-if="
                                tab === 'outings' &&
                                Number(row.auditStatus) === 1 &&
                                !row.actualReturnTime
                              "
                              class="link"
                              @click="open('return', row)"
                            >
                              回院登记
                            </button>
                          </template>
                          <template
                            v-else-if="
                              ['careItems', 'careLevels'].includes(tab) ||
                              section === 'users'
                            "
                          >
                            <button
                              v-if="isAdmin"
                              class="link"
                              @click="
                                open(section === 'users' ? 'users' : tab, row)
                              "
                            >
                              {{
                                tab === "careLevels" ? "修改 / 配置" : "修改"
                              }}
                            </button>
                            <button
                              v-if="
                                isAdmin &&
                                !(section === 'users' && row.id === user.id)
                              "
                              class="link danger"
                              @click="askDelete(row, table.api)"
                            >
                              删除
                            </button>
                          </template>
                          <template v-else-if="tab === 'customerCare'">
                            <button
                              class="link"
                              @click="open('customerLevel', row)"
                            >
                              设置级别
                            </button>
                            <button class="link" @click="open('buy', row)">
                              购买服务
                            </button>
                            <button
                              class="link"
                              @click="
                                go('steward', 'services');
                                customerFilter = String(row.id);
                              "
                            >
                              已购服务
                            </button>
                          </template>
                          <template v-else-if="tab === 'assignments'">
                            <button class="link" @click="open('assign', row)">
                              {{ row.userId ? "更换 / 移除管家" : "分配管家" }}
                            </button>
                            <button class="link" @click="detail(row)">
                              详情
                            </button>
                          </template>
                          <template v-else-if="tab === 'services'">
                            <button
                              v-if="isAdmin"
                              class="link"
                              @click="open('renew', row)"
                            >
                              续费
                            </button>
                            <button
                              class="link"
                              @click="open('record', row, { service: row })"
                            >
                              录入护理
                            </button>
                            <button
                              v-if="isAdmin"
                              class="link danger"
                              @click="askDelete(row, 'services')"
                            >
                              移除
                            </button>
                          </template>
                          <template v-else-if="tab === 'daily'">
                            <button class="link" @click="open('record', row)">
                              录入护理
                            </button>
                            <button
                              class="link"
                              @click="
                                go('nursing', 'careRecords');
                                customerFilter = String(row.id);
                              "
                            >
                              查看记录
                            </button>
                          </template>
                          <template v-else-if="tab === 'careRecords'">
                            <button
                              class="link"
                              @click="open('recordDetail', row)"
                            >
                              详情
                            </button>
                            <button
                              v-if="isAdmin"
                              class="link danger"
                              @click="askDelete(row, 'care-records')"
                            >
                              删除
                            </button>
                          </template>
                          <template v-else-if="tab === 'bedHistory'">
                            <button
                              class="link"
                              @click="open('bedHistory', row)"
                            >
                              修改结束日
                            </button>
                            <button
                              v-if="!row.active"
                              class="link danger"
                              @click="askDelete(row, 'bed-history')"
                            >
                              移除历史
                            </button>
                          </template>
                        </div>
                      </td>
                    </tr>
                  </tbody>
                </table>
                <div v-if="!pageRows.length" class="empty">
                  <CareScene class="empty-scene" variant="garden" />
                  {{
                    tableLoading
                      ? "正在加载资料…"
                      : tableError || "暂无符合条件的记录"
                  }}<br v-if="!tableLoading && !tableError" /><span
                    v-if="!tableLoading && !tableError"
                    style="font-size: 12px"
                    >可以调整筛选条件，或新增一条记录。</span
                  >
                </div>
              </div>
              <div class="table-footer">
                <span>共 {{ totalRows }} 条记录 · 每页 8 条</span>
                <div class="pagination">
                  <button
                    :disabled="page <= 1 || tableLoading"
                    title="上一页"
                    @click="page--"
                  >
                    <ChevronLeft :size="13" />
                  </button>
                  <button class="current">{{ page }}</button>
                  <span>/ {{ pageCount }}</span>
                  <button
                    :disabled="page >= pageCount || tableLoading"
                    title="下一页"
                    @click="page++"
                  >
                    <ChevronRight :size="13" />
                  </button>
                </div>
              </div>
            </template>
          </section>
        </div>
        <footer class="footer">
          东软颐养中心 · 智慧康养管理平台<span class="footer-dot">·</span
          >以专业守护，让颐养有温度
        </footer>
      </main>
    </div>
  </div>

  <!-- 通用弹窗：表单 / 详情 / 删除确认 / 退出登录 -->
  <Transition name="surface-dialog">
    <div
      v-if="modal"
      class="modal-backdrop motion-dialog"
      @mousedown.self="closeModal"
    >
      <section
        v-dialog-focus="{
          close: closeModal,
          kind: modal.kind,
          error: modalError,
        }"
        class="modal"
        :role="modal.kind === 'delete' ? 'alertdialog' : 'dialog'"
        aria-modal="true"
        tabindex="-1"
        :aria-describedby="
          modalError
            ? 'workspace-dialog-error'
            : modal.kind === 'delete'
              ? 'workspace-delete-question'
              : undefined
        "
        :aria-label="modalTitle || '确认退出'"
      >
        <div class="modal-header">
          <h2>{{ modal.kind === "logout" ? "退出登录" : modalTitle }}</h2>
          <button class="icon-button" title="关闭弹窗" @click="closeModal">
            <X :size="18" />
          </button>
        </div>
        <form
          v-if="modalFields.length || modal.kind === 'delete'"
          @submit.prevent="save"
        >
          <div class="modal-content">
            <div
              v-if="modalError"
              id="workspace-dialog-error"
              class="modal-error"
              role="alert"
              tabindex="-1"
              data-dialog-error
            >
              {{ modalError }}
            </div>
            <p
              v-if="modal.kind === 'delete'"
              id="workspace-delete-question"
              class="form-help"
              style="font-size: 15px; color: #506e59"
            >
              确认{{
                ["outings", "checkouts"].includes(modal.collection)
                  ? "撤回这条待审批申请"
                  : "移除这条记录"
              }}？此操作会保存到数据库，请确认后继续。
            </p>
            <p v-if="modal.kind === 'assign'" class="form-help">
              为
              {{
                modal.row.customerName
              }}
              分配健康管家；选择“未设置”可移除当前管家。
            </p>
            <p v-if="modal.kind === 'customerLevel'" class="form-help">
              设置
              {{
                modal.row.customerName
              }}
              的护理级别。更换或移除级别会同步移除原级别关联服务。
            </p>
            <p v-if="modal.kind === 'renew'" class="form-help">
              {{ customerName(modal.row.customerId) }} ·
              {{ itemName(modal.row.itemId) }}，当前剩余
              {{ modal.row.nurseNumber }} 次。
            </p>
            <div class="form-grid">
              <label
                v-for="field in modalFields"
                :key="field.key"
                class="field"
                :class="{ full: field.full }"
                ><span
                  >{{ field.label }}
                  <em
                    v-if="
                      field.required &&
                      !(
                        modal.kind === 'users' &&
                        modal.row &&
                        field.key === 'password'
                      )
                    "
                    class="required"
                    >*</em
                  ></span
                ><select
                  v-if="field.type === 'select'"
                  v-model="form[field.key]"
                  :required="field.required"
                >
                  <option value="">
                    {{ field.required ? "请选择" : "未设置" }}
                  </option>
                  <option
                    v-for="o in optionList(field)"
                    :key="String(o.value)"
                    :value="o.value"
                  >
                    {{ o.label }}
                  </option></select
                ><textarea
                  v-else-if="field.type === 'textarea'"
                  v-model="form[field.key]"
                  :required="field.required"
                  :placeholder="`请输入${field.label}`" />
                <div
                  v-else-if="field.type === 'checkboxes'"
                  class="checkbox-grid"
                >
                  <label v-for="o in optionList(field)" :key="o.value"
                    ><input
                      type="checkbox"
                      v-model="form[field.key]"
                      :value="o.value"
                    />{{ o.label }}</label
                  ><span v-if="!optionList(field).length" class="muted"
                    >暂无可选项目，请先创建启用的护理项目。</span
                  >
                </div>
                <input
                  v-else
                  v-model="form[field.key]"
                  :type="field.type"
                  :min="field.min"
                  :max="field.max"
                  :step="field.step"
                  :maxlength="field.maxLength"
                  :required="
                    field.required &&
                    !(
                      modal.kind === 'users' &&
                      modal.row &&
                      field.key === 'password'
                    )
                  "
                  :placeholder="
                    field.key === 'password' && modal.row
                      ? '留空保留原密码'
                      : `请输入${field.label}`
                  "
              /></label>
            </div>
          </div>
          <div class="modal-footer">
            <button
              class="secondary"
              type="button"
              :data-dialog-initial="modal.kind === 'delete' ? '' : undefined"
              @click="closeModal"
            >
              取消
            </button>
            <button class="primary" :disabled="busy" type="submit">
              <LoaderCircle v-if="busy" class="spinning" :size="15" />
              {{
                busy
                  ? "正在保存…"
                  : modal.kind === "delete"
                    ? "确认移除"
                    : "确认保存"
              }}
            </button>
          </div>
        </form>
        <template v-else-if="modal.kind === 'detail'">
          <div class="modal-content">
            <div class="detail-banner">
              <div class="avatar">{{ modal.row.customerName.slice(-1) }}</div>
              <div>
                <h3>{{ modal.row.customerName }}</h3>
                <p>
                  {{ modal.row.customerSex }} · {{ modal.row.customerAge }}岁 ·
                  {{ bedName(modal.row.bedId) }} ·
                  {{ levelName(modal.row.levelId) }}
                </p>
              </div>
              <span class="badge" style="margin-left: auto">{{
                modal.row.status
              }}</span>
            </div>
            <div class="detail-grid">
              <div v-for="[key, label] in infoFields" :key="key">
                <label>{{ label }}</label>
                <p>{{ modal.row[key] || "未填写" }}</p>
              </div>
              <div>
                <label>健康管家</label>
                <p>{{ caregiverName(modal.row.userId) }}</p>
              </div>
            </div>
          </div>
          <div class="modal-footer">
            <button class="primary" @click="closeModal">我知道了</button>
          </div>
        </template>
        <template v-else-if="modal.kind === 'bedDetail'">
          <div class="modal-content">
            <div class="detail-banner">
              <BedDouble :size="35" :stroke-width="1.3" />
              <div>
                <h3>{{ modal.row.roomNo }} · {{ modal.row.bedNo }}</h3>
                <p>
                  {{ String(modal.row.floor).replace("F", "") }}楼 · 温馨双人间
                </p>
              </div>
              <span
                class="badge"
                :class="badgeClass(modal.row.status)"
                style="margin-left: auto"
                >{{ modal.row.status }}</span
              >
            </div>
            <div v-if="modal.customer" class="detail-grid">
              <div>
                <label>入住客户</label>
                <p>{{ modal.customer.customerName }}</p>
              </div>
              <div>
                <label>护理级别</label>
                <p>{{ levelName(modal.customer.levelId) }}</p>
              </div>
              <div>
                <label>入住日期</label>
                <p>{{ modal.customer.checkinDate }}</p>
              </div>
              <div>
                <label>合同到期</label>
                <p>{{ modal.customer.expirationDate }}</p>
              </div>
              <div>
                <label>健康管家</label>
                <p>{{ caregiverName(modal.customer.userId) }}</p>
              </div>
              <div>
                <label>联系电话</label>
                <p>{{ modal.customer.contactTel }}</p>
              </div>
            </div>
            <div v-else class="empty">
              这张床位正静候新的相遇。<br />可通过“客户管理 →
              新增入住”办理登记。
            </div>
          </div>
          <div class="modal-footer">
            <button class="secondary" @click="closeModal">关闭</button>
            <button
              v-if="modal.customer && isAdmin"
              class="primary"
              @click="open('transfer', modal.customer)"
            >
              调换床位
            </button>
            <button
              v-if="!modal.customer && isAdmin"
              class="primary"
              @click="checkinBed"
            >
              办理入住
            </button>
          </div>
        </template>
        <template v-else-if="modal.kind === 'application'">
          <div class="modal-content">
            <div class="detail-banner">
              <ClipboardCheck :size="30" />
              <div>
                <h3>{{ customerName(modal.row.customerId) }}</h3>
                <p>
                  {{
                    modal.collection === "outings" ? "外出申请" : "退住申请"
                  }}
                  · {{ value(modal.row, "auditStatus") }}
                </p>
              </div>
            </div>
            <div class="detail-grid">
              <div
                v-for="field in forms[modal.collection].filter(
                  (f) => f.key !== 'customerId',
                )"
                :key="field.key"
              >
                <label>{{ field.label }}</label>
                <p>
                  {{
                    modal.row[field.key]?.replace?.("T", " ") ||
                    modal.row[field.key] ||
                    "—"
                  }}
                </p>
              </div>
              <div>
                <label>审批人</label>
                <p>{{ modal.row.auditPerson || "—" }}</p>
              </div>
              <div>
                <label>审批时间</label>
                <p>{{ modal.row.auditTime?.replace("T", " ") || "—" }}</p>
              </div>
              <div v-if="modal.row.actualReturnTime">
                <label>实际回院时间</label>
                <p>{{ modal.row.actualReturnTime.replace("T", " ") }}</p>
              </div>
            </div>
          </div>
          <div class="modal-footer">
            <button class="primary" @click="closeModal">关闭</button>
          </div>
        </template>
        <template v-else-if="modal.kind === 'recordDetail'">
          <div class="modal-content">
            <div class="detail-banner">
              <HeartPulse :size="32" />
              <div>
                <h3>{{ value(modal.row, "customer") }}</h3>
                <p>
                  {{ value(modal.row, "item") }} ·
                  {{ modal.row.nursingCount }} 次
                </p>
              </div>
            </div>
            <div class="detail-grid">
              <div>
                <label>护理时间</label>
                <p>{{ modal.row.nursingTime.replace("T", " ") }}</p>
              </div>
              <div>
                <label>护理人员</label>
                <p>{{ value(modal.row, "caregiver") }}</p>
              </div>
              <div style="grid-column: 1/-1">
                <label>护理内容</label>
                <p>{{ modal.row.nursingContent }}</p>
              </div>
            </div>
          </div>
          <div class="modal-footer">
            <button class="primary" @click="closeModal">关闭</button>
          </div>
        </template>
        <template v-else-if="modal.kind === 'logout'">
          <div class="modal-content">
            <p>确认退出当前账号？所有已保存的数据会保留。</p>
          </div>
          <div class="modal-footer">
            <button class="secondary" data-dialog-initial @click="closeModal">
              取消
            </button>
            <button class="primary" @click="logout">退出登录</button>
          </div>
        </template>
      </section>
    </div>
  </Transition>
</template>

<style scoped>
.notification-pop {
  position: absolute;
  right: 35px;
  top: 72px;
  width: 370px;
  max-width: 90vw;
  z-index: 40;
  box-shadow: 0 15px 50px #173c2920;
}

.occupancy-note {
  text-align: center;
  font-size: 11px;
  color: #a0afa1;
  padding-bottom: 2px;
}

.floor-tabs {
  display: flex;
  gap: 8px;
}

.floor-tabs button {
  padding: 8px 17px;
  border: 1px solid #e3ece2;
  border-radius: 6px;
  font-size: 12px;
  color: #94a78f;
}

.floor-tabs button.active {
  color: var(--green);
  border-color: #b3d0b9;
  background: #edf5ed;
}

.bed-tile small {
  display: block;
  margin-top: 7px;
  font-size: 10px;
  opacity: 0.7;
}

.bed-tile.away {
  background: #fcf8ee;
  border-color: #eadbb8;
  color: #b5a16a;
}

.inline-notice {
  margin: 18px 24px 0;
  padding: 11px 14px;
  background: #f3f8f2;
  border-radius: 6px;
  font-size: 12px;
  color: #8a9f89;
  display: flex;
  align-items: center;
  gap: 8px;
}

.inline-notice + .table-scroll {
  margin-top: 16px;
}

.required {
  font-style: normal;
  color: #bb806b;
}

.checkbox-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 12px;
  padding: 13px;
  background: #f8faf7;
  border: 1px solid #e5ede2;
  border-radius: 8px;
  font-size: 13px;
}

.checkbox-grid label {
  display: flex;
  gap: 8px;
  align-items: center;
}

.checkbox-grid input {
  width: 15px;
  height: 15px;
  accent-color: var(--green);
}

.wrap-cell {
  white-space: normal;
  line-height: 1.8;
  display: block;
  max-width: 420px;
}

.footer-dot {
  margin: 0 10px;
}

.spinning {
  animation: spin 1s linear infinite;
}

@keyframes spin {
  to {
    transform: rotate(360deg);
  }
}
</style>
