<template>
  <Teleport to="body">
    <div class="modal-backdrop" @click.self="emit('close')">
      <section
        v-dialog-focus="{ close: () => emit('close') }"
        class="modal assistant-dialog"
        role="dialog"
        aria-modal="true"
        :aria-labelledby="titleId"
        tabindex="-1"
      >
        <header class="modal-header">
          <h2 :id="titleId">{{ title }}</h2>
          <button
            class="icon-button"
            type="button"
            aria-label="关闭"
            @click="emit('close')"
          >
            <X :size="18" aria-hidden="true" />
          </button>
        </header>
        <div class="modal-content">
          <slot />
        </div>
      </section>
    </div>
  </Teleport>
</template>

<script setup>
import { X } from "lucide-vue-next";
import { useId } from "vue";
import vDialogFocus from "../dialogFocus.js";

defineProps({ title: { type: String, required: true } });
const emit = defineEmits(["close"]);
const titleId = useId();
</script>

<style scoped>
.assistant-dialog {
  width: 620px;
}
</style>
