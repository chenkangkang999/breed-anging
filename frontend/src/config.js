/**
 * 前端配置中心：集中定义导航、页签、表单与列表的元数据。
 * 各业务模块通过读取这里的配置来渲染界面，从而减少重复的硬编码。
 */
import {
  LayoutDashboard,
  Users,
  BedDouble,
  HeartPulse,
  HandHeart,
  Utensils,
  ShieldCheck,
} from "lucide-vue-next";
/** 侧边栏导航项：id 为模块标识，admin 表示仅管理员可见。 */
export const navigation = [
  {
    id: "dashboard",
    name: "颐养工作台",
    icon: LayoutDashboard,
    caption: "工作空间",
  },
  { id: "customers", name: "客户管理", icon: Users, sub: "长者信息与出入院" },
  { id: "beds", name: "床位管理", icon: BedDouble, admin: true },
  { id: "nursing", name: "护理管理", icon: HeartPulse },
  { id: "steward", name: "健康管家", icon: HandHeart },
  { id: "meals", name: "膳食管理", icon: Utensils, admin: true },
  { id: "users", name: "用户管理", icon: ShieldCheck, admin: true },
];
/** 各模块下的二级页签，[key, 标题] 形式。 */
export const tabs = {
  customers: [
    ["customers", "入住登记"],
    ["checkouts", "退住登记"],
    ["outings", "外出登记"],
  ],
  beds: [
    ["map", "床位示意图"],
    ["bedHistory", "床位使用详情"],
  ],
  nursing: [
    ["careItems", "护理项目"],
    ["careLevels", "护理级别"],
    ["customerCare", "客户护理设置"],
    ["careRecords", "护理记录"],
  ],
  steward: [
    ["assignments", "设置服务对象"],
    ["services", "服务关注"],
    ["daily", "日常护理"],
  ],
};
/** 表单字段构造辅助函数：生成统一的字段配置对象（key/label/type/required + 扩展项）。 */
const f = (key, label, type = "text", required = false, extra = {}) => ({
  key,
  label,
  type,
  required,
  ...extra,
});
/** 各业务表单的字段配置：type 决定控件类型，source 指定下拉/复选的数据来源。 */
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
  users: [
    f("nickname", "真实姓名", "text", true),
    f("username", "登录账号", "text", true),
    f("password", "登录密码", "password", true),
    f("sex", "性别", "select", true, { options: ["男", "女"] }),
    f("phoneNumber", "联系电话", "tel", true),
    f("email", "电子邮箱", "email"),
    f("role", "角色", "select", true, {
      options: [
        { value: "ADMIN", label: "管理员" },
        { value: "CARE", label: "健康管家" },
      ],
    }),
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
/** 各业务列表的列配置：state 为数据来源，api 为后端资源名。 */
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
  assignments: {
    name: "设置服务对象",
    state: "customers",
    api: "customers",
    columns: [
      ["customerName", "客户姓名"],
      ["customerAge", "年龄"],
      ["bed", "床位"],
      ["level", "护理级别"],
      ["caregiver", "健康管家"],
      ["contactTel", "联系电话"],
    ],
  },
  services: {
    name: "服务关注",
    state: "services",
    api: "services",
    columns: [
      ["customer", "客户姓名"],
      ["item", "护理项目"],
      ["nurseNumber", "剩余次数"],
      ["buyTime", "购买日期"],
      ["maturityTime", "到期日期"],
      ["serviceStatus", "服务状态"],
    ],
  },
  daily: {
    name: "日常护理",
    state: "customers",
    api: "customers",
    columns: [
      ["customerName", "客户姓名"],
      ["bed", "床位"],
      ["level", "护理级别"],
      ["serviceCount", "已购护理项目"],
      ["caregiver", "健康管家"],
    ],
  },
  users: {
    name: "用户管理",
    state: "users",
    api: "users",
    columns: [
      ["nickname", "真实姓名"],
      ["username", "登录账号"],
      ["sex", "性别"],
      ["phoneNumber", "联系电话"],
      ["email", "电子邮箱"],
      ["role", "角色"],
    ],
  },
};
