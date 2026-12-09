/**
 * 工作台概览：统计卡片、入住趋势图、待办提醒等派生数据。
 * 只做「读」与「算」，不直接发起写操作。
 */
import { computed } from "vue";
import {
  Users,
  BedDouble,
  HeartPulse,
  ClipboardCheck,
} from "lucide-vue-next";
import { state, isAdmin } from "./useAppState";
import { customerName, itemName, serviceStatus } from "./useLookup";
import { floors } from "./useBedsMap";

/** 需要关注的服务（非「正常服务」状态）。 */
export const nearServices = computed(() =>
  state.value.services.filter((x) => serviceStatus(x) !== "正常服务"),
);

/** 工作台顶部统计卡片数据。 */
export const stats = computed(() => [
  {
    title: isAdmin.value ? "在住长者" : "我的服务客户",
    value: state.value.customers.filter((c) => c.status !== "退住").length,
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
    value: [...state.value.outings, ...state.value.checkouts].filter(
      (x) => Number(x.auditStatus) === 0,
    ).length,
    unit: "项",
    note: isAdmin.value ? "外出与退住申请等待处理" : "申请处理进度实时可查",
    icon: ClipboardCheck,
  },
]);

/** 床位使用率。 */
export const occupancy = computed(() =>
  state.value.beds.length
    ? Math.round(
        (state.value.beds.filter((x) => x.status !== "空闲").length /
          state.value.beds.length) *
          100,
      )
    : 0,
);

/** 近六个月月份标签。 */
export const chartMonths = computed(() =>
  Array.from({ length: 6 }, (_, i) => {
    const d = new Date();
    d.setMonth(d.getMonth() - 5 + i);
    return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}`;
  }),
);
export const chartCounts = computed(() =>
  chartMonths.value.map(
    (m) =>
      state.value.customers.filter((c) => c.checkinDate?.startsWith(m)).length,
  ),
);
export const chartOuts = computed(() =>
  chartMonths.value.map(
    (m) =>
      state.value.checkouts.filter(
        (c) => c.retreatTime?.startsWith(m) && Number(c.auditStatus) === 1,
      ).length,
  ),
);
export const chartMax = computed(() =>
  Math.max(4, ...chartCounts.value, ...chartOuts.value),
);
/** 把一组月度数据换算成折线图的 SVG 坐标串。 */
export const chartPoints = (counts) =>
  counts
    .map((v, i) => `${i * 100},${120 - (v / chartMax.value) * 105}`)
    .join(" ");

/** 今日待办 / 服务提醒列表。 */
export const taskList = computed(() =>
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

/** 取回概览数据。 */
export function useOverview() {
  return {
    nearServices,
    stats,
    occupancy,
    floors,
    chartMonths,
    chartCounts,
    chartOuts,
    chartMax,
    chartPoints,
    taskList,
  };
}
