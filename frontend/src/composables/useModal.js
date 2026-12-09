/**
 * 弹窗状态与入口：负责弹窗开关、表单状态、标题与字段装配。
 *
 * <p>「表单初始化 / 下拉选项 / 保存提交」的具体实现按业务功能拆在
 * useModalActions.js 中，本文件只做状态管理和动作分发，不再承载业务细节。
 */
import { computed, nextTick, ref, watch } from "vue";
import { message, refresh } from "./useApi";
import { activeCustomers, modal } from "./useAppState";
import { find } from "./useLookup";
import { go } from "./useNavigation";
import { forms, tables } from "../config";
import { initForm, optionsFor, buildPayload, SAVE_ACTIONS } from "./useModalActions";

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

/** 下拉 / 复选选项入口：按字段声明的数据源调用对应的生成函数。 */
export function optionList(field) {
  return optionsFor(field, form.value, modal.value?.kind);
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

/** 打开弹窗，并按业务功能初始化表单默认值。 */
export function open(kind, row = null, extra = {}) {
  modalError.value = "";
  busy.value = false;
  modal.value = { kind, row, ...extra };
  form.value = initForm(kind, row, extra);
}

/** 关闭弹窗（保存中不允许关闭）。 */
export function closeModal() {
  if (!busy.value) modal.value = null;
}

/** 保存弹窗数据：整理表单后调用对应业务功能的提交函数。 */
export async function save() {
  if (busy.value) return;
  busy.value = true;
  if (modalError.value) {
    modalError.value = "";
    await nextTick();
  }
  try {
    const { kind, row, collection } = modal.value;
    const data = buildPayload(kind, row, { ...form.value }, modalFields.value);
    const action = SAVE_ACTIONS[kind];
    if (!action) throw new Error("未知的弹窗类型");
    await action(row, data, collection);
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
