/**
 * 滚动显现指令（v-scroll-reveal）：元素进入视口时播放进场动画。
 * 尊重"减少动态效果"偏好，并保证键盘聚焦的内容始终立即可见。
 */
let observer;
const reducedMotion = "(prefers-reduced-motion: reduce)";

/** 立即显示元素并清理动画相关监听与标记。 */
function showImmediately(element) {
  observer?.unobserve(element);
  delete element.dataset.scrollArrival;
  element.removeEventListener("animationend", finishReveal);
  element.removeEventListener("animationcancel", finishReveal);
  element.removeEventListener("focusin", revealFocusedContent);
}

/** 键盘聚焦到元素时立即显示内容，避免内容被动画遮挡。 */
function revealFocusedContent(event) {
  showImmediately(event.currentTarget);
}

/** 进场动画结束后清理监听，让元素稳定显示。 */
function finishReveal(event) {
  if (
    event.target === event.currentTarget &&
    event.animationName === "workspace-scroll-in"
  ) {
    showImmediately(event.currentTarget);
  }
}

/** 视口可见性变化回调：按状态决定立即显示还是播放进场动画。 */
function updateVisibility(entries) {
  const prefersStill = window.matchMedia(reducedMotion).matches;

  for (const entry of entries) {
    const element = entry.target;
    const state = element.dataset.scrollArrival;
    if (!element.isConnected || (state !== "tracking" && state !== "pending"))
      continue;

    // 偏好减少动效，或元素已聚焦时，直接显示
    if (prefersStill || element.matches(":focus-within")) {
      showImmediately(element);
      continue;
    }

    if (!entry.isIntersecting) {
      element.dataset.scrollArrival = "pending";
      continue;
    }

    // 首次观察结果让已在屏幕上的内容立即可读
    if (state === "tracking") {
      showImmediately(element);
      continue;
    }

    observer.unobserve(element);
    element.dataset.scrollArrival = "entering";
    element.addEventListener("animationend", finishReveal);
    element.addEventListener("animationcancel", finishReveal);
  }
}

export default {
  mounted(element, { value: delay = 0 }) {
    // 浏览器不支持 IntersectionObserver 或偏好减少动效时，直接跳过动画
    if (
      !("IntersectionObserver" in window) ||
      window.matchMedia(reducedMotion).matches
    )
      return;

    element.dataset.scrollArrival = "tracking";
    if (delay) element.style.setProperty("--arrival-delay", `${delay}ms`);
    element.addEventListener("focusin", revealFocusedContent);
    observer ??= new IntersectionObserver(updateVisibility);
    observer.observe(element);
  },
  unmounted(element) {
    showImmediately(element);
  },
};
