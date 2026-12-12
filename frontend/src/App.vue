<script setup>
/**
 * 应用根组件：负责「装配」与「生命周期编排」，只保留页面骨架。
 * 业务逻辑拆分在 composables/ 中，界面块拆分在 components/ 中：
 * - useAppState  ：全局共享状态（会话 / 业务数据 / 导航与筛选）
 * - useApi       ：请求封装与登录态（登录 / 退出 / 会话恢复）
 * - useClock     ：顶部时钟与问候语
 * - useNavigation：模块 / 页签切换
 * - useOverview  ：工作台统计与提醒
 * - useRecords   ：列表筛选、护理记录查询与导出
 * - useModal     ：通用弹窗与表单保存
 */
import { onMounted, onUnmounted } from "vue";
import { CheckCircle2, Info, Plus, RotateCcw } from "lucide-vue-next";
import Login from "./Login.vue";
import Meals from "./Meals.vue";
import AppSidebar from "./components/AppSidebar.vue";
import AppTopbar from "./components/AppTopbar.vue";
import DashboardView from "./components/DashboardView.vue";
import FloatingAssistant from "./components/FloatingAssistant.vue";
import PayView from "./components/PayView.vue";
import RecordsView from "./components/RecordsView.vue";
import ModalHost from "./components/ModalHost.vue";
import { useAppState } from "./composables/useAppState";
import { useApi } from "./composables/useApi";
import { useClock } from "./composables/useClock";
import { useRecords } from "./composables/useRecords";
// 以下组合式函数只需「被导入」即完成副作用注册（模块级 watcher）：
import "./composables/useNavigation";
import "./composables/useModal";

const { user, state, section, loading, isAdmin, currentNav } = useAppState();
const {
  toast,
  loginTransition,
  message,
  refresh,
  beginLogin,
  finishLogin,
  restoreSession,
} = useApi();
const { greeting, startClock, stopClock } = useClock();
const { newLabel, canAdd, add, cancelCareRecords } = useRecords();

// 应用挂载：启动时钟、恢复会话；卸载：清理定时器与未完成的请求。
onMounted(() => {
  startClock();
  restoreSession();
});
onUnmounted(() => {
  stopClock();
  cancelCareRecords();
});
</script>

<template>
  <Transition name="surface-toast">
    <div
      v-if="toast"
      class="toast"
      :class="{ error: toast.error }"
      role="status"
    >
      <CheckCircle2 v-if="!toast.error" :size="17" />
      <Info v-else :size="17" />
      {{ toast.text }}
    </div>
  </Transition>
  <!-- 登录视图（未登录或登录过渡中） -->
  <Login
    v-if="!user || loginTransition"
    :preparing="loading"
    @authenticated="beginLogin"
    @login="finishLogin"
  />
  <!-- 已登录后的主界面：侧边栏 + 顶栏 + 工作区 -->
  <div v-if="user" class="app-shell" :inert="loginTransition">
    <AppSidebar />
    <div class="main-wrap">
      <AppTopbar />
      <main class="workspace">
        <div :key="section">
          <div v-if="section !== 'meals' && section !== 'pay'" class="page-heading">
            <div>
              <h1 tabindex="-1" data-dialog-fallback>
                {{
                  section === "dashboard"
                    ? `${user.nickname}，${greeting}`
                    : currentNav.name
                }}
              </h1>
              <p>
                {{
                  section === "dashboard"
                    ? "从每一件小事开始，守护长者的安心日常。"
                    : {
                        customers: "用心记录每一位长者的颐养旅程",
                        beds: "让每一处居所，都承载安心与温暖",
                        nursing: "专业护理，细致关怀，每一次服务都有迹可循",
                        steward: "一对一的陪伴，让关怀及时抵达",
                        meals: "三餐四季，营养与温度兼得",
                        users: "让每位服务者，各司其职，用心同行",
                      }[section]
                }}
              </p>
            </div>
            <button
              v-if="section === 'dashboard'"
              class="secondary"
              @click="refresh"
              :disabled="loading"
            >
              <RotateCcw :size="14" :class="{ spinning: loading }" />
              刷新概览
            </button>
            <button
              v-else-if="canAdd && section !== 'meals'"
              class="primary"
              @click="add"
            >
              <Plus :size="16" />
              {{ newLabel }}
            </button>
          </div>

          <!-- 工作台概览（统计卡片、趋势图、常用服务、今日关注） -->
          <DashboardView v-if="section === 'dashboard'" />
          <!-- 膳食管理独立模块 -->
          <Meals
            v-else-if="section === 'meals'"
            :state="state"
            :is-admin="isAdmin"
            @refresh="refresh"
            @message="message"
          />
          <!-- 在线缴费（支付宝沙箱支付）独立模块 -->
          <PayView v-else-if="section === 'pay'" />
          <!-- 通用业务列表模块（客户 / 床位 / 护理 / 管家 / 用户等） -->
          <RecordsView v-else />
        </div>
        <footer class="footer">
          东软颐养中心 · 智慧康养管理平台<span class="footer-dot">·</span
          >以专业守护，让颐养有温度
        </footer>
      </main>
      <FloatingAssistant v-if="!loginTransition" />
    </div>
  </div>

  <!-- 通用弹窗：表单 / 详情 / 删除确认 / 退出登录 -->
  <ModalHost />
</template>

<style scoped>
.spinning {
  animation: spin 1s linear infinite;
}

@keyframes spin {
  to {
    transform: rotate(360deg);
  }
}

.footer-dot {
  margin: 0 10px;
}
</style>
