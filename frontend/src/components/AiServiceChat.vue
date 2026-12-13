<template>
  <button
    v-if="!embedded"
    class="link chat-trigger"
    type="button"
    aria-haspopup="dialog"
    @click="visible = true"
  >
    <MessageCircle :size="16" aria-hidden="true" />
    问问颐养中心
  </button>

  <component
    :is="embedded ? 'div' : AiAssistantDialog"
    v-if="embedded || visible"
    v-bind="
      embedded
        ? { class: 'chat-embedded' }
        : { title: '问问颐养中心', onClose: close }
    "
  >
    <div class="chat-roles" role="group" aria-label="AI 角色设置">
      <button
        v-for="item in assistants"
        :key="item.id"
        type="button"
        :aria-pressed="role === item.id"
        :disabled="busy"
        @click="switchRole(item.id)"
      >
        {{ item.name }}
      </button>
    </div>
    <p class="chat-hint">{{ assistant.hint }}</p>

    <div v-if="!messages.length" class="chat-prompts" aria-label="常见问题">
      <button
        v-for="prompt in assistant.prompts"
        :key="prompt"
        class="secondary"
        type="button"
        :disabled="busy"
        @click="ask(prompt)"
      >
        {{ prompt }}
      </button>
    </div>

    <ol
      v-else
      ref="transcript"
      class="chat-log"
      role="log"
      aria-label="对话记录"
      tabindex="0"
    >
      <li
        v-for="(message, index) in messages"
        :key="index"
        :class="{ 'chat-sent': message.role === 'user' }"
      >
        <strong class="chat-speaker">
          {{ message.role === "user" ? "我" : assistant.name }}
        </strong>
        <p>{{ message.content }}</p>
        <small v-if="message.source" class="chat-source">
          {{ sourceLabels[message.source] }}
        </small>
        <button
          v-if="message.target"
          type="button"
          class="link chat-jump"
          @click="openPage(message.target)"
        >
          打开{{ message.page }} <ArrowRight :size="15" aria-hidden="true" />
        </button>
      </li>
    </ol>

    <p v-if="error" class="modal-error chat-error" role="alert">
      {{ error }}
    </p>
    <p v-if="busy" class="chat-status" role="status">正在找答案，请稍等…</p>

    <form class="chat-form" @submit.prevent="ask()">
      <label>
        <span>你的问题</span>
        <input
          ref="questionField"
          v-model="question"
          type="text"
          maxlength="240"
          :placeholder="assistant.prompts[0]"
          data-dialog-initial
          :readonly="busy"
        />
      </label>
      <button
        class="primary"
        type="submit"
        :disabled="busy || !question.trim()"
      >
        发送
      </button>
    </form>
    <p class="chat-privacy">请勿填写姓名、电话或证件号码。</p>
    <button
      v-if="messages.length"
      class="link chat-reset"
      type="button"
      :disabled="busy"
      @click="reset()"
    >
      重新开始
    </button>
  </component>
</template>

<script setup>
import { ArrowRight, MessageCircle } from "lucide-vue-next";
import { nextTick, onBeforeUnmount, onMounted, ref } from "vue";
import { api } from "../composables/useApi";
import { go } from "../composables/useNavigation";
import { visibleNav, tabsFor } from "../composables/useAppState";
import {
  role,
  assistants,
  assistant,
  chooseRole,
  messages,
  busy,
} from "../composables/useServiceChat";
import AiAssistantDialog from "./AiAssistantDialog.vue";

defineProps({ embedded: Boolean });

const emit = defineEmits(["navigate"]);
const sourceLabels = {
  ai: "助手回答",
  system: "来自院内系统",
  "knowledge-base": "中心常见问题",
};
const visible = ref(false);
const question = ref("");
const error = ref("");
const transcript = ref(null);
const questionField = ref(null);
let activeRequest;

function close() {
  activeRequest?.abort();
  error.value = "";
  visible.value = false;
}

function switchRole(id) {
  chooseRole(id);
  error.value = "";
  question.value = "";
  nextTick(scrollToLast);
}

function scrollToLast() {
  if (transcript.value)
    transcript.value.scrollTop = transcript.value.scrollHeight;
}

// 只接受现有菜单里当前账号能打开的页面。
function findPage(name) {
  if (!name) return;
  for (const section of visibleNav.value) {
    if (section.name === name) return [section.id];
    const tab = tabsFor(section.id).find((item) => item[1] === name);
    if (tab) return [section.id, tab[0]];
  }
}

function openPage(target) {
  close();
  emit("navigate");
  go(...target);
}

async function reset() {
  if (busy.value) return;
  busy.value = true;
  error.value = "";
  const request = new AbortController();
  activeRequest = request;
  try {
    await api(
      "/ai/service-chat/" + role.value + "/reset",
      "POST",
      {},
      request.signal,
    );
    if (request.signal.aborted) return;
    messages.value = [];
    question.value = "";
    questionField.value?.focus();
  } catch (failure) {
    if (!request.signal.aborted) error.value = failure.message;
  } finally {
    busy.value = false;
    activeRequest = undefined;
  }
}

async function ask(prompt = question.value) {
  const text = prompt.trim();
  if (busy.value || !text) return;

  const history = messages.value
    .slice(-4)
    .map(({ role, content }) => ({ role, content: content.slice(0, 600) }));
  const request = new AbortController();
  activeRequest = request;
  busy.value = true;
  error.value = "";

  try {
    const { answer, source, page } = await api(
      "/ai/service-chat",
      "POST",
      { question: text, history, role: role.value },
      request.signal,
    );
    if (request.signal.aborted) return;

    messages.value = [
      ...messages.value.slice(-10),
      { role: "user", content: text },
      {
        role: "assistant",
        content: answer,
        source,
        page,
        target: findPage(page),
      },
    ];
    question.value = "";
    await nextTick();
    scrollToLast();
    questionField.value?.focus({ preventScroll: true });
  } catch (failure) {
    if (!request.signal.aborted) error.value = failure.message;
  } finally {
    activeRequest = undefined;
    busy.value = false;
  }
}

onMounted(scrollToLast);
onBeforeUnmount(() => activeRequest?.abort());
</script>

<style scoped>
.chat-roles {
  display: flex;
  padding: 4px;
  gap: 3px;
  background: #edf3e9;
  border-radius: 12px;
  margin-bottom: 12px;
}
.chat-roles button {
  flex: 1;
  border: none;
  border-radius: 9px;
  padding: 9px 0;
  background: transparent;
  color: #486750;
  font-size: 14px;
  white-space: nowrap;
}
.chat-roles button[aria-pressed="true"] {
  color: #185d45;
  background: white;
  font-weight: 600;
  box-shadow: 0 1px 5px #254f3419;
}
.chat-privacy {
  margin: 8px 0 0;
  color: #627666;
  font-size: 13px;
}
.chat-jump {
  padding: 6px 0 0;
  font-size: 14px;
}
.chat-trigger {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  flex-shrink: 0;
  white-space: nowrap;
}

.chat-hint,
.chat-status {
  color: #526b5d;
  font-size: 14px;
  line-height: 1.6;
}

.chat-prompts {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-top: 16px;
}

.chat-prompts .secondary {
  padding: 7px 10px;
  font-size: 14px;
}

.chat-log {
  display: grid;
  justify-items: start;
  gap: 10px;
  max-height: min(35vh, 310px);
  margin: 16px 0 0;
  padding: 12px;
  overflow: auto;
  border: 1px solid var(--line);
  border-radius: 10px;
  background: #fafbf8;
  list-style: none;
}

.chat-log li {
  max-width: 96%;
  padding: 9px 12px;
  border: 1px solid #e6ede6;
  border-radius: 8px;
  background: #fff;
  overflow-wrap: anywhere;
}

.chat-log .chat-sent {
  justify-self: end;
  background: var(--mint);
}

.chat-speaker {
  display: block;
  margin-bottom: 3px;
  color: var(--green-dark);
  font-size: 13px;
}

.chat-log p {
  white-space: pre-wrap;
  line-height: 1.6;
}

.chat-source {
  display: block;
  margin-top: 6px;
  color: #526b5d;
}

.chat-form {
  display: flex;
  align-items: end;
  gap: 10px;
  margin-top: 16px;
}

.chat-form label {
  flex: 1;
  min-width: 0;
}

.chat-form label span {
  display: block;
  margin-bottom: 6px;
  font-weight: 600;
  font-size: 14px;
}

.chat-form .primary {
  flex-shrink: 0;
  white-space: nowrap;
}

.chat-error,
.chat-status {
  margin: 12px 0 0;
}

.chat-reset {
  margin: 8px 0 0 -8px;
}
.chat-embedded .chat-log {
  max-height: min(31vh, 260px);
}

.chat-embedded input {
  width: 100%;
  min-width: 0;
}
</style>
