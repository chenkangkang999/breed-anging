<template>
  <header class="topbar">
    <div class="breadcrumbs">
      <span>智慧康养平台</span>
      <ChevronRight :size="12" />
      <span>{{ currentNav.name }}</span>
    </div>
    <div class="top-actions">
      <span class="today"
        ><CalendarDays :size="19" aria-hidden="true" />{{
          todayLabel
        }}</span
      >
      <button
        class="notification"
        title="查看待办提醒"
        @click="notificationOpen = !notificationOpen"
      >
        <Bell :size="19" />
        <i v-if="taskList.length"></i>
      </button>
      <div class="user-block">
        <div class="avatar">{{ user.nickname?.slice(-2) }}</div>
        <div>
          <strong>{{ user.nickname }}</strong
          ><small>{{ isAdmin ? "系统管理员" : "健康管家" }}</small>
        </div>
        <button class="logout" title="退出登录" @click="open('logout')">
          <LogOut :size="16" />
        </button>
      </div>
    </div>
  </header>
  <Transition name="surface-pop">
    <div v-if="notificationOpen" class="notification-pop panel">
      <div class="panel-header">
        <h3>待办与服务提醒</h3>
        <button @click="notificationOpen = false">
          <X :size="16" />
        </button>
      </div>
      <div class="panel-body">
        <button
          v-for="(t, i) in taskList"
          :key="i"
          class="task-row"
          style="width: 100%; text-align: left"
          @click="go(t.section, t.tab)"
        >
          <ClipboardCheck :size="19" />
          <div>
            <strong>{{ t.title }}</strong
            ><small>{{ t.sub }}</small>
          </div>
        </button>
        <div v-if="!taskList.length" class="empty">暂时没有待办事项</div>
      </div>
    </div>
  </Transition>
</template>

<script setup>
/**
 * 顶栏：面包屑 + 日期时钟 + 待办提醒浮层 + 用户信息与退出入口。
 */
import {
  CalendarDays,
  Bell,
  ChevronRight,
  ClipboardCheck,
  LogOut,
  X,
} from "lucide-vue-next";
import { useAppState } from "../composables/useAppState";
import { useClock } from "../composables/useClock";
import { useOverview } from "../composables/useOverview";
import { go } from "../composables/useNavigation";
import { open } from "../composables/useModal";

const { currentNav, notificationOpen, user, isAdmin } = useAppState();
const { todayLabel } = useClock();
const { taskList } = useOverview();
</script>

<style scoped>
.notification-pop {
  position: absolute;
  right: 35px;
  top: 72px;
  width: 370px;
  max-width: 90vw;
  z-index: 40;
  box-shadow: 0 15px 50px #173c2920;
}
</style>
