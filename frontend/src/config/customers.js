/**
 * 客户管理模块配置：入住登记、退住登记、外出登记的列表列定义，
 * 以及客户档案、调床、分配管家、护理级别、申请审批、回院登记、床位历史等表单字段。
 */

/** 表单字段构造辅助函数：生成统一的字段配置对象（key/label/type/required + 扩展项）。 */
const f = (key, label, type = "text", required = false, extra = {}) => ({
  key,
  label,
  type,
  required,
  ...extra,
});

/** 客户管理模块的各业务表单字段配置。 */
export const forms = {
  customers: [
    f("customerName", "客户姓名", "text", true),
    f("customerSex", "性别", "select", true, { options: ["男", "女"] }),
    f("customerAge", "年龄", "number", true, { min: 1, max: 120 }),
    f("birthday", "出生日期", "date"),
    f("idcard", "身份证号", "text", true, { maxLength: 18 }),
    f("contactTel", "联系电话", "tel", true),
    f("bedId", "入住床位", "select", true, { source: "emptyBeds" }),
    f("buildingNo", "楼栋", "text", false, { default: "颐养一号楼" }),
    f("checkinDate", "入住日期", "date", true),
    f("expirationDate", "合同到期日期", "date", true),
    f("levelId", "护理级别", "select", false, { source: "levels" }),
    f("userId", "健康管家", "select", false, { source: "caregivers" }),
    f("bloodType", "血型", "select", false, {
      options: ["A型", "B型", "O型", "AB型", "未知"],
    }),
    f("height", "身高（cm）", "number", false, { min: 30, max: 250 }),
    f("weight", "体重（kg）", "number", false, { min: 1, max: 250 }),
    f("filepath", "照片地址（可选）", "url"),
    f("psychosomaticState", "身心状况", "textarea", false, { full: true }),
    f("attention", "注意事项", "textarea", false, { full: true }),
  ],
  outings: [
    f("customerId", "外出客户", "select", true, { source: "activeCustomers" }),
    f("outgoingReason", "外出事由", "text", true, { full: true }),
    f("outgoingTime", "外出时间", "datetime-local", true),
    f("expectedReturnTime", "预计回院时间", "datetime-local", true),
    f("escorted", "陪同人", "text", true),
    f("relation", "与客户关系", "text", true),
    f("escortedTel", "陪同人电话", "tel", true),
    f("remarks", "备注", "textarea", false, { full: true }),
  ],
  checkouts: [
    f("customerId", "退住客户", "select", true, { source: "activeCustomers" }),
    f("retreatType", "退住类型", "select", true, {
      options: ["正常退住", "死亡退住", "保留床位"],
    }),
    f("retreatTime", "退住日期", "date", true),
    f("retreatReason", "退住原因", "textarea", true, { full: true }),
    f("remarks", "备注", "textarea", false, { full: true }),
  ],
  transfer: [
    f("bedId", "目标空闲床位", "select", true, { source: "emptyBeds" }),
    f("reason", "调换原因", "textarea", true, { full: true }),
  ],
  assign: [
    f("caregiverId", "分配健康管家", "select", false, { source: "caregivers" }),
  ],
  customerLevel: [
    f("levelId", "护理级别", "select", false, { source: "levels" }),
  ],
  approval: [
    f("approved", "审批结果", "select", true, {
      options: [
        { value: true, label: "同意申请" },
        { value: false, label: "拒绝申请" },
      ],
      default: true,
    }),
    f("remark", "审批意见", "textarea", false, { full: true }),
  ],
  return: [f("actualReturnTime", "实际回院时间", "datetime-local", true)],
  bedHistory: [f("endDate", "床位使用结束日期", "date", true)],
};

/** 客户管理模块的各业务列表列配置：state 为数据来源，api 为后端资源名。 */
export const tables = {
  customers: {
    name: "入住登记",
    state: "customers",
    api: "customers",
    columns: [
      ["customerName", "客户姓名"],
      ["customerSex", "性别"],
      ["customerAge", "年龄"],
      ["bed", "房间 / 床位"],
      ["level", "护理级别"],
      ["caregiver", "健康管家"],
      ["checkinDate", "入住日期"],
      ["status", "客户状态"],
    ],
  },
  checkouts: {
    name: "退住登记",
    state: "checkouts",
    api: "checkouts",
    columns: [
      ["customer", "客户姓名"],
      ["retreatType", "退住类型"],
      ["retreatTime", "退住日期"],
      ["retreatReason", "退住原因"],
      ["auditStatus", "审批状态"],
      ["auditPerson", "审批人"],
    ],
  },
  outings: {
    name: "外出登记",
    state: "outings",
    api: "outings",
    columns: [
      ["customer", "客户姓名"],
      ["outgoingReason", "外出事由"],
      ["outgoingTime", "外出时间"],
      ["expectedReturnTime", "预计回院"],
      ["actualReturnTime", "实际回院"],
      ["escorted", "陪同人"],
      ["auditStatus", "审批状态"],
    ],
  },
  bedHistory: {
    name: "床位使用详情",
    state: "bedHistory",
    api: "bed-history",
    columns: [
      ["customer", "客户姓名"],
      ["bed", "床位编号"],
      ["startDate", "开始日期"],
      ["endDate", "结束日期"],
      ["active", "使用状态"],
      ["bedDetails", "床位详情"],
    ],
  },
};
