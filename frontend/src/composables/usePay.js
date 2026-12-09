/**
 * 在线缴费逻辑：发起支付宝沙箱支付（跳转收银台）、轮询到账状态与订单管理。
 *
 * <p>流程：{@link #submit} 创建订单并把收银台表单写入新窗口 -> 用户付款 ->
 * {@link #startPolling} 每 2 秒查询一次订单状态 -> 到账后刷新订单列表。
 */
import { ref } from "vue";
import { api, message } from "./useApi";

/** 缴费表单（项目 / 金额）。 */
export const form = ref({ subject: "", amount: 30 });
/** 当前用户的缴费订单。 */
export const orders = ref([]);
/** 请求进行中。 */
export const busy = ref(false);
/** 正在轮询支付结果的订单号。 */
export const polling = ref("");

/** 最长轮询时长：5 分钟。 */
const POLL_TIMEOUT = 5 * 60 * 1000;
let pollTimer = null;

/** 加载当前用户的缴费订单。 */
export async function loadOrders() {
  try {
    orders.value = await api("/pay/orders");
  } catch (error) {
    message(error.message, true);
  }
}

/** 校验缴费表单，返回合法金额。 */
function validate() {
  const { subject, amount } = form.value;
  if (!subject.trim()) throw new Error("请填写缴费项目");
  const money = Number(amount);
  if (!Number.isFinite(money) || money <= 0) throw new Error("请填写正确的缴费金额");
  if (money > 100000) throw new Error("单笔缴费金额不能超过 100000 元");
  return money;
}

/** 发起缴费：创建订单、打开支付宝收银台并开始轮询到账。 */
export async function submit() {
  if (busy.value) return;
  busy.value = true;
  try {
    const amount = validate();
    const result = await api("/pay/orders", "POST", {
      subject: form.value.subject.trim(),
      amount,
    });
    // 把支付宝返回的收银台表单写入新窗口，浏览器自动跳转到付款页
    const win = window.open("", "_blank");
    if (win) {
      win.document.write(result.form);
      win.document.close();
    } else {
      message("请允许浏览器弹出窗口以进入支付宝收银台", true);
    }
    form.value.subject = "";
    await loadOrders();
    startPolling(result.orderNo);
  } catch (error) {
    message(error.message, true);
  } finally {
    busy.value = false;
  }
}

/** 轮询订单状态，直到支付成功、订单关闭或超时。 */
export function startPolling(orderNo) {
  stopPolling();
  polling.value = orderNo;
  const deadline = Date.now() + POLL_TIMEOUT;
  pollTimer = setInterval(async () => {
    if (Date.now() > deadline) {
      stopPolling();
      message("支付等待超时，可稍后在订单列表刷新状态", true);
      return;
    }
    try {
      const order = await api(`/pay/orders/${orderNo}`);
      if (order.status !== "CREATED") {
        stopPolling();
        await loadOrders();
        if (order.status === "PAID") message("缴费成功，感谢您的信任与托付");
        else message("订单已关闭");
      }
    } catch (error) {
      stopPolling();
      message(error.message, true);
    }
  }, 2000);
}

/** 停止轮询。 */
export function stopPolling() {
  clearInterval(pollTimer);
  pollTimer = null;
  polling.value = "";
}

/** 手动刷新某个待支付订单的状态。 */
export function checkOrder(orderNo) {
  startPolling(orderNo);
}

/** 关闭未支付的订单。 */
export async function closeOrder(order) {
  try {
    await api(`/pay/orders/${order.orderNo}`, "DELETE");
    await loadOrders();
    message("订单已关闭");
  } catch (error) {
    message(error.message, true);
  }
}

/** 从收银台跳回本系统时，根据地址栏 orderNo 恢复轮询。 */
export function resumeFromUrl() {
  const orderNo = new URLSearchParams(window.location.search).get("orderNo");
  if (orderNo) {
    startPolling(orderNo);
    history.replaceState(null, "", window.location.pathname);
  }
}

/** 取回在线缴费的状态与操作。 */
export function usePay() {
  return {
    form,
    orders,
    busy,
    polling,
    loadOrders,
    submit,
    startPolling,
    stopPolling,
    checkOrder,
    closeOrder,
    resumeFromUrl,
  };
}
