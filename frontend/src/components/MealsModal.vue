<template>
  <Teleport to="body">
    <Transition name="surface-dialog">
      <div
        v-if="modal"
        class="modal-backdrop motion-dialog"
        @click.self="emit('close')"
      >
        <form
          v-dialog-focus="{
            close: () => emit('close'),
            kind: modal.type,
            error: confirmDelete ? '' : error,
          }"
          class="modal meal-modal"
          @submit.prevent="emit('save')"
          role="dialog"
          aria-modal="true"
          tabindex="-1"
          :aria-label="modalTitle"
          :aria-describedby="
            error && !confirmDelete ? 'meal-dialog-error' : undefined
          "
          :aria-hidden="confirmDelete ? true : undefined"
        >
          <div class="modal-header">
            <h2>{{ modalTitle }}</h2>
            <button
              type="button"
              class="meal-close"
              aria-label="关闭"
              :disabled="busy"
              @click="emit('close')"
            >
              <X :size="21" />
            </button>
          </div>
          <div class="modal-content">
            <div
              v-if="error && !confirmDelete"
              id="meal-dialog-error"
              class="modal-error"
              role="alert"
              tabindex="-1"
              data-dialog-error
            >
              {{ error }}
            </div>
            <template v-if="modal.type === 'meal'">
              <p class="form-help">
                每个餐次可安排多道食品；食品名称与价格在食品库中统一维护。
              </p>
              <div class="form-grid">
                <label class="field"
                  ><span>星期 <b>*</b></span
                  ><select v-model="form.weekDay" required>
                    <option v-for="day in days" :key="day">{{ day }}</option>
                  </select></label
                >
                <label class="field"
                  ><span>餐次 <b>*</b></span
                  ><select v-model="form.mealType" required>
                    <option
                      v-for="type in mealTypes"
                      :key="type.id"
                      :value="type.id"
                    >
                      {{ type.name }}
                    </option>
                  </select></label
                >
                <label class="field full"
                  ><span>食品 <b>*</b></span
                  ><select v-model="form.foodId" required>
                    <option disabled value="">请选择食品</option>
                    <option
                      v-for="food in foods"
                      :key="food.id"
                      :value="food.id"
                    >
                      {{ food.foodName }} · {{ food.foodType }} · ¥{{
                        Number(food.price || 0).toFixed(2)
                      }}
                    </option></select
                  ><small v-if="!foods.length" class="no-foods"
                    >食品库为空，请先在「食品库」中添加食品。</small
                  ></label
                >
                <label class="field full"
                  ><span>口味</span
                  ><input
                    v-model="form.taste"
                    maxlength="30"
                    list="meal-tastes"
                    placeholder="如：少盐、少糖、清淡"
                  /><datalist id="meal-tastes">
                    <option>清淡</option>
                    <option>少盐</option>
                    <option>少糖</option>
                    <option>多糖</option>
                    <option>多盐</option>
                  </datalist></label
                >
              </div>
              <div
                v-if="form.foodId && foodById(form.foodId)"
                class="meal-selection-preview"
              >
                <span><UtensilsCrossed :size="21" /></span>
                <div>
                  <strong>{{ foodById(form.foodId).foodName }}</strong
                  ><small
                    >{{ form.weekDay }} ·
                    {{
                      mealTypes.find((t) => t.id === Number(form.mealType))
                        ?.name
                    }}
                    · {{ form.taste || "清淡" }}</small
                  >
                </div>
                <Leaf
                  v-if="Number(foodById(form.foodId).isHalal) === 1"
                  :size="18"
                />
              </div>
            </template>
            <template v-else-if="modal.type === 'food'">
              <div class="form-grid">
                <label class="field full"
                  ><span>食品名称 <b>*</b></span
                  ><input
                    v-model="form.foodName"
                    required
                    maxlength="30"
                    placeholder="如：山药小米粥"
                /></label>
                <label class="field"
                  ><span>食品类型 <b>*</b></span
                  ><input
                    v-model="form.foodType"
                    required
                    maxlength="30"
                    list="food-categories"
                    placeholder="如：主食、荤菜、素菜"
                  /><datalist id="food-categories">
                    <option>主食</option>
                    <option>荤菜</option>
                    <option>素菜</option>
                    <option>汤羹</option>
                    <option>水果</option>
                    <option>饮品</option>
                    <option>点心</option>
                  </datalist></label
                >
                <label class="field"
                  ><span>单价（元） <b>*</b></span
                  ><input
                    v-model="form.price"
                    required
                    type="number"
                    min="0"
                    max="99999"
                    step="0.01"
                    inputmode="decimal"
                /></label>
                <label class="field full"
                  ><span>清真食品</span
                  ><select v-model="form.isHalal">
                    <option :value="0">否 · 普通食品</option>
                    <option :value="1">是 · 清真食品</option>
                  </select></label
                >
                <label class="field full"
                  ><span>食品图片地址（选填）</span
                  ><input
                    v-model="form.foodImg"
                    maxlength="500"
                    placeholder="https://… 或项目中的图片路径"
                  /><small class="field-caption"
                    >留空时显示食品图标。</small
                  ></label
                >
              </div>
            </template>
            <template v-else>
              <p class="form-help">
                记录客户的饮食喜好、过敏和忌口信息，便于制定更贴心的餐食安排。
              </p>
              <div class="form-grid">
                <label class="field full"
                  ><span>客户 <b>*</b></span
                  ><select
                    v-model="form.customerId"
                    required
                    :disabled="!!modal.id"
                  >
                    <option disabled value="">请选择客户</option>
                    <option
                      v-for="customer in customers"
                      :key="customer.id"
                      :value="customer.id"
                    >
                      {{ customer.customerName
                      }}{{
                        customer.roomNo ? ` · ${customer.roomNo} 房间` : ""
                      }}
                    </option>
                  </select></label
                >
                <label class="field full"
                  ><span>饮食喜好</span
                  ><textarea
                    v-model="form.preferences"
                    maxlength="255"
                    placeholder="如：喜欢软食、清蒸鱼，偏好清淡口味"
                  />
                </label>
                <label class="field full"
                  ><span>注意事项</span
                  ><textarea
                    v-model="form.attention"
                    maxlength="255"
                    placeholder="如：花生过敏、低盐少糖、不宜食用过硬食物"
                  />
                </label>
                <label class="field full"
                  ><span>备注</span
                  ><input
                    v-model="form.remark"
                    maxlength="255"
                    placeholder="补充说明（选填）"
                /></label>
              </div>
            </template>
          </div>
          <div class="modal-footer meal-modal-footer">
            <button
              v-if="modal.type === 'meal' && modal.id"
              type="button"
              class="delete-schedule"
              :disabled="busy"
              @click="emit('removeMeal')"
            >
              <Trash2 :size="16" />删除安排</button
            ><button
              type="button"
              class="secondary"
              :disabled="busy"
              @click="emit('close')"
            >
              取消</button
            ><button
              class="primary"
              type="submit"
              :disabled="busy || (modal.type === 'meal' && !foods.length)"
            >
              <Check :size="16" />{{ busy ? "正在保存…" : "确认保存" }}
            </button>
          </div>
        </form>
      </div>
    </Transition>
    <Transition name="surface-dialog">
      <div
        v-if="confirmDelete"
        class="modal-backdrop motion-dialog delete-overlay"
        @click.self="emit('closeDelete')"
      >
        <div
          v-dialog-focus="{ close: () => emit('closeDelete'), error }"
          class="modal delete-modal"
          role="alertdialog"
          aria-modal="true"
          tabindex="-1"
          aria-label="确认删除"
          :aria-describedby="
            error
              ? 'meal-delete-error meal-delete-question'
              : 'meal-delete-question'
          "
        >
          <div class="modal-header">
            <h2>确认删除</h2>
            <button
              class="meal-close"
              aria-label="关闭"
              :disabled="busy"
              @click="emit('closeDelete')"
            >
              <X :size="21" />
            </button>
          </div>
          <div class="modal-content">
            <div
              v-if="error"
              id="meal-delete-error"
              class="modal-error"
              role="alert"
              tabindex="-1"
              data-dialog-error
            >
              {{ error }}
            </div>
            <p id="meal-delete-question" class="delete-question">
              确定删除「{{ confirmDelete.name }}」吗？
            </p>
            <p class="delete-description">
              {{
                confirmDelete.type === "food"
                  ? "已在食谱中使用的食品不可直接删除，请先移除相关膳食安排。"
                  : "删除后将无法恢复，请确认后继续。"
              }}
            </p>
          </div>
          <div class="modal-footer">
            <button
              class="secondary"
              data-dialog-initial
              :disabled="busy"
              @click="emit('closeDelete')"
            >
              取消</button
            ><button
              class="danger-primary"
              :disabled="busy"
              @click="emit('doDelete')"
            >
              {{ busy ? "正在删除…" : "确认删除" }}
            </button>
          </div>
        </div>
      </div>
    </Transition>
  </Teleport>
</template>

<script setup>
/**
 * 膳食弹窗：新增 / 编辑表单（膳食安排 / 食品 / 饮食档案）与删除确认。
 * 表单数据由父组件（useMeals）持有，本组件通过 emit 上报动作。
 */
import { Check, Leaf, Trash2, UtensilsCrossed, X } from "lucide-vue-next";
import vDialogFocus from "../dialogFocus.js";

const props = defineProps({
  modal: { type: Object, default: null },
  confirmDelete: { type: Object, default: null },
  form: { type: Object, required: true },
  busy: Boolean,
  error: { type: String, default: "" },
  days: { type: Array, required: true },
  mealTypes: { type: Array, required: true },
  foods: { type: Array, default: () => [] },
  customers: { type: Array, default: () => [] },
  modalTitle: { type: String, default: "" },
});
const emit = defineEmits(["save", "close", "closeDelete", "removeMeal", "doDelete"]);

/** 食品 id -> 食品记录（用于选择预览）。 */
const foodById = (id) => props.foods.find((f) => Number(f.id) === Number(id));
</script>

<style scoped>
.meal-modal {
  width: 590px;
}
.meal-close {
  display: flex;
  color: #a0ada2;
  padding: 5px;
  border-radius: 6px;
}
.meal-close:hover {
  background: #f1f5ef;
  color: #517c59;
}
.field b {
  font-size: 12px;
  color: #bd8b77;
  font-weight: 400;
}
.field-caption,
.no-foods {
  display: block;
  font-size: 11px;
  color: #a5b09d;
  margin-top: 9px;
  line-height: 1.7;
}
.no-foods {
  color: #b88c60;
}
.meal-selection-preview {
  display: flex;
  align-items: center;
  gap: 13px;
  background: #f1f6ed;
  border: 1px solid #e4edde;
  border-radius: 10px;
  padding: 16px 18px;
  margin-top: 23px;
  color: #84a06c;
}
.meal-selection-preview > span {
  width: 37px;
  height: 37px;
  display: grid;
  place-items: center;
  border-radius: 9px;
  background: #e5eedb;
}
.meal-selection-preview strong {
  display: block;
  font-size: 14px;
  font-weight: 550;
  color: #6d8860;
}
.meal-selection-preview small {
  display: block;
  margin-top: 6px;
  font-size: 12px;
  color: #9eaf92;
}
.meal-selection-preview > svg {
  margin-left: auto;
}
.meal-modal-footer {
  align-items: center;
}
.delete-schedule {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 13px;
  color: #c17b6c;
  margin-right: auto;
  padding: 8px 0;
}
.delete-schedule:hover {
  color: #aa5c4b;
}
.delete-overlay {
  z-index: 110;
}
.delete-modal {
  width: 470px;
}
.delete-question {
  font-size: 15px;
  line-height: 1.9;
  color: #5b7862;
  overflow-wrap: anywhere;
}
.delete-description {
  font-size: 13px;
  color: #a2b09f;
  line-height: 1.9;
  margin-top: 10px;
}
.danger-primary {
  background: #bc7465;
  color: white;
  padding: 11px 20px;
  border-radius: 8px;
}
.danger-primary:hover {
  background: #a86456;
}
@media (max-width: 650px) {
  .meal-modal-footer {
    flex-wrap: wrap;
    gap: 9px;
  }
  .delete-schedule {
    font-size: 12px;
  }
  .modal-footer .primary,
  .modal-footer .secondary {
    font-size: 13px;
    padding: 10px 13px;
  }
  .meal-modal {
    width: 100%;
  }
}
</style>
