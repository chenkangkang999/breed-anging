<template>
  <div class="beds-head">
    <div class="floor-tabs">
      <button
        v-for="f in floors"
        :key="f"
        :class="{ active: floor === f }"
        @click="floor = f"
      >
        {{ f.replace("F", "") }} 楼
      </button>
    </div>
    <div class="bed-legend">
      <span
        ><i></i>空闲
        {{
          state.beds.filter((b) => b.status === "空闲").length
        }}</span
      ><span
        ><i></i>有人
        {{
          state.beds.filter((b) => b.status === "有人").length
        }}</span
      ><span
        ><i style="background: #f3dfb3; border-color: #e0c992"></i
        >外出
        {{
          state.beds.filter((b) => b.status === "外出").length
        }}</span
      >
    </div>
  </div>
  <div :key="floor" class="rooms-grid">
    <div
      v-for="([room, beds], index) in roomGroups"
      :key="room"
      v-reveal="(index % 3) * 45"
      class="room-card"
    >
      <div class="room-label">
        <strong>{{ room }} 房间</strong><span>温馨双人间</span>
      </div>
      <div class="room-beds">
        <button
          v-for="b in beds"
          :key="b.id"
          class="bed-tile"
          :class="{
            occupied: b.status !== '空闲',
            away: b.status === '外出',
          }"
          @click="bedDetail(b)"
        >
          <BedDouble :size="26" :stroke-width="1.4" />
          <strong>{{ b.bedNo }}</strong
          ><span>{{
            activeCustomers.find((c) => c.bedId === b.id)
              ?.customerName || "待入住"
          }}</span
          ><small>{{ b.status }}</small>
        </button>
      </div>
    </div>
  </div>
</template>

<script setup>
/**
 * 床位平面图：按楼层切换，以房间卡片展示床位状态。
 * 点击床位打开详情弹窗（可办理入住 / 调床）。
 */
import { BedDouble } from "lucide-vue-next";
import vReveal from "../revealOnScroll.js";
import { useAppState } from "../composables/useAppState";
import { useRecords } from "../composables/useRecords";
import { bedDetail } from "../composables/useModal";

const { state, activeCustomers } = useAppState();
const { floors, floor, roomGroups } = useRecords();
</script>

<style scoped>
.floor-tabs {
  display: flex;
  gap: 8px;
}

.floor-tabs button {
  padding: 8px 17px;
  border: 1px solid #e3ece2;
  border-radius: 6px;
  font-size: 12px;
  color: #94a78f;
}

.floor-tabs button.active {
  color: var(--green);
  border-color: #b3d0b9;
  background: #edf5ed;
}

.bed-tile small {
  display: block;
  margin-top: 7px;
  font-size: 10px;
  opacity: 0.7;
}

.bed-tile.away {
  background: #fcf8ee;
  border-color: #eadbb8;
  color: #b5a16a;
}
</style>
