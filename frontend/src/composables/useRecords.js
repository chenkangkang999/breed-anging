/**
 * 列表模块聚合出口：视图组件统一从这里取用，保持组件层零改动。
 *
 * <p>按职责拆分后的三个实现文件：
 * - useTableList.js        通用列表（筛选 / 分页 / 导出 / 新增入口）
 * - useCareRecordsQuery.js 护理记录服务端分页查询
 * - useBedsMap.js          床位平面图数据（楼层 / 房间分组）
 */
export {
  PAGE_SIZE,
  rows,
  statusOptions,
  totalRows,
  pageCount,
  pageRows,
  tableLoading,
  tableError,
  exporting,
  submitSearch,
  exportRows,
  newLabel,
  canAdd,
  add,
} from "./useTableList";
export {
  careRecords,
  careRecordsLoading,
  careRecordsError,
  careRecordsPath,
  cancelCareRecords,
  loadCareRecords,
} from "./useCareRecordsQuery";
export { floors, roomGroups } from "./useBedsMap";

import { inCareRecords, page, floor } from "./useAppState";
import {
  PAGE_SIZE,
  rows,
  statusOptions,
  totalRows,
  pageCount,
  pageRows,
  tableLoading,
  tableError,
  exporting,
  submitSearch,
  exportRows,
  newLabel,
  canAdd,
  add,
} from "./useTableList";
import {
  careRecords,
  careRecordsLoading,
  careRecordsError,
  careRecordsPath,
  cancelCareRecords,
  loadCareRecords,
} from "./useCareRecordsQuery";
import { floors, roomGroups } from "./useBedsMap";

export { inCareRecords };

/** 取回列表层的状态与操作（与拆分前保持完全一致的出口形状）。 */
export function useRecords() {
  return {
    PAGE_SIZE,
    careRecords,
    careRecordsLoading,
    careRecordsError,
    exporting,
    inCareRecords,
    page,
    floor,
    rows,
    statusOptions,
    totalRows,
    pageCount,
    pageRows,
    tableLoading,
    tableError,
    careRecordsPath,
    cancelCareRecords,
    loadCareRecords,
    submitSearch,
    exportRows,
    floors,
    roomGroups,
    newLabel,
    canAdd,
    add,
  };
}
