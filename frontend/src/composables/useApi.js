/**
 * 会话与请求层：统一封装后端请求、登录态恢复与退出。
 * 所有请求自动携带 token；遇到 401 自动清理本地会话并回到登录页。
 */
import { ref } from "vue";
import {
  emptyState,
  user,
  state,
  section,
  notificationOpen,
  modal,
  loading,
} from "./useAppState";

/** 全局提示条。 */
export const toast = ref(null);
/** 登录过渡动画开关。 */
export const loginTransition = ref(false);
/**
 * 业务数据版本号：每次 /state 刷新成功后 +1，
 * 护理记录等派生数据据此感知「数据已变化」并重新加载。
 */
export const stateVersion = ref(0);

let toastTimer;

/** 弹出全局提示，4 秒后自动消失。 */
export function message(text, error = false) {
  toast.value = { text, error };
  clearTimeout(toastTimer);
  toastTimer = setTimeout(() => (toast.value = null), 4000);
}

/** 统一封装后端请求：携带 token，401 时自动登出，失败时抛出错误。 */
export async function api(path, method = "GET", body, signal) {
  const res = await fetch(`/api${path}`, {
    method,
    signal,
    headers: {
      "Content-Type": "application/json",
      Authorization: `Bearer ${sessionStorage.getItem("eldercare-token") || ""}`,
    },
    ...(body !== undefined ? { body: JSON.stringify(body) } : {}),
  });
  let data;
  try {
    data = await res.json();
  } catch {
    data = { message: "服务器返回异常，请稍后重试" };
  }
  if (!res.ok) {
    if (res.status === 401 && !signal?.aborted) {
      user.value = null;
      sessionStorage.removeItem("eldercare-token");
      sessionStorage.removeItem("eldercare-user");
      modal.value = null;
      notificationOpen.value = false;
      state.value = emptyState();
      section.value = "dashboard";
      message("登录已过期，请重新登录", true);
    }
    throw new Error(data.message || "操作失败");
  }
  return data;
}

/** 拉取最新业务状态；成功后递增 stateVersion 通知派生数据刷新。 */
export async function refresh() {
  loading.value = true;
  try {
    state.value = await api("/state?includeCareRecords=false");
    stateVersion.value += 1;
  } catch (e) {
    message(e.message, true);
  } finally {
    loading.value = false;
  }
}

/** 登录成功回调：保存用户并加载数据。 */
export async function beginLogin(u) {
  loginTransition.value = true;
  user.value = u;
  toast.value = null;
  await refresh();
}

/** 登录过渡动画结束回调。 */
export function finishLogin() {
  loginTransition.value = false;
}

/** 退出登录：调用后端并清理本地会话。 */
export async function logout() {
  try {
    await api("/auth/logout", "POST");
  } catch {}
  user.value = null;
  sessionStorage.removeItem("eldercare-token");
  sessionStorage.removeItem("eldercare-user");
  modal.value = null;
  section.value = "dashboard";
}

/** 应用启动时恢复会话：本地有 token 则拉取用户信息。 */
export async function restoreSession() {
  if (sessionStorage.getItem("eldercare-token")) {
    try {
      user.value = await api("/auth/me");
      await refresh();
    } catch {
      sessionStorage.removeItem("eldercare-token");
    }
  }
}

/** 取回会话层的状态与操作。 */
export function useApi() {
  return {
    toast,
    loginTransition,
    stateVersion,
    message,
    api,
    refresh,
    beginLogin,
    finishLogin,
    logout,
    restoreSession,
  };
}
