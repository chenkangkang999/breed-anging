/**
 * 用户管理模块配置：系统账号列表的列定义与账号编辑表单字段。
 */

/** 表单字段构造辅助函数：生成统一的字段配置对象（key/label/type/required + 扩展项）。 */
const f = (key, label, type = "text", required = false, extra = {}) => ({
  key,
  label,
  type,
  required,
  ...extra,
});

/** 用户管理模块的表单字段配置。 */
export const forms = {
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
};

/** 用户管理模块的列表列配置：state 为数据来源，api 为后端资源名。 */
export const tables = {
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
