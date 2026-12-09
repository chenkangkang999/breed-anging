/**
 * 顶部栏时钟：每秒刷新本地时间，并派生出问候语与日期文案。
 * startClock / stopClock 由 App.vue 在挂载 / 卸载时调用。
 */
import { computed, ref } from "vue";
import { getLocalGreeting } from "../localGreeting";

/** 本地当前时间（每秒更新）。 */
export const localClock = ref(new Date());
/** 按时间段生成的问候语（如「早上好」）。 */
export const greeting = computed(() => getLocalGreeting(localClock.value));
/** 中文日期标签（如「2026年12月9日 星期三」）。 */
export const todayLabel = computed(() =>
  localClock.value
    .toLocaleDateString("zh-CN", {
      year: "numeric",
      month: "long",
      day: "numeric",
      weekday: "long",
    })
    .replace("日星期", "日\u2004星期"),
);

let localClockTimer;

function updateLocalClock() {
  localClock.value = new Date();
}

/** 启动计时器，并监听页面可见性变化（回到页面立即校准）。 */
export function startClock() {
  updateLocalClock();
  localClockTimer = window.setInterval(updateLocalClock, 1000);
  document.addEventListener("visibilitychange", updateLocalClock);
}

/** 停止计时器并解除监听。 */
export function stopClock() {
  window.clearInterval(localClockTimer);
  document.removeEventListener("visibilitychange", updateLocalClock);
}

/** 取回时钟相关状态与操作。 */
export function useClock() {
  return { localClock, greeting, todayLabel, startClock, stopClock };
}
