/**
 * 通用弹窗：表单初始化、字段校验、保存 / 删除等写操作的统一入口。
 * 弹窗内容由 config.js 的 forms 元数据驱动渲染，减少重复模板代码。
 */
import { computed, nextTick, ref, watch } from "vue";
import { api, message, refresh } from "./useApi";
import {
  state,
  activeCustomers,
  modal,
} from "./useAppState";
import {
  today,
  localDateTime,
  datePlus,
  find,
  itemName,
  bedName,
} from "./useLookup";
import { go } from "./useNavigation";
import { forms, tables } from "../config";

/** 保存请求进行中。 */
export const busy = ref(false);
/** 弹窗内的错误提示。 */
export const modalError = ref("");
/** 表单数据（键值对）。 */
export const form = ref({});
/** 密码框明文开关（预留）。 */
export const showPassword = ref(false);

/** 当前弹窗需要渲染的表单字段（编辑客户时隐藏床位 / 管家 / 级别）。 */
export const modalFields = computed(() => {
  const kind = modal.value?.kind;
  let list = forms[kind] || [];
  if (kind === "customers" && modal.value.row)
    list = list.filter((f) => !["bedId", "userId", "levelId"].includes(f.key));
  return list;
});

/** 弹窗标题。 */
export const modalTitle = computed(() => {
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
export function optionList(field) {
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

// 选择客户后校验关联的服务 / 级别是否匹配，不匹配则清空。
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
// 购买服务时切换级别会清空已选项目。
watch(
  () => form.value.levelId,
  () => {
    if (modal.value?.kind === "buy") form.value.itemIds = [];
  },
);

/** 打开弹窗，并按表单配置初始化默认值。 */
export function open(kind, row = null, extra = {}) {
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
export function closeModal() {
  if (!busy.value) modal.value = null;
}

/** 保存弹窗数据：校验必填、类型转换后调用对应接口。 */
export async function save() {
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
export function askDelete(row, collection) {
  open("delete", row, { collection });
}

/** 打开客户详情弹窗。 */
export function detail(row) {
  open("detail", row);
}

/** 打开床位详情弹窗（附带当前入住客户）。 */
export function bedDetail(bed) {
  const customer = activeCustomers.value.find(
    (c) => Number(c.bedId) === Number(bed.id),
  );
  open("bedDetail", bed, { customer });
}

/** 从床位详情跳转到新增入住并预填床位。 */
export function checkinBed() {
  const bedId = modal.value.row.id;
  go("customers", "customers");
  open("customers");
  form.value.bedId = bedId;
}

/** 取回弹窗层的状态与操作。 */
export function useModal() {
  return {
    busy,
    modalError,
    form,
    showPassword,
    modalFields,
    modalTitle,
    optionList,
    open,
    closeModal,
    save,
    askDelete,
    detail,
    bedDetail,
    checkinBed,
  };
}
