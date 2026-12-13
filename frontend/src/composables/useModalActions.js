/**
 * 弹窗动作层：表单初始化、下拉选项、保存提交三类逻辑。
 *
 * <p>这里每个业务功能对应一个显式函数（如 initCustomer / saveTransfer /
 * emptyBedOptions），供 useModal.js 按弹窗类型调用，避免把所有功能塞进
 * 一个大函数里用 if/else 分发，让每个功能「一查就找到、一讲就明白」。
 */
import { forms } from "../config";
import { state, activeCustomers } from "./useAppState";
import { api } from "./useApi";
import { today, localDateTime, datePlus, find, itemName, bedName } from "./useLookup";

// ---------- 打开弹窗：按功能初始化表单 ----------

/** 遍历表单字段配置，生成通用默认值（default / 日期 / 日期时间）。 */
function baseDefaults(kind) {
  const data = {};
  for (const field of forms[kind] || []) {
    data[field.key] = field.default ?? (field.type === "checkboxes" ? [] : "");
    if (field.type === "date" && field.key !== "birthday") data[field.key] = today();
    if (field.type === "datetime-local") data[field.key] = localDateTime();
  }
  return data;
}

/** 编辑场景：把原记录回填进默认表单。 */
function fillRow(data, row) {
  if (row) Object.assign(data, JSON.parse(JSON.stringify(row)));
  return data;
}

/** 客户档案表单：默认合同一年到期。 */
function initCustomer(row) {
  const data = baseDefaults("customers");
  data.expirationDate = datePlus();
  return fillRow(data, row);
}

/** 用户账号表单：编辑时密码留空表示不修改。 */
function initUser(row) {
  const data = baseDefaults("users");
  if (row) data.password = "";
  const filled = fillRow(data, row);
  filled.password = "";
  return filled;
}

/** 护理项目 / 护理级别 / 床位历史表单：编辑时回填原记录。 */
function initEditable(kind, row) {
  return fillRow(baseDefaults(kind), row);
}

/** 购买服务表单：默认到期一年后；从客户行进入时预填客户与级别。 */
function initBuy(row) {
  const data = baseDefaults("buy");
  data.expirationDate = data.maturityTime = datePlus();
  if (row) data.customerId = row.customerId || row.id;
  if (row) data.levelId = row.levelId || "";
  return data;
}

/** 续费表单：到期日默认为「原到期日（或今天）再加一年」。 */
function initRenew(row) {
  const data = baseDefaults("renew");
  data.expirationDate = data.maturityTime = datePlus();
  const renewed = new Date(
    (row.maturityTime > today() ? row.maturityTime : today()) + "T12:00:00",
  );
  renewed.setFullYear(renewed.getFullYear() + 1);
  data.maturityTime = renewed.toLocaleDateString("en-CA");
  return data;
}

/** 录入护理表单：从客户行进入时预填客户，从服务行进入时预填服务。 */
function initRecord(row, extra) {
  const data = baseDefaults("record");
  if (row) data.customerId = row.customerId || row.id;
  if (extra.service) data.serviceId = extra.service.id;
  return data;
}

/** 按弹窗类型初始化表单，一个业务功能一个函数。 */
export function initForm(kind, row = null, extra = {}) {
  switch (kind) {
    case "customers":
      return initCustomer(row);
    case "careItems":
    case "careLevels":
    case "bedHistory":
      return initEditable(kind, row);
    case "users":
      return initUser(row);
    case "transfer":
      return { bedId: "" };
    case "assign":
      return { caregiverId: row?.userId || "" };
    case "customerLevel":
      return { levelId: row?.levelId || "" };
    case "buy":
      return initBuy(row);
    case "renew":
      return initRenew(row);
    case "record":
      return initRecord(row, extra);
    default:
      return {}; // 详情 / 删除确认 / 审批等弹窗无需表单数据
  }
}

// ---------- 下拉选项：按数据源生成 ----------

/** 静态选项：字段声明中直接写死的 options。 */
function staticOptions(field) {
  return field.options.map((x) =>
    typeof x === "object" ? x : { value: x, label: x },
  );
}

/** 空闲床位下拉。 */
function emptyBedOptions() {
  return state.value.beds
    .filter((b) => b.status === "空闲")
    .map((b) => ({
      value: b.id,
      label: `${String(b.floor).replace("F", "")}楼 · ${b.roomNo}房 ${b.bedNo}`,
    }));
}

/** 启用中的护理级别下拉。 */
function careLevelOptions() {
  return state.value.careLevels
    .filter((l) => l.levelStatus === "启用")
    .map((l) => ({ value: l.id, label: l.levelName }));
}

/** 健康管家下拉。 */
function caregiverOptions() {
  return state.value.users
    .filter((u) => u.role === "CARE")
    .map((u) => ({ value: u.id, label: u.nickname }));
}

/** 在住客户下拉。 */
function activeCustomerOptions() {
  return activeCustomers.value.map((c) => ({
    value: c.id,
    label: `${c.customerName} · ${bedName(c.bedId)}`,
  }));
}

/** 护理项目下拉：配置级别时保留已关联的停用项目。 */
function activeItemOptions(form, kind) {
  return state.value.careItems
    .filter(
      (i) =>
        i.status === "启用" ||
        (kind === "careLevels" && form.itemIds?.includes(i.id)),
    )
    .map((i) => ({
      value: i.id,
      label: `${i.nursingName}（¥${i.servicePrice}/次）`,
    }));
}

/** 当前客户可录入护理的有效服务下拉（未过期、有余额、项目启用）。 */
function availableServiceOptions(form) {
  return state.value.services
    .filter(
      (s) =>
        Number(s.customerId) === Number(form.customerId) &&
        s.maturityTime >= today() &&
        Number(s.nurseNumber) > 0 &&
        find("careItems", s.itemId)?.status === "启用",
    )
    .map((s) => ({
      value: s.id,
      label: `${itemName(s.itemId)} · 剩余${s.nurseNumber}次`,
    }));
}

/** 按客户当前级别购买时的级别选项（客户未设级别时为空）。 */
function customerLevelBuyOptions(form) {
  const level = find("careLevels", find("customers", form.customerId)?.levelId);
  return level && level.levelStatus === "启用"
    ? [{ value: level.id, label: level.levelName + " · 按级别购买" }]
    : [];
}

/** 购买服务时可选的启用项目（按级别购买时只显示该级别包含的项目）。 */
function buyItemOptions(form) {
  return state.value.careItems
    .filter(
      (i) =>
        i.status === "启用" &&
        (!form.levelId ||
          find("careLevels", form.levelId)?.itemIds?.includes(i.id)),
    )
    .map((i) => ({
      value: i.id,
      label: `${i.nursingName}（¥${i.servicePrice}/次）`,
    }));
}

/** 根据字段声明的数据源返回下拉 / 复选选项（每个数据源一个函数）。 */
export function optionsFor(field, form, kind) {
  if (field.options) return staticOptions(field);
  switch (field.source) {
    case "emptyBeds":
      return emptyBedOptions();
    case "levels":
      return careLevelOptions();
    case "caregivers":
      return caregiverOptions();
    case "activeCustomers":
      return activeCustomerOptions();
    case "activeItems":
      return activeItemOptions(form, kind);
    case "availableServices":
      return availableServiceOptions(form);
    case "customerLevelBuy":
      return customerLevelBuyOptions(form);
    case "buyItems":
      return buyItemOptions(form);
    default:
      return [];
  }
}

// ---------- 保存提交：按功能调用对应接口 ----------

/** 提交前整理数据：必填校验、数字字段转换、护理记录项目补全。 */
export function buildPayload(kind, row, data, fields) {
  for (const f of fields) {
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
  return data;
}

/** 表单类记录（客户 / 护理项目 / 护理级别 / 用户 / 床位历史）的新增与修改。 */
async function saveEntity(kind, row, data) {
  const endpoint = {
    customers: "customers",
    careItems: "care-items",
    careLevels: "care-levels",
    users: "users",
    bedHistory: "bed-history",
  }[kind];
  await api(
    `/${endpoint}${row ? `/${row.id}` : ""}`,
    row ? "PUT" : "POST",
    data,
  );
}

/** 删除确认：按集合名删除记录。 */
async function saveDelete(row, data, collection) {
  await api(`/${collection}/${row.id}`, "DELETE");
}

/** 调换床位。 */
async function saveTransfer(row, data) {
  await api(`/customers/${row.id}/transfer`, "POST", data);
}

/** 分配健康管家。 */
async function saveAssign(row, data) {
  await api(`/customers/${row.id}/assign`, "POST", data);
}

/** 设置客户护理级别。 */
async function saveCustomerLevel(row, data) {
  await api(`/customers/${row.id}/level`, "POST", data);
}

/** 购买护理服务（走批量接口，支持一次多选）。 */
async function saveBuy(row, data) {
  await api("/services/batch", "POST", data);
}

/** 续费护理服务。 */
async function saveRenew(row, data) {
  await api(`/services/${row.id}/renew`, "POST", data);
}

/** 录入日常护理记录。 */
async function saveRecord(row, data) {
  await api("/care-records", "POST", data);
}

/** 审批外出 / 退住申请。 */
async function saveApproval(row, data, collection) {
  await api(`/${collection}/${row.id}/approve`, "POST", data);
}

/** 提交外出 / 退住申请（健康管家或管理员；新申请提交后由管理员审批）。 */
async function saveApply(row, data, collection) {
  await api(`/${collection}`, "POST", data);
}

/** 登记外出客户回院。 */
async function saveReturn(row, data) {
  await api(`/outings/${row.id}/return`, "POST", data);
}

/** 弹窗类型 -> 保存处理函数：一个业务功能对应一个函数。 */
export const SAVE_ACTIONS = {
  delete: saveDelete,
  transfer: saveTransfer,
  assign: saveAssign,
  customerLevel: saveCustomerLevel,
  buy: saveBuy,
  renew: saveRenew,
  record: saveRecord,
  approval: saveApproval,
  return: saveReturn,
  outings: (row, data) => saveApply(row, data, "outings"),
  checkouts: (row, data) => saveApply(row, data, "checkouts"),
  customers: (row, data) => saveEntity("customers", row, data),
  careItems: (row, data) => saveEntity("careItems", row, data),
  careLevels: (row, data) => saveEntity("careLevels", row, data),
  users: (row, data) => saveEntity("users", row, data),
  bedHistory: (row, data) => saveEntity("bedHistory", row, data),
};
