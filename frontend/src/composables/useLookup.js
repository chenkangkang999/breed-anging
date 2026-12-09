/**
 * 展示辅助函数：把 id 翻译成名称、把原始值渲染成展示文案。
 * 全部是无状态的纯读取逻辑，集中管理以保持视图组件精简。
 */
import { state, user } from "./useAppState";

/** 今天的日期字符串（YYYY-MM-DD）。 */
export const today = () => {
  const d = new Date();
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}-${String(d.getDate()).padStart(2, "0")}`;
};
/** 当前的本地日期时间字符串（YYYY-MM-DDTHH:mm）。 */
export const localDateTime = () => {
  const d = new Date();
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}-${String(d.getDate()).padStart(2, "0")}T${String(d.getHours()).padStart(2, "0")}:${String(d.getMinutes()).padStart(2, "0")}`;
};
/** N 天后的日期字符串。 */
export const datePlus = (days = 365) => {
  const d = new Date();
  d.setDate(d.getDate() + days);
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}-${String(d.getDate()).padStart(2, "0")}`;
};

/** 在业务数据中按 id 查找一条记录。 */
export const find = (key, id) =>
  state.value[key]?.find((x) => Number(x.id) === Number(id));

/** id -> 客户姓名。 */
export const customerName = (id) =>
  find("customers", id)?.customerName || "已归档客户";
/** id -> 护理项目名称。 */
export const itemName = (id) =>
  find("careItems", id)?.nursingName || "已归档项目";
/** id -> 床位号（房间 / 床位）。 */
export const bedName = (id) => {
  const b = find("beds", id);
  return b ? `${b.roomNo} / ${b.bedNo}` : "—";
};
/** id -> 护理级别名称。 */
export const levelName = (id) =>
  find("careLevels", id)?.levelName || "未设置";
/** id -> 管家昵称（当前用户自身优先）。 */
export const caregiverName = (id) =>
  find("users", id)?.nickname ||
  (user.value?.id === id ? user.value.nickname : "未分配");

/** 计算服务的状态标签（正常 / 即将到期 / 余量不足 / 次数用尽 / 已到期）。 */
export function serviceStatus(s) {
  if (s.maturityTime < today()) return "已到期";
  if (Number(s.nurseNumber) <= 0) return "次数用尽";
  if (Number(s.nurseNumber) < 10) return "余量不足";
  if (s.maturityTime <= datePlus(10)) return "即将到期";
  return "正常服务";
}

/** 把行数据按列 key 渲染成展示文本（关联对象、日期、状态等）。 */
export function value(row, key) {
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

/** 需要以徽章形式展示的状态列。 */
export const badgeKeys = [
  "status",
  "levelStatus",
  "auditStatus",
  "active",
  "role",
  "serviceStatus",
];

/** 根据状态值返回对应的徽章颜色类名。 */
export function badgeClass(v) {
  if (["待审批", "外出", "保留床位", "即将到期", "余量不足"].includes(v))
    return "amber";
  if (["已拒绝", "停用", "已到期", "次数用尽", "退住"].includes(v))
    return "red";
  if (["管理员", "已结束"].includes(v)) return "blue";
  return "";
}

/** 客户详情弹窗的信息字段。 */
export const infoFields = [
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

/** 各模块顶部的引导文案。 */
export const moduleGuides = {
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

/** 取回全部辅助函数（便于组件解构使用）。 */
export function useLookup() {
  return {
    today,
    localDateTime,
    datePlus,
    find,
    customerName,
    itemName,
    bedName,
    levelName,
    caregiverName,
    serviceStatus,
    value,
    badgeKeys,
    badgeClass,
    infoFields,
    moduleGuides,
  };
}
