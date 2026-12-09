<script setup>
/**
 * 在线缴费视图：发起支付宝沙箱缴费（跳转收银台）并展示缴费记录。
 * 业务逻辑在 composables/usePay.js，本组件只负责表单与列表渲染。
 */
import { onMounted, onUnmounted } from "vue";
import { CreditCard, RefreshCw, RotateCcw, XCircle } from "lucide-vue-next";
import { usePay } from "../composables/usePay";

const {
  form,
  orders,
  busy,
  polling,
  loadOrders,
  submit,
  stopPolling,
  checkOrder,
  closeOrder,
  resumeFromUrl,
} = usePay();

// 进入页面加载订单；从收银台跳回时按地址栏订单号恢复轮询；离开时清理轮询。
onMounted(() => {
  loadOrders();
  resumeFromUrl();
});
onUnmounted(() => stopPolling());
</script>

<template>
  <div>
    <div class="page-heading">
      <div>
        <h1 tabindex="-1" data-dialog-fallback>在线缴费</h1>
        <p>支付宝沙箱收银台，模拟真实的线上缴费流程</p>
      </div>
    </div>

    <div class="pay-grid">
      <!-- 发起缴费 -->
      <section class="panel">
        <div class="panel-header">
          <h3>发起缴费</h3>
          <CreditCard :size="16" :stroke-width="1.6" />
        </div>
        <div class="panel-body pay-form">
          <label>
            <span>缴费项目</span>
            <input
              v-model="form.subject"
              type="text"
              placeholder="如：床位费 / 护理服务费 / 膳食费"
            />
          </label>
          <label>
            <span>缴费金额（元）</span>
            <input v-model="form.amount" type="number" min="0.01" step="0.01" />
          </label>
          <button class="primary" :disabled="busy" @click="submit">
            <RotateCcw v-if="busy" :size="15" class="spinning" />
            <CreditCard v-else :size="15" />
            {{ busy ? "正在创建订单…" : "去支付" }}
          </button>
          <p class="pay-tip">
            付款时在支付宝沙箱收银台使用<b>沙箱买家账号</b>登录（账号与支付密码见沙箱控制台「沙箱账号」页）。
          </p>
        </div>
      </section>

      <!-- 缴费记录 -->
      <section class="panel">
        <div class="panel-header">
          <h3>缴费记录</h3>
          <button class="icon-btn" title="刷新列表" @click="loadOrders">
            <RefreshCw :size="15" />
          </button>
        </div>
        <div class="panel-body table-scroll">
          <table v-if="orders.length">
            <thead>
              <tr>
                <th>订单号</th>
                <th>缴费项目</th>
                <th>金额（元）</th>
                <th>状态</th>
                <th>创建时间</th>
                <th>操作</th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="o in orders" :key="o.orderNo">
                <td class="mono">{{ o.orderNo }}</td>
                <td>{{ o.subject }}</td>
                <td>¥ {{ Number(o.amount).toFixed(2) }}</td>
                <td>
                  <span
                    class="status"
                    :class="{
                      paid: o.status === 'PAID',
                      created: o.status === 'CREATED',
                      closed: o.status === 'CLOSED',
                    }"
                  >
                    {{
                      o.status === "PAID"
                        ? "已支付"
                        : o.status === "CREATED"
                          ? "待支付"
                          : "已关闭"
                    }}
                  </span>
                </td>
                <td>{{ o.createdAt?.replace("T", " ").slice(0, 19) }}</td>
                <td>
                  <template v-if="o.status === 'CREATED'">
                    <button
                      v-if="polling !== o.orderNo"
                      class="link-btn"
                      @click="checkOrder(o.orderNo)"
                    >
                      查询状态
                    </button>
                    <span v-else class="polling-tip">正在确认到账…</span>
                    <button class="link-btn danger" @click="closeOrder(o)">
                      关闭
                    </button>
                  </template>
                  <span v-else-if="o.status === 'PAID'" class="paid-note">
                    {{ o.paidAt?.replace("T", " ").slice(0, 19) }}
                  </span>
                  <XCircle v-else :size="15" class="closed-icon" />
                </td>
              </tr>
            </tbody>
          </table>
          <p v-else class="empty-tip">暂无缴费记录，从左侧发起第一笔缴费吧。</p>
        </div>
      </section>
    </div>
  </div>
</template>

<style scoped>
.pay-grid {
  display: grid;
  grid-template-columns: minmax(300px, 380px) 1fr;
  gap: 18px;
  align-items: start;
}

.pay-form {
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.pay-form label {
  display: flex;
  flex-direction: column;
  gap: 7px;
  font-size: 12.5px;
  color: #7d937e;
}

.pay-form input {
  border: 1px solid #e3ece2;
  border-radius: 7px;
  padding: 10px 12px;
  font-size: 13px;
  color: #2e4d37;
  background: #fbfdfa;
  outline: none;
}

.pay-form input:focus {
  border-color: #b3d0b9;
  background: #fff;
}

.pay-tip {
  font-size: 11.5px;
  line-height: 1.9;
  color: #94a78f;
}

.icon-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 28px;
  height: 28px;
  border: 1px solid #e3ece2;
  border-radius: 6px;
  background: #fff;
  color: #8aa98e;
  cursor: pointer;
}

.mono {
  font-family: Consolas, Monaco, monospace;
  font-size: 11.5px;
  color: #7d937e;
}

.status {
  display: inline-block;
  padding: 3px 10px;
  border-radius: 999px;
  font-size: 11px;
}

.status.created {
  color: #b58a2e;
  background: #faf3df;
}

.status.paid {
  color: #2f7d4f;
  background: #e7f4e9;
}

.status.closed {
  color: #94a39b;
  background: #eff2ef;
}

.link-btn {
  border: none;
  background: none;
  color: var(--green);
  font-size: 12px;
  cursor: pointer;
  padding: 2px 6px;
}

.link-btn.danger {
  color: #bb806b;
}

.polling-tip {
  font-size: 11.5px;
  color: #b58a2e;
  margin-right: 6px;
}

.paid-note {
  font-size: 11px;
  color: #94a78f;
}

.closed-icon {
  color: #b6c0b8;
}

.empty-tip {
  text-align: center;
  color: #a7b4a8;
  font-size: 12.5px;
  padding: 30px 0;
}

.spinning {
  animation: spin 1s linear infinite;
}

@keyframes spin {
  to {
    transform: rotate(360deg);
  }
}

@media (max-width: 900px) {
  .pay-grid {
    grid-template-columns: 1fr;
  }
}
</style>
