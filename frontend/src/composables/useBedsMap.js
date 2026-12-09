/**
 * 床位平面图数据：可用楼层列表与当前楼层的房间分组。
 * 只做「读」与「算」，床位详情弹窗等交互在视图层触发。
 */
import { computed, watch } from "vue";
import { state, floor } from "./useAppState";

/** 可用楼层列表（按楼号排序）。 */
export const floors = computed(() =>
  [...new Set(state.value.beds.map((b) => String(b.floor)))].sort(),
);
// 楼层列表变化时，若当前楼层不存在则切到第一个楼层。
watch(floors, (fs) => {
  if (!fs.includes(floor.value) && fs.length) floor.value = fs[0];
});
/** 当前楼层的房间分组（房间号 -> 床位列表）。 */
export const roomGroups = computed(() => {
  const map = {};
  state.value.beds
    .filter((b) => String(b.floor) === floor.value)
    .forEach((b) => (map[b.roomNo] ??= []).push(b));
  return Object.entries(map);
});
