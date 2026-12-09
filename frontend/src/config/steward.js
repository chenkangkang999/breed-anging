/**
 * 健康管家模块配置：设置服务对象、服务关注、日常护理三个页签的列表列定义。
 * 该模块以健康管家视角组织，数据范围自动限定为本人负责的客户。
 */

/** 健康管家模块的各业务列表列配置：state 为数据来源，api 为后端资源名。 */
export const tables = {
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
};
