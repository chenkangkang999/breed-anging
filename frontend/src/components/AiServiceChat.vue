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
    <p class="chat-hint">
      入住要带什么、家属怎么来看望、吃饭有忌口怎么办，都可以问。请不要填姓名或电话。
    </p>

    <div v-if="!messages.length" class="chat-prompts" aria-label="常见问题">
      <button
        v-for="prompt in prompts"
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
          {{ message.role === "user" ? "我" : "院务助手" }}
        </strong>
        <p>{{ message.content }}</p>
        <small v-if="message.source" class="chat-source">
          {{ message.source === "ai" ? "助手回答" : "中心常见问题" }}
        </small>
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
          placeholder="例如：入住时需要带什么？"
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
import { MessageCircle } from "lucide-vue-next";
import { nextTick, onBeforeUnmount, ref } from "vue";
import { api } from "../composables/useApi";
import AiAssistantDialog from "./AiAssistantDialog.vue";

defineProps({ embedded: Boolean });

const prompts = [
  "入住需要准备哪些材料？",
  "家属来探望，要先问清楚什么？",
  "老人有忌口，应该告诉谁？",
];
const visible = ref(false);
const question = ref("");
const messages = ref([]);
const busy = ref(false);
const error = ref("");
const transcript = ref(null);
const questionField = ref(null);
let activeRequest;

function close() {
  activeRequest?.abort();
  error.value = "";
  visible.value = false;
}

function reset() {
  messages.value = [];
  question.value = "";
  error.value = "";
  questionField.value?.focus();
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
    const { answer, source } = await api(
      "/ai/service-chat",
      "POST",
      { question: text, history },
      request.signal,
    );
    if (request.signal.aborted) return;

    messages.value = [
      ...messages.value.slice(-10),
      { role: "user", content: text },
      { role: "assistant", content: answer, source },
    ];
    question.value = "";
    await nextTick();
    if (transcript.value)
      transcript.value.scrollTop = transcript.value.scrollHeight;
    questionField.value?.focus({ preventScroll: true });
  } catch (failure) {
    if (!request.signal.aborted) error.value = failure.message;
  } finally {
    activeRequest = undefined;
    busy.value = false;
  }
}

onBeforeUnmount(() => activeRequest?.abort());
</script>

<style scoped>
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
  font-size: 13px;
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
  max-height: min(27vh, 210px);
}

.chat-embedded input {
  width: 100%;
  min-width: 0;
}
</style>
