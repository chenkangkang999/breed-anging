<template>
  <button
    v-if="!embedded"
    class="secondary shift-trigger"
    type="button"
    aria-haspopup="dialog"
    @click="visible = true"
  >
    <ClipboardList :size="16" aria-hidden="true" />
    护理交班草稿
  </button>

  <component
    :is="embedded ? 'div' : AiAssistantDialog"
    v-if="embedded || visible"
    v-bind="
      embedded
        ? { class: 'shift-embedded' }
        : { title: '护理交班草稿', onClose: close }
    "
  >
    <p class="shift-hint">
      填一下这班完成了几件事、还有几件要跟进。请别写姓名、电话或病情。
    </p>

    <form class="shift-form" @submit.prevent="generate">
      <div class="shift-counts">
        <label v-for="field in countFields" :key="field.key">
          <span>{{ field.label }}</span>
          <input
            v-model.number="counts[field.key]"
            type="number"
            inputmode="numeric"
            min="0"
            max="999"
            step="1"
            required
            :readonly="busy"
          />
        </label>
      </div>
      <label>
        <span>还想交代的事（可以不填）</span>
        <textarea
          v-model="note"
          maxlength="160"
          rows="2"
          placeholder="比如：请接班同事看看用品够不够。"
          :readonly="busy"
        ></textarea>
      </label>

      <p v-if="error" class="modal-error shift-error" role="alert">
        {{ error }}
      </p>
      <div class="shift-actions">
        <button class="primary" type="submit" :disabled="busy">
          {{ busy ? "正在生成…" : "生成草稿" }}
        </button>
        <span v-if="busy" class="shift-hint" role="status"
          >正在写交班草稿，请稍等。</span
        >
      </div>
    </form>

    <section v-if="draft" class="shift-result" aria-live="polite">
      <div class="shift-result-heading">
        <h3>请看一看交班草稿</h3>
        <span>{{
          draft.source === "ai" ? "助手写的" : "按常用格式整理"
        }}</span>
      </div>
      <label>
        <span class="shift-hint">可以直接修改下面的文字。</span>
        <textarea v-model="draft.answer" rows="5"></textarea>
      </label>
    </section>
  </component>
</template>

<script setup>
import { ClipboardList } from "lucide-vue-next";
import { onBeforeUnmount, reactive, ref } from "vue";
import { api } from "../composables/useApi";
import AiAssistantDialog from "./AiAssistantDialog.vue";

defineProps({ embedded: Boolean });

const countFields = [
  { key: "completed", label: "已经做完" },
  { key: "pending", label: "还没做完" },
  { key: "attention", label: "要提醒接班的人" },
];
const counts = reactive({ completed: 0, pending: 0, attention: 0 });
const visible = ref(false);
const note = ref("");
const draft = ref(null);
const busy = ref(false);
const error = ref("");
let activeRequest;

function close() {
  activeRequest?.abort();
  visible.value = false;
  Object.assign(counts, { completed: 0, pending: 0, attention: 0 });
  note.value = "";
  draft.value = null;
  error.value = "";
}

async function generate() {
  if (busy.value) return;

  const request = new AbortController();
  activeRequest = request;
  busy.value = true;
  error.value = "";
  draft.value = null;

  try {
    const result = await api(
      "/ai/shift-draft",
      "POST",
      { ...counts, note: note.value.trim() },
      request.signal,
    );
    if (!request.signal.aborted) draft.value = result;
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
.shift-trigger {
  flex-shrink: 0;
  margin-inline-start: auto;
  white-space: nowrap;
}

.shift-hint {
  color: #526b5d;
  font-size: 14px;
  line-height: 1.6;
}

.shift-form {
  display: grid;
  gap: 14px;
  margin-top: 16px;
}

.shift-counts {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 10px;
}

.shift-form label > span,
.shift-result label > span {
  display: block;
  margin-bottom: 6px;
  font-size: 14px;
}

.shift-form label > span {
  font-weight: 600;
}

.shift-actions,
.shift-result-heading {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 10px;
}

.shift-error {
  margin: 0;
}

.shift-result {
  margin-top: 18px;
  padding-top: 16px;
  border-top: 1px solid var(--line);
}

.shift-result-heading {
  justify-content: space-between;
  margin-bottom: 8px;
}

.shift-result-heading h3 {
  font-size: 15px;
}

.shift-result-heading span {
  color: var(--green-dark);
  font-size: 13px;
}

@media (max-width: 430px) {
  .shift-counts {
    grid-template-columns: 1fr;
  }
}
.shift-embedded .shift-counts {
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 8px;
}

.shift-embedded .shift-counts label,
.shift-embedded input {
  min-width: 0;
}

.shift-embedded input,
.shift-embedded textarea {
  width: 100%;
}
</style>
