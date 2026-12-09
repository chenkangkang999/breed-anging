/**
 * 护理管理模块配置：护理项目、护理级别、客户护理设置、护理记录的列表列定义，
 * 以及护理项目 / 级别、购买服务、续费、护理记录录入的表单字段。
 */

/** 表单字段构造辅助函数：生成统一的字段配置对象（key/label/type/required + 扩展项）。 */
const f = (key, label, type = "text", required = false, extra = {}) => ({
  key,
  label,
  type,
  required,
  ...extra,
});

/** 护理管理模块的各业务表单字段配置。 */
export const forms = {
  careItems: [
    f("serialNumber", "项目编号", "text", true),
    f("nursingName", "项目名称", "text", true),
    f("servicePrice", "服务单价（元）", "number", true, { min: 0, step: 0.01 }),
    f("status", "项目状态", "select", true, {
      options: ["启用", "停用"],
      default: "启用",
    }),
    f("executionCycle", "执行周期", "text", true, { default: "每日" }),
    f("executionTimes", "每周期次数", "number", true, { min: 1, default: 1 }),
    f("message", "项目说明", "textarea", false, { full: true }),
  ],
  careLevels: [
    f("levelName", "护理级别名称", "text", true),
    f("levelStatus", "级别状态", "select", true, {
      options: ["启用", "停用"],
      default: "启用",
    }),
    f("itemIds", "关联护理项目", "checkboxes", false, {
      source: "activeItems",
      full: true,
    }),
  ],
  buy: [
    f("customerId", "客户", "select", true, { source: "activeCustomers" }),
    f("levelId", "所属护理级别（可选）", "select", false, {
      source: "customerLevelBuy",
    }),
    f("itemIds", "购买护理项目", "checkboxes", true, {
      source: "buyItems",
      full: true,
    }),
    f("nurseNumber", "每项购买数量", "number", true, { min: 1, default: 30 }),
    f("buyTime", "购买日期", "date", true),
    f("maturityTime", "到期日期", "date", true),
  ],
  renew: [
    f("nurseNumber", "新增购买次数", "number", true, { min: 1, default: 30 }),
    f("maturityTime", "续费到期日期", "date", true),
  ],
  record: [
    f("customerId", "服务客户", "select", true, { source: "activeCustomers" }),
    f("serviceId", "已购护理服务", "select", true, {
      source: "availableServices",
    }),
    f("nursingTime", "护理时间", "datetime-local", true),
    f("nursingCount", "护理数量", "number", true, { min: 1, default: 1 }),
    f("nursingContent", "护理内容", "textarea", true, { full: true }),
  ],
};

/** 护理管理模块的各业务列表列配置：state 为数据来源，api 为后端资源名。 */
export const tables = {
  careItems: {
    name: "护理项目",
    state: "careItems",
    api: "care-items",
    columns: [
      ["serialNumber", "项目编号"],
      ["nursingName", "护理项目"],
      ["servicePrice", "单价（元）"],
      ["executionCycle", "执行周期"],
      ["executionTimes", "执行次数"],
      ["status", "项目状态"],
    ],
  },
  careLevels: {
    name: "护理级别",
    state: "careLevels",
    api: "care-levels",
    columns: [
      ["levelName", "级别名称"],
      ["itemSummary", "关联护理项目"],
      ["levelStatus", "状态"],
    ],
  },
  customerCare: {
    name: "客户护理设置",
    state: "customers",
    api: "customers",
    columns: [
      ["customerName", "客户姓名"],
      ["bed", "床位"],
      ["level", "护理级别"],
      ["serviceCount", "已购服务数"],
      ["caregiver", "健康管家"],
    ],
  },
  careRecords: {
    name: "护理记录",
    state: "careRecords",
    api: "care-records",
    columns: [
      ["customer", "客户姓名"],
      ["item", "护理项目"],
      ["nursingTime", "护理时间"],
      ["nursingContent", "护理内容"],
      ["nursingCount", "服务次数"],
      ["caregiver", "护理人员"],
    ],
  },
};
