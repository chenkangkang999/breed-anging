<template>
  <!-- 通用弹窗：表单 / 详情 / 删除确认 / 退出登录 -->
  <Transition name="surface-dialog">
    <div
      v-if="modal"
      class="modal-backdrop motion-dialog"
      @mousedown.self="closeModal"
    >
      <section
        v-dialog-focus="{
          close: closeModal,
          kind: modal.kind,
          error: modalError,
        }"
        class="modal"
        :role="modal.kind === 'delete' ? 'alertdialog' : 'dialog'"
        aria-modal="true"
        tabindex="-1"
        :aria-describedby="
          modalError
            ? 'workspace-dialog-error'
            : modal.kind === 'delete'
              ? 'workspace-delete-question'
              : undefined
        "
        :aria-label="modalTitle || '确认退出'"
      >
        <div class="modal-header">
          <h2>{{ modal.kind === "logout" ? "退出登录" : modalTitle }}</h2>
          <button class="icon-button" title="关闭弹窗" @click="closeModal">
            <X :size="18" />
          </button>
        </div>
        <form
          v-if="modalFields.length || modal.kind === 'delete'"
          @submit.prevent="save"
        >
          <div class="modal-content">
            <div
              v-if="modalError"
              id="workspace-dialog-error"
              class="modal-error"
              role="alert"
              tabindex="-1"
              data-dialog-error
            >
              {{ modalError }}
            </div>
            <p
              v-if="modal.kind === 'delete'"
              id="workspace-delete-question"
              class="form-help"
              style="font-size: 15px; color: #506e59"
            >
              确认{{
                ["outings", "checkouts"].includes(modal.collection)
                  ? "撤回这条待审批申请"
                  : "移除这条记录"
              }}？此操作会保存到数据库，请确认后继续。
            </p>
            <p v-if="modal.kind === 'assign'" class="form-help">
              为
              {{
                modal.row.customerName
              }}
              分配健康管家；选择“未设置”可移除当前管家。
            </p>
            <p v-if="modal.kind === 'customerLevel'" class="form-help">
              设置
              {{
                modal.row.customerName
              }}
              的护理级别。更换或移除级别会同步移除原级别关联服务。
            </p>
            <p v-if="modal.kind === 'renew'" class="form-help">
              {{ customerName(modal.row.customerId) }} ·
              {{ itemName(modal.row.itemId) }}，当前剩余
              {{ modal.row.nurseNumber }} 次。
            </p>
            <!-- AI 外出风险评审（仅外出审批弹窗） -->
            <div
              v-if="modal.kind === 'approval' && modal.collection === 'outings'"
              class="ai-risk-box"
              :class="approvalRisk ? approvalRisk.riskLevel.toLowerCase() : 'loading'"
            >
              <template v-if="approvalRisk">
                <div class="risk-head">
                  <ShieldAlert :size="17" />
                  <strong>
                    AI 外出风险评审：{{ levelText(approvalRisk) }}（{{
                      approvalRisk.riskScore
                    }}
                    分）
                  </strong>
                </div>
                <p class="risk-advice">{{ approvalRisk.aiSuggestion }}</p>
              </template>
              <p v-else-if="riskError" class="risk-error">
                {{ riskError }}
                <button
                  type="button"
                  class="risk-retry"
                  @click="loadRisk(modal.row.id)"
                >
                  重试
                </button>
              </p>
              <p v-else class="risk-loading">
                <LoaderCircle :size="14" class="spin" />
                AI 正在评估外出风险…
              </p>
            </div>
            <div class="form-grid">
              <label
                v-for="field in modalFields"
                :key="field.key"
                class="field"
                :class="{ full: field.full }"
                ><span
                  >{{ field.label }}
                  <em
                    v-if="
                      field.required &&
                      !(
                        modal.kind === 'users' &&
                        modal.row &&
                        field.key === 'password'
                      )
                    "
                    class="required"
                    >*</em
                  ></span
                ><select
                  v-if="field.type === 'select'"
                  v-model="form[field.key]"
                  :required="field.required"
                >
                  <option value="">
                    {{ field.required ? "请选择" : "未设置" }}
                  </option>
                  <option
                    v-for="o in optionList(field)"
                    :key="String(o.value)"
                    :value="o.value"
                  >
                    {{ o.label }}
                  </option></select
                ><textarea
                  v-else-if="field.type === 'textarea'"
                  v-model="form[field.key]"
                  :required="field.required"
                  :placeholder="`请输入${field.label}`" />
                <div
                  v-else-if="field.type === 'checkboxes'"
                  class="checkbox-grid"
                >
                  <label v-for="o in optionList(field)" :key="o.value"
                    ><input
                      type="checkbox"
                      v-model="form[field.key]"
                      :value="o.value"
                    />{{ o.label }}</label
                  ><span v-if="!optionList(field).length" class="muted"
                    >暂无可选项目，请先创建启用的护理项目。</span
                  >
                </div>
                <input
                  v-else
                  v-model="form[field.key]"
                  :type="field.type"
                  :min="field.min"
                  :max="field.max"
                  :step="field.step"
                  :maxlength="field.maxLength"
                  :required="
                    field.required &&
                    !(
                      modal.kind === 'users' &&
                      modal.row &&
                      field.key === 'password'
                    )
                  "
                  :placeholder="
                    field.key === 'password' && modal.row
                      ? '留空保留原密码'
                      : `请输入${field.label}`
                  "
              /></label>
            </div>
          </div>
          <div class="modal-footer">
            <button
              class="secondary"
              type="button"
              :data-dialog-initial="modal.kind === 'delete' ? '' : undefined"
              @click="closeModal"
            >
              取消
            </button>
            <button class="primary" :disabled="busy" type="submit">
              <LoaderCircle v-if="busy" class="spinning" :size="15" />
              {{
                busy
                  ? "正在保存…"
                  : modal.kind === "delete"
                    ? "确认移除"
                    : "确认保存"
              }}
            </button>
          </div>
        </form>
        <template v-else-if="modal.kind === 'detail'">
          <div class="modal-content">
            <div class="detail-banner">
              <div class="avatar">{{ modal.row.customerName.slice(-1) }}</div>
              <div>
                <h3>{{ modal.row.customerName }}</h3>
                <p>
                  {{ modal.row.customerSex }} · {{ modal.row.customerAge }}岁 ·
                  {{ bedName(modal.row.bedId) }} ·
                  {{ levelName(modal.row.levelId) }}
                </p>
              </div>
              <span class="badge" style="margin-left: auto">{{
                modal.row.status
              }}</span>
            </div>
            <div class="detail-grid">
              <div v-for="[key, label] in infoFields" :key="key">
                <label>{{ label }}</label>
                <p>{{ modal.row[key] || "未填写" }}</p>
              </div>
              <div>
                <label>健康管家</label>
                <p>{{ caregiverName(modal.row.userId) }}</p>
              </div>
            </div>
          </div>
          <div class="modal-footer">
            <button class="primary" @click="closeModal">我知道了</button>
          </div>
        </template>
        <template v-else-if="modal.kind === 'bedDetail'">
          <div class="modal-content">
            <div class="detail-banner">
              <BedDouble :size="35" :stroke-width="1.3" />
              <div>
                <h3>{{ modal.row.roomNo }} · {{ modal.row.bedNo }}</h3>
                <p>
                  {{ String(modal.row.floor).replace("F", "") }}楼 · 温馨双人间
                </p>
              </div>
              <span
                class="badge"
                :class="badgeClass(modal.row.status)"
                style="margin-left: auto"
                >{{ modal.row.status }}</span
              >
            </div>
            <div v-if="modal.customer" class="detail-grid">
              <div>
                <label>入住客户</label>
                <p>{{ modal.customer.customerName }}</p>
              </div>
              <div>
                <label>护理级别</label>
                <p>{{ levelName(modal.customer.levelId) }}</p>
              </div>
              <div>
                <label>入住日期</label>
                <p>{{ modal.customer.checkinDate }}</p>
              </div>
              <div>
                <label>合同到期</label>
                <p>{{ modal.customer.expirationDate }}</p>
              </div>
              <div>
                <label>健康管家</label>
                <p>{{ caregiverName(modal.customer.userId) }}</p>
              </div>
              <div>
                <label>联系电话</label>
                <p>{{ modal.customer.contactTel }}</p>
              </div>
            </div>
            <div v-else class="empty">
              这张床位正静候新的相遇。<br />可通过“客户管理 →
              新增入住”办理登记。
            </div>
          </div>
          <div class="modal-footer">
            <button class="secondary" @click="closeModal">关闭</button>
            <button
              v-if="modal.customer && isAdmin"
              class="primary"
              @click="open('transfer', modal.customer)"
            >
              调换床位
            </button>
            <button
              v-if="!modal.customer && isAdmin"
              class="primary"
              @click="checkinBed"
            >
              办理入住
            </button>
          </div>
        </template>
        <template v-else-if="modal.kind === 'application'">
          <div class="modal-content">
            <div class="detail-banner">
              <ClipboardCheck :size="30" />
              <div>
                <h3>{{ customerName(modal.row.customerId) }}</h3>
                <p>
                  {{
                    modal.collection === "outings" ? "外出申请" : "退住申请"
                  }}
                  · {{ value(modal.row, "auditStatus") }}
                </p>
              </div>
            </div>
            <div class="detail-grid">
              <div
                v-for="field in forms[modal.collection].filter(
                  (f) => f.key !== 'customerId',
                )"
                :key="field.key"
              >
                <label>{{ field.label }}</label>
                <p>
                  {{
                    modal.row[field.key]?.replace?.("T", " ") ||
                    modal.row[field.key] ||
                    "—"
                  }}
                </p>
              </div>
              <div>
                <label>审批人</label>
                <p>{{ modal.row.auditPerson || "—" }}</p>
              </div>
              <div>
                <label>审批时间</label>
                <p>{{ modal.row.auditTime?.replace("T", " ") || "—" }}</p>
              </div>
              <div v-if="modal.row.actualReturnTime">
                <label>实际回院时间</label>
                <p>{{ modal.row.actualReturnTime.replace("T", " ") }}</p>
              </div>
            </div>
          </div>
          <div class="modal-footer">
            <button class="primary" @click="closeModal">关闭</button>
          </div>
        </template>
        <template v-else-if="modal.kind === 'recordDetail'">
          <div class="modal-content">
            <div class="detail-banner">
              <HeartPulse :size="32" />
              <div>
                <h3>{{ value(modal.row, "customer") }}</h3>
                <p>
                  {{ value(modal.row, "item") }} ·
                  {{ modal.row.nursingCount }} 次
                </p>
              </div>
            </div>
            <div class="detail-grid">
              <div>
                <label>护理时间</label>
                <p>{{ modal.row.nursingTime.replace("T", " ") }}</p>
              </div>
              <div>
                <label>护理人员</label>
                <p>{{ value(modal.row, "caregiver") }}</p>
              </div>
              <div style="grid-column: 1/-1">
                <label>护理内容</label>
                <p>{{ modal.row.nursingContent }}</p>
              </div>
            </div>
          </div>
          <div class="modal-footer">
            <button class="primary" @click="closeModal">关闭</button>
          </div>
        </template>
        <template v-else-if="modal.kind === 'logout'">
          <div class="modal-content">
            <p>确认退出当前账号？所有已保存的数据会保留。</p>
          </div>
          <div class="modal-footer">
            <button class="secondary" data-dialog-initial @click="closeModal">
              取消
            </button>
            <button class="primary" @click="logout">退出登录</button>
          </div>
        </template>
      </section>
    </div>
  </Transition>
</template>

<script setup>
/**
 * 通用弹窗宿主：表单 / 详情（客户、床位、申请、护理记录）/ 删除确认 / 退出登录。
 * 表单字段由 config.js 的 forms 元数据驱动，保存逻辑在 useModal。
 */
import { X, LoaderCircle, BedDouble, ClipboardCheck, HeartPulse, ShieldAlert } from "lucide-vue-next";
import { ref, watch } from "vue";
import vDialogFocus from "../dialogFocus.js";
import { useAppState } from "../composables/useAppState";
import { useModal } from "../composables/useModal";
import { useLookup } from "../composables/useLookup";
import { useApi } from "../composables/useApi";
import { useOutingRisk } from "../composables/useOutingRisk";
import { forms } from "../config";

const { modal, isAdmin } = useAppState();
const {
  modalFields,
  modalError,
  modalTitle,
  form,
  busy,
  closeModal,
  save,
  optionList,
  open,
  checkinBed,
} = useModal();
const {
  customerName,
  itemName,
  bedName,
  levelName,
  caregiverName,
  value,
  badgeClass,
  infoFields,
} = useLookup();
const { logout } = useApi();
const { riskOf, levelText } = useOutingRisk();

/** 审批弹窗打开外出申请时，自动拉取 AI 风险评审结果。 */
const approvalRisk = ref(null);
/** 风险评审请求失败时的提示（失败不阻塞人工审批）。 */
const riskError = ref("");

/** 拉取指定外出申请的 AI 风险评审；失败时展示提示并可重试。 */
async function loadRisk(id) {
  riskError.value = "";
  try {
    approvalRisk.value = await riskOf(id);
  } catch {
    approvalRisk.value = null;
    riskError.value = "AI 评估暂时不可用（服务未就绪或网络超时），可稍后重试，或直接人工审批。";
  }
}

watch(
  () => modal.value,
  (m) => {
    approvalRisk.value = null;
    riskError.value = "";
    if (m?.kind === "approval" && m?.collection === "outings" && m?.row?.id)
      loadRisk(m.row.id);
  },
);
</script>

<style scoped>
.required {
  font-style: normal;
  color: #bb806b;
}

/* AI 外出风险评审提示框 */
.ai-risk-box {
  margin: 4px 0 14px;
  padding: 13px 15px;
  border-radius: 9px;
  border: 1px solid #eee;
  background: #fafafa;
}
.ai-risk-box.low {
  background: #f0f8f2;
  border-color: #cde5d2;
}
.ai-risk-box.mid {
  background: #fdf6e8;
  border-color: #f0d9ae;
}
.ai-risk-box.high {
  background: #fdf0ef;
  border-color: #f2c9c9;
}
.ai-risk-box .risk-head {
  display: flex;
  align-items: center;
  gap: 7px;
  margin-bottom: 6px;
}
.ai-risk-box.low .risk-head {
  color: #3f7a4e;
}
.ai-risk-box.mid .risk-head {
  color: #a6762c;
}
.ai-risk-box.high .risk-head {
  color: #b04343;
}
.ai-risk-box .risk-head strong {
  font-size: 13.5px;
}
.ai-risk-box .risk-advice {
  font-size: 12.5px;
  color: #6d6a5e;
  line-height: 1.7;
}
.ai-risk-box .risk-loading {
  font-size: 12.5px;
  color: #9aa89b;
  display: flex;
  align-items: center;
  gap: 7px;
}
.ai-risk-box .risk-error {
  font-size: 12.5px;
  color: #b04343;
  line-height: 1.6;
}
.ai-risk-box .risk-retry {
  margin-left: 8px;
  padding: 2px 10px;
  font-size: 12px;
  color: #506e59;
  background: #fff;
  border: 1px solid #c9d9cb;
  border-radius: 6px;
  cursor: pointer;
}
.ai-risk-box .risk-retry:hover {
  border-color: #9db79f;
}
.spin {
  animation: risk-spin 0.9s linear infinite;
}
@keyframes risk-spin {
  to {
    transform: rotate(360deg);
  }
}

.checkbox-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 12px;
  padding: 13px;
  background: #f8faf7;
  border: 1px solid #e5ede2;
  border-radius: 8px;
  font-size: 13px;
}

.checkbox-grid label {
  display: flex;
  gap: 8px;
  align-items: center;
}

.checkbox-grid input {
  width: 15px;
  height: 15px;
  accent-color: var(--green);
}

.spinning {
  animation: spin 1s linear infinite;
}

@keyframes spin {
  to {
    transform: rotate(360deg);
  }
}
</style>
