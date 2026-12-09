/**
 * 前端配置中心：按业务模块聚合导航、表单与列表配置。
 *
 * <p>各模块的详细定义分别位于：
 * {@code navigation.js}（导航与页签）、{@code customers.js}（客户管理）、
 * {@code nursing.js}（护理管理）、{@code steward.js}（健康管家）、{@code users.js}（用户管理）。
 * 此处只做合并导出，业务模块修改时直接改对应模块文件。
 */
import { navigation, tabs } from "./navigation";
import { forms as customerForms, tables as customerTables } from "./customers";
import { forms as nursingForms, tables as nursingTables } from "./nursing";
import { tables as stewardTables } from "./steward";
import { forms as userForms, tables as userTables } from "./users";

export { navigation, tabs };

/** 全部业务表单字段配置（按模块合并）。 */
export const forms = {
  ...customerForms,
  ...nursingForms,
  ...userForms,
};

/** 全部业务列表列配置（按模块合并）。 */
export const tables = {
  ...customerTables,
  ...nursingTables,
  ...stewardTables,
  ...userTables,
};
