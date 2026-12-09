/**
 * 焦点管理指令（v-dialog-focus）：把键盘焦点限制在对话框内，实现无障碍的焦点陷阱。
 * 支持 Esc 关闭、Tab 循环、初始焦点定位、关闭后焦点还原。
 */
import { nextTick } from "vue";

const dialogs = [];
const entries = new WeakMap();
const controls = "button, input, select, textarea, a[href], [tabindex]";
const fields = 'input:not([type="hidden"]), select, textarea';
const dialogRoles = '[role="dialog"], [role="alertdialog"]';

/** 返回当前最顶层的活动对话框。 */
function activeDialog() {
  return dialogs[dialogs.length - 1];
}

/** 判断元素当前是否可聚焦（已连接、未禁用、可见且未隐藏）。 */
function isAvailable(element) {
  return (
    element instanceof HTMLElement &&
    element.isConnected &&
    !element.matches(":disabled") &&
    !element.closest('[inert], [aria-hidden="true"]') &&
    element.getClientRects().length > 0 &&
    getComputedStyle(element).visibility === "visible"
  );
}

/** 返回对话框内所有可 Tab 聚焦的控件。 */
function tabbable(element) {
  return Array.from(element.querySelectorAll(controls)).filter(
    (candidate) => candidate.tabIndex >= 0 && isAvailable(candidate),
  );
}

/** 把初始焦点定位到指定元素（优先错误提示 / 指定初始元素 / 首个表单字段）。 */
function focusInitial(entry, error = false) {
  if (entry !== activeDialog()) return;

  const { element } = entry;
  const target = error
    ? element.querySelector("[data-dialog-error]")
    : element.querySelector("[data-dialog-initial]") ||
      Array.from(element.querySelectorAll(fields)).find(isAvailable) ||
      tabbable(element)[0];
  const destination = isAvailable(target) ? target : element;
  destination.focus({ preventScroll: !error });
}

/** 焦点离开对话框时拉回对话框内部，形成焦点陷阱。 */
function keepFocusInside(event) {
  const entry = activeDialog();
  if (entry && !entry.element.contains(event.target)) focusInitial(entry);
}

/** 处理键盘事件：Esc 关闭对话框，Tab 在焦点内循环。 */
function handleKey(event) {
  const entry = activeDialog();
  if (!entry) return;
  if (event.key === "Escape") {
    event.preventDefault();
    event.stopPropagation();
    entry.options.close();
    return;
  }
  if (event.key !== "Tab") return;

  const items = tabbable(entry.element);
  const index = items.indexOf(document.activeElement);
  if (
    !items.length ||
    index === -1 ||
    (event.shiftKey ? index === 0 : index === items.length - 1)
  ) {
    event.preventDefault();
    const next = event.shiftKey ? items[items.length - 1] : items[0];
    const destination = next || entry.element;
    destination.focus();
  }
}

/** 对话框关闭后，把焦点还原到打开它的触发元素。 */
function restoreFocus(entry) {
  const active = activeDialog();
  for (let previous = entry; previous; previous = previous.parent) {
    const { trigger } = previous;
    if (!isAvailable(trigger)) continue;
    const canReturn = active
      ? active.element.contains(trigger)
      : !trigger.closest(dialogRoles);
    if (canReturn) {
      trigger.focus({ preventScroll: true });
      return;
    }
  }
  if (active) {
    focusInitial(active);
    return;
  }
  document
    .querySelector("[data-dialog-fallback]")
    ?.focus({ preventScroll: true });
}

/** 指令实现：mounted 注册焦点陷阱，updated 处理错误/类型变化，beforeUnmount 清理并还原焦点。 */
export default {
  mounted(element, { value }) {
    const entry = {
      element,
      options: value,
      trigger: document.activeElement,
      parent: activeDialog(),
    };
    entries.set(element, entry);
    if (!dialogs.length) {
      document.addEventListener("keydown", handleKey, true);
      document.addEventListener("focusin", keepFocusInside, true);
    }
    dialogs.push(entry);
    nextTick(() => focusInitial(entry));
  },
  updated(element, { value }) {
    const entry = entries.get(element);
    const previous = entry.options;
    entry.options = value;
    if (value.error && value.error !== previous.error) {
      nextTick(() => focusInitial(entry, true));
    } else if (value.kind !== previous.kind) {
      nextTick(() => focusInitial(entry));
    }
  },
  beforeUnmount(element) {
    const entry = entries.get(element);
    const wasActive = entry === activeDialog();
    dialogs.splice(dialogs.indexOf(entry), 1);
    entries.delete(element);
    if (!dialogs.length) {
      document.removeEventListener("keydown", handleKey, true);
      document.removeEventListener("focusin", keepFocusInside, true);
    }
    if (wasActive) nextTick(() => restoreFocus(entry));
  },
};
