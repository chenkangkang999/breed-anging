<template>
  <div class="assistant-anchor" @keydown.esc.stop.prevent="close">
    <Transition name="assistant-dock">
      <section
        v-if="open"
        id="eldercare-assistant-panel"
        class="assistant-panel"
        aria-labelledby="eldercare-assistant-title"
      >
        <header class="assistant-header">
          <span class="assistant-emblem" aria-hidden="true">
            <Sprout :size="20" :stroke-width="1.8" />
          </span>
          <h2 id="eldercare-assistant-title">颐养助手</h2>
          <button
            class="assistant-close"
            type="button"
            aria-label="关闭颐养助手"
            @click="close"
          >
            <X :size="20" aria-hidden="true" />
          </button>
        </header>

        <div
          ref="controls"
          class="assistant-tools"
          role="group"
          aria-label="助手功能"
        >
          <button
            v-for="mode in modes"
            :key="mode.id"
            class="assistant-tool"
            type="button"
            :aria-label="mode.title"
            :aria-pressed="mode.id === modeId"
            @click="selectMode(mode.id)"
          >
            <component :is="mode.icon" :size="17" aria-hidden="true" />
            <span>{{ mode.label }}</span>
          </button>
        </div>

        <div ref="panelBody" class="assistant-body">
          <AiServiceChat v-if="modeId === 'chat'" embedded />
          <AiShiftDraft v-else-if="modeId === 'shift'" embedded />

          <template v-else>
            <form class="assistant-form" @submit.prevent="generate">
              <div class="assistant-field-label">
                <label for="eldercare-assistant-input">
                  {{ activeMode.field }}
                </label>
                <button
                  class="assistant-inline-action"
                  type="button"
                  :disabled="busy"
                  @click="fillExample"
                >
                  用个例子
                </button>
              </div>
              <textarea
                id="eldercare-assistant-input"
                ref="inputField"
                v-model="text"
                :placeholder="activeMode.example"
                :readonly="busy"
                :aria-describedby="
                  activeMode.id === 'operation-guide'
                    ? undefined
                    : 'eldercare-assistant-input-help'
                "
                rows="3"
                maxlength="300"
                required
              ></textarea>
              <small
                v-if="activeMode.id !== 'operation-guide'"
                id="eldercare-assistant-input-help"
                class="assistant-note"
              >
                请别填写长者的姓名、电话或病情。
              </small>
              <p v-if="error" class="assistant-error" role="alert">
                {{ error }}
              </p>
              <button
                class="primary assistant-submit"
                type="submit"
                :disabled="busy || !text.trim()"
              >
                <Sparkles :size="16" aria-hidden="true" />
                {{ busy ? "正在写…" : activeMode.submit }}
              </button>
              <span v-if="busy" class="assistant-sr-only" role="status">
                正在整理，请稍等。
              </span>
            </form>

            <div v-if="result" class="assistant-result">
              <div class="assistant-field-label">
                <label for="eldercare-assistant-result">整理好的内容</label>
                <span class="assistant-source">
                  {{ sourceLabels[result.source] || "结果" }}
                </span>
              </div>
              <textarea
                id="eldercare-assistant-result"
                ref="resultField"
                v-model="result.answer"
                rows="5"
                spellcheck="false"
              ></textarea>
              <div class="assistant-result-actions">
                <button
                  class="assistant-inline-action"
                  type="button"
                  @click="copyResult"
                >
                  <Copy :size="15" aria-hidden="true" />
                  复制结果
                </button>
                <span class="assistant-note" role="status">{{
                  notice
                }}</span>
              </div>
            </div>
          </template>
        </div>
      </section>
    </Transition>

    <button
      ref="launcher"
      type="button"
      class="assistant-launcher"
      :aria-label="open ? '收起颐养助手' : '打开颐养助手'"
      :aria-expanded="open"
      :aria-controls="open ? 'eldercare-assistant-panel' : undefined"
      @click="toggle"
    >
      <ChevronDown v-if="open" :size="25" aria-hidden="true" />
      <template v-else>
        <Sprout :size="26" :stroke-width="1.8" aria-hidden="true" />
        <Sparkles
          class="assistant-launcher-spark"
          :size="13"
          :stroke-width="1.8"
          aria-hidden="true"
        />
      </template>
    </button>
  </div>
</template>

<script setup>
import {
  CalendarDays,
  ChevronDown,
  ClipboardList,
  Compass,
  Copy,
  Megaphone,
  MessageCircle,
  Sparkles,
  Sprout,
  X,
} from "lucide-vue-next";
import { computed, nextTick, onBeforeUnmount, ref } from "vue";
import { api } from "../composables/useApi";
import AiServiceChat from "./AiServiceChat.vue";
import AiShiftDraft from "./AiShiftDraft.vue";

const modes = [
  { id: "chat", title: "问一问", label: "问一问", icon: MessageCircle },
  {
    id: "shift",
    title: "护理交班草稿",
    label: "交班草稿",
    icon: ClipboardList,
  },
  {
    id: "activity-plan",
    title: "活动策划",
    label: "活动策划",
    icon: CalendarDays,
    field: "想办什么活动",
    example: "周五下午在活动室办 30 分钟的手工书签活动，约 12 位长者参加。",
    submit: "生成活动方案",
  },
  {
    id: "family-notice",
    title: "家属通知",
    label: "家属通知",
    icon: Megaphone,
    field: "有哪几件事要告诉家属",
    example: "本周六上午 10 点在一楼活动室举行家属交流会，请到前台登记。",
    submit: "生成通知草稿",
  },
  {
    id: "operation-guide",
    title: "操作指引",
    label: "操作指引",
    icon: Compass,
    field: "你想知道怎么操作",
    example: "在哪里查询和导出护理记录？",
    submit: "查找操作步骤",
  },
];

const sourceLabels = {
  ai: "助手写的",
  template: "按常用格式整理",
  "knowledge-base": "系统操作说明",
};

const open = ref(false);
const modeId = ref("chat");
const activeMode = computed(() =>
  modes.find((mode) => mode.id === modeId.value),
);
const text = ref("");
const result = ref(null);
const busy = ref(false);
const error = ref("");
const notice = ref("");
const launcher = ref(null);
const controls = ref(null);
const panelBody = ref(null);
const inputField = ref(null);
const resultField = ref(null);
let activeRequest;

async function toggle() {
  if (open.value) {
    close();
    return;
  }

  open.value = true;
  await nextTick();
  controls.value?.querySelector('[aria-pressed="true"]')?.focus();
}

function close() {
  if (!open.value) return;
  open.value = false;
  resetForm();
  launcher.value?.focus();
}

function selectMode(id) {
  if (modeId.value === id) return;
  modeId.value = id;
  resetForm();
  if (panelBody.value) panelBody.value.scrollTop = 0;
}

function fillExample() {
  text.value = activeMode.value.example;
  inputField.value?.focus();
}

function resetForm() {
  activeRequest?.abort();
  activeRequest = undefined;
  busy.value = false;
  text.value = "";
  error.value = "";
  notice.value = "";
  result.value = null;
}

async function generate() {
  const value = text.value.trim();
  if (!value || busy.value) return;

  const request = new AbortController();
  activeRequest = request;
  busy.value = true;
  error.value = "";
  notice.value = "";
  result.value = null;

  try {
    const reply = await api(
      "/ai/workbench/" + modeId.value,
      "POST",
      { text: value },
      request.signal,
    );
    if (request.signal.aborted) return;
    result.value = reply;
    notice.value = "写好了，可以修改或复制。";
    await nextTick();
    if (activeRequest === request && panelBody.value) {
      panelBody.value.scrollTop = panelBody.value.scrollHeight;
    }
  } catch (failure) {
    if (!request.signal.aborted) error.value = failure.message;
  } finally {
    if (activeRequest === request) {
      activeRequest = undefined;
      busy.value = false;
    }
  }
}

async function copyResult() {
  try {
    await navigator.clipboard.writeText(result.value.answer);
    notice.value = "已复制。";
  } catch {
    resultField.value?.focus();
    resultField.value?.select();
    notice.value = "文字已选中，按 Ctrl + C 就能复制。";
  }
}

onBeforeUnmount(() => activeRequest?.abort());
</script>

<style scoped>
.assistant-anchor {
  position: fixed;
  inset-inline-end: max(22px, env(safe-area-inset-right));
  bottom: max(22px, env(safe-area-inset-bottom));
  z-index: 65;
}

.assistant-launcher {
  position: relative;
  display: grid;
  width: 56px;
  height: 56px;
  place-items: center;
  border: 3px solid #f5f9ef;
  border-radius: 50%;
  background: linear-gradient(145deg, #3c896d, #17624e);
  color: #f7fbef;
  box-shadow:
    0 5px 18px #204c3f3d,
    0 0 0 1px #275d4c38;
}

.assistant-launcher-spark {
  position: absolute;
  top: 8px;
  right: 6px;
  color: #eff5ca;
}

.assistant-launcher:hover {
  transform: translateY(-2px);
  background: linear-gradient(145deg, #488d71, #165b48);
}

.assistant-panel {
  position: absolute;
  right: 0;
  bottom: 68px;
  display: flex;
  width: 390px;
  max-width: calc(100vw - 44px);
  max-height: calc(100vh - 110px);
  max-height: calc(100dvh - 110px);
  flex-direction: column;
  overflow: hidden;
  border: 1px solid #d7e4d8;
  border-radius: 18px;
  background: #fcfdf9;
  box-shadow:
    0 14px 44px #214a3a33,
    0 3px 10px #15443312;
  transform-origin: right bottom;
}

.assistant-header {
  display: flex;
  align-items: center;
  gap: 10px;
  min-height: 64px;
  padding: 12px 15px;
  background: linear-gradient(115deg, #1b614e, #397c62);
  color: #fff;
}

.assistant-header h2 {
  font-size: 17px;
  font-weight: 650;
}

.assistant-emblem,
.assistant-close {
  display: grid;
  width: 36px;
  height: 36px;
  place-items: center;
  border-radius: 10px;
}

.assistant-emblem {
  border: 1px solid #c9e8d548;
  background: #e2f3df24;
}

.assistant-close {
  margin-inline-start: auto;
}

.assistant-close:hover {
  background: #e2f3df24;
}

.assistant-tools {
  display: grid;
  grid-template-columns: repeat(5, minmax(0, 1fr));
  gap: 4px;
  padding: 8px 9px;
  border-bottom: 1px solid #e4ebe0;
  background: #f1f6ed;
}

.assistant-tool {
  display: flex;
  min-height: 49px;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 3px;
  padding: 2px;
  border: 1px solid transparent;
  border-radius: 8px;
  color: #4a6255;
  font-size: 12px;
  white-space: nowrap;
}

.assistant-tool:hover {
  background: #e7f0e4;
}

.assistant-tool[aria-pressed="true"] {
  border-color: #cedfce;
  background: #fff;
  color: #155943;
  font-weight: 650;
}

.assistant-body {
  overflow: auto;
  overscroll-behavior: contain;
  padding: 15px;
}

.assistant-form,
.assistant-result {
  display: grid;
  gap: 8px;
}

.assistant-form textarea,
.assistant-result textarea {
  font-size: 14px;
  line-height: 1.55;
}

.assistant-field-label,
.assistant-result-actions {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.assistant-field-label label {
  font-size: 14px;
  font-weight: 600;
}

.assistant-inline-action {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  padding: 5px 0;
  color: #1a624d;
  font-size: 13px;
  white-space: nowrap;
}

.assistant-inline-action:hover {
  text-decoration: underline;
}

.assistant-submit {
  justify-self: start;
  padding: 8px 14px;
  font-size: 14px;
}

.assistant-note,
.assistant-source {
  color: #4b6457;
  font-size: 12px;
}

.assistant-source {
  padding: 2px 7px;
  border-radius: 5px;
  background: #edf4eb;
  white-space: nowrap;
}

.assistant-error {
  color: #963d34;
  font-size: 13px;
}

.assistant-result {
  margin-top: 14px;
  padding-top: 10px;
  border-top: 1px solid #e0e9df;
}

.assistant-sr-only {
  position: absolute;
  width: 1px;
  height: 1px;
  overflow: hidden;
  clip-path: inset(50%);
  white-space: nowrap;
}

.assistant-dock-enter-active,
.assistant-dock-leave-active {
  transition:
    opacity 160ms ease,
    transform 160ms ease;
}

.assistant-dock-enter-from,
.assistant-dock-leave-to {
  opacity: 0;
  transform: scale(0.97) translateY(8px);
}

@media (max-width: 520px) {
  .assistant-anchor {
    inset-inline-end: max(12px, env(safe-area-inset-right));
    bottom: max(12px, env(safe-area-inset-bottom));
  }

  .assistant-panel {
    max-width: calc(100vw - 24px);
    max-height: calc(100dvh - 92px);
  }

  .assistant-body {
    padding: 12px;
  }
}

@media (prefers-reduced-motion: reduce) {
  .assistant-dock-enter-active,
  .assistant-dock-leave-active,
  .assistant-launcher {
    transition: none;
  }

  .assistant-dock-enter-from,
  .assistant-dock-leave-to,
  .assistant-launcher:hover {
    transform: none;
  }
}
</style>
