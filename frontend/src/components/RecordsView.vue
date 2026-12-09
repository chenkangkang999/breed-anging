<template>
  <section class="panel records-panel">
    <div v-if="moduleGuides[section]" class="module-ribbon">
      <span class="module-ribbon-icon"
        ><component
          :is="currentNav.icon"
          :size="26"
          :stroke-width="1.4"
      /></span>
      <div class="module-ribbon-copy">
        <strong>{{ moduleGuides[section][0] }}</strong>
        <p>{{ moduleGuides[section][1] }}</p>
      </div>
      <div
        v-if="section === 'steward' && isAdmin"
        class="section-summaries"
      >
        <span
          ><b>{{
            state.users.filter((u) => u.role === "CARE").length
          }}</b
          >位管家</span
        ><span
          ><b>{{ activeCustomers.filter((c) => !c.userId).length }}</b
          >位待分配</span
        >
      </div>
      <CareScene
        class="module-ribbon-art"
        :variant="
          section === 'steward' || section === 'nursing'
            ? 'care'
            : 'garden'
        "
      />
    </div>
    <div v-if="visibleTabs.length" class="tabs">
      <button
        v-for="t in visibleTabs"
        :key="t[0]"
        :class="{ active: tab === t[0] }"
        @click="changeTab(t[0])"
      >
        {{ t[1] }}
      </button>
    </div>
    <BedsMapView v-if="section === 'beds' && tab === 'map'" />
    <template v-else-if="table">
      <form class="filterbar" @submit.prevent="submitSearch">
        <label class="search-box"
          ><span>关键词查询</span
          ><input
            v-model="query"
            type="search"
            :placeholder="
              [
                'customers',
                'assignments',
                'daily',
                'customerCare',
              ].includes(tab)
                ? '搜索客户姓名、床位或管家'
                : '搜索姓名、项目或相关内容'
            " /></label
        ><label v-if="statusOptions.length"
          ><span>状态筛选</span
          ><select v-model="statusFilter">
            <option value="">全部状态</option>
            <option v-for="s in statusOptions" :key="s">{{ s }}</option>
          </select></label
        ><label v-if="tab === 'assignments'"
          ><span>健康管家</span
          ><select v-model="caregiverFilter">
            <option value="">全部管家</option>
            <option value="unassigned">未分配管家</option>
            <option
              v-for="u in state.users.filter((u) => u.role === 'CARE')"
              :key="u.id"
              :value="u.id"
            >
              {{ u.nickname }}
            </option>
          </select></label
        ><label
          v-if="
            [
              'services',
              'careRecords',
              'outings',
              'checkouts',
              'bedHistory',
            ].includes(tab)
          "
          ><span>服务客户</span
          ><select v-model="customerFilter">
            <option value="">全部客户</option>
            <option
              v-for="c in state.customers"
              :key="c.id"
              :value="c.id"
            >
              {{ c.customerName }}
            </option>
          </select></label
        >
        <button class="primary" type="submit">
          <Search :size="14" />
          查询
        </button>
        <button
          class="secondary"
          type="button"
          @click="
            query = '';
            statusFilter = '';
            customerFilter = '';
            caregiverFilter = '';
          "
        >
          重置
        </button>
        <button
          class="icon-button"
          type="button"
          title="导出当前筛选结果"
          :disabled="exporting"
          @click="exportRows"
        >
          <Download :size="16" />
        </button>
      </form>
      <div
        v-if="['services', 'customerCare', 'daily'].includes(tab)"
        class="inline-notice"
      >
        <Info :size="14" />
        {{
          tab === "services"
            ? "余量不足 10 次或到期不足 10 天的服务会显示提醒，重复项目请使用续费。"
            : tab === "customerCare"
              ? "移除或更换护理级别时，将同步移除原级别关联的已购服务。"
              : "选择已购买且有效的护理服务录入，保存后会自动扣减服务次数。"
        }}
      </div>
      <div :key="tab" class="table-scroll">
        <table>
          <thead>
            <tr>
              <th v-for="[, label] in table.columns" :key="label">
                {{ label }}
              </th>
              <th style="text-align: right">操作</th>
            </tr>
          </thead>
          <tbody>
            <tr
              v-for="(row, index) in pageRows"
              :key="row.id"
              v-reveal="(index % 4) * 24"
            >
              <td
                v-for="([key], i) in table.columns"
                :key="key"
                :class="{ 'name-cell': i === 0 }"
              >
                <span
                  v-if="key === 'customerName' || key === 'nickname'"
                  class="avatar"
                  >{{ String(row[key]).slice(-1) }}</span
                ><span
                  v-if="badgeKeys.includes(key)"
                  class="badge"
                  :class="badgeClass(value(row, key))"
                  >{{ value(row, key) }}</span
                ><span
                  v-else-if="key === 'itemSummary'"
                  class="wrap-cell"
                  >{{ value(row, key) }}</span
                ><span v-else>{{ value(row, key) }}</span>
              </td>
              <td>
                <div class="actions" style="justify-content: flex-end">
                  <template v-if="tab === 'customers'">
                    <button class="link" @click="detail(row)">
                      详情
                    </button>
                    <button
                      v-if="isAdmin"
                      class="link"
                      @click="open('customers', row)"
                    >
                      修改
                    </button>
                    <button
                      v-if="isAdmin && row.status !== '退住'"
                      class="link"
                      @click="open('transfer', row)"
                    >
                      调床
                    </button>
                    <button
                      v-if="isAdmin"
                      class="link danger"
                      @click="askDelete(row, 'customers')"
                    >
                      删除
                    </button>
                  </template>
                  <template v-else-if="['outings', 'checkouts'].includes(tab)">
                    <span
                      v-if="
                        tab === 'outings' &&
                        Number(row.auditStatus) === 0 &&
                        get(row.id)
                      "
                      class="risk-badge"
                      :class="get(row.id).riskLevel.toLowerCase()"
                      :title="get(row.id).aiSuggestion"
                      @click="showAdvice(row)"
                    >
                      {{ levelText(get(row.id)) }}
                      {{ get(row.id).riskScore }}
                    </span>
                    <button
                      class="link"
                      @click="open('application', row, { collection: tab })"
                    >
                      详情
                    </button>
                    <button
                      v-if="Number(row.auditStatus) === 0 && isAdmin"
                      class="link"
                      @click="open('approval', row, { collection: tab })"
                    >
                      审批
                    </button>
                    <button
                      v-if="
                        Number(row.auditStatus) === 0 &&
                        (isAdmin || row.createdBy === user.id)
                      "
                      class="link danger"
                      @click="askDelete(row, tab)"
                    >
                      撤回
                    </button>
                    <button
                      v-if="
                        tab === 'outings' &&
                        Number(row.auditStatus) === 1 &&
                        !row.actualReturnTime
                      "
                      class="link"
                      @click="open('return', row)"
                    >
                      回院登记
                    </button>
                  </template>
                  <template
                    v-else-if="
                      ['careItems', 'careLevels'].includes(tab) ||
                      section === 'users'
                    "
                  >
                    <button
                      v-if="isAdmin"
                      class="link"
                      @click="open(section === 'users' ? 'users' : tab, row)"
                    >
                      {{ tab === "careLevels" ? "修改 / 配置" : "修改" }}
                    </button>
                    <button
                      v-if="
                        isAdmin &&
                        !(section === 'users' && row.id === user.id)
                      "
                      class="link danger"
                      @click="askDelete(row, table.api)"
                    >
                      删除
                    </button>
                  </template>
                  <template v-else-if="tab === 'customerCare'">
                    <button
                      class="link"
                      @click="open('customerLevel', row)"
                    >
                      设置级别
                    </button>
                    <button class="link" @click="open('buy', row)">
                      购买服务
                    </button>
                    <button
                      class="link"
                      @click="
                        go('steward', 'services');
                        customerFilter = String(row.id);
                      "
                    >
                      已购服务
                    </button>
                  </template>
                  <template v-else-if="tab === 'assignments'">
                    <button class="link" @click="open('assign', row)">
                      {{ row.userId ? "更换 / 移除管家" : "分配管家" }}
                    </button>
                    <button class="link" @click="detail(row)">
                      详情
                    </button>
                  </template>
                  <template v-else-if="tab === 'services'">
                    <button
                      v-if="isAdmin"
                      class="link"
                      @click="open('renew', row)"
                    >
                      续费
                    </button>
                    <button
                      class="link"
                      @click="open('record', row, { service: row })"
                    >
                      录入护理
                    </button>
                    <button
                      v-if="isAdmin"
                      class="link danger"
                      @click="askDelete(row, 'services')"
                    >
                      移除
                    </button>
                  </template>
                  <template v-else-if="tab === 'daily'">
                    <button class="link" @click="open('record', row)">
                      录入护理
                    </button>
                    <button
                      class="link"
                      @click="
                        go('nursing', 'careRecords');
                        customerFilter = String(row.id);
                      "
                    >
                      查看记录
                    </button>
                  </template>
                  <template v-else-if="tab === 'careRecords'">
                    <button
                      class="link"
                      @click="open('recordDetail', row)"
                    >
                      详情
                    </button>
                    <button
                      v-if="isAdmin"
                      class="link danger"
                      @click="askDelete(row, 'care-records')"
                    >
                      删除
                    </button>
                  </template>
                  <template v-else-if="tab === 'bedHistory'">
                    <button
                      class="link"
                      @click="open('bedHistory', row)"
                    >
                      修改结束日
                    </button>
                    <button
                      v-if="!row.active"
                      class="link danger"
                      @click="askDelete(row, 'bed-history')"
                    >
                      移除历史
                    </button>
                  </template>
                </div>
              </td>
            </tr>
          </tbody>
        </table>
        <div v-if="!pageRows.length" class="empty">
          <CareScene class="empty-scene" variant="garden" />
          {{
            tableLoading
              ? "正在加载资料…"
              : tableError || "暂无符合条件的记录"
          }}<br v-if="!tableLoading && !tableError" /><span
            v-if="!tableLoading && !tableError"
            style="font-size: 12px"
            >可以调整筛选条件，或新增一条记录。</span
          >
        </div>
      </div>
      <div class="table-footer">
        <span>共 {{ totalRows }} 条记录 · 每页 8 条</span>
        <div class="pagination">
          <button
            :disabled="page <= 1 || tableLoading"
            title="上一页"
            @click="page--"
          >
            <ChevronLeft :size="13" />
          </button>
          <button class="current">{{ page }}</button>
          <span>/ {{ pageCount }}</span>
          <button
            :disabled="page >= pageCount || tableLoading"
            title="下一页"
            @click="page++"
          >
            <ChevronRight :size="13" />
          </button>
        </div>
      </div>
    </template>
  </section>
</template>

<script setup>
/**
 * 通用业务列表视图：客户 / 床位 / 护理 / 管家 / 用户等模块共用。
 * 页面骨架由 config.js 的 tables 元数据驱动；床位模块额外渲染平面图。
 */
import { Search, Download, Info, ChevronLeft, ChevronRight } from "lucide-vue-next";
import { watch } from "vue";
import CareScene from "../CareScene.vue";
import BedsMapView from "./BedsMapView.vue";
import vReveal from "../revealOnScroll.js";
import { useAppState } from "../composables/useAppState";
import { go, changeTab } from "../composables/useNavigation";
import { useRecords } from "../composables/useRecords";
import { useLookup } from "../composables/useLookup";
import { useOutingRisk } from "../composables/useOutingRisk";
import { message } from "../composables/useApi";
import { open, askDelete, detail } from "../composables/useModal";

const {
  state,
  section,
  tab,
  isAdmin,
  activeCustomers,
  visibleTabs,
  table,
  user,
  query,
  statusFilter,
  caregiverFilter,
  customerFilter,
  currentNav,
} = useAppState();
const {
  statusOptions,
  pageRows,
  tableLoading,
  tableError,
  totalRows,
  page,
  pageCount,
  exporting,
  submitSearch,
  exportRows,
} = useRecords();
const { moduleGuides, value, badgeKeys, badgeClass } = useLookup();
const { loadAll, get, levelText } = useOutingRisk();

/** 切到「外出登记」页签时，自动拉取待审批申请的 AI 风险评审结果。 */
watch(
  [tab, pageRows],
  () => {
    if (tab.value === "outings" && pageRows.value?.length)
      loadAll(pageRows.value);
  },
  { immediate: true },
);

/** 点击风险徽标弹出 AI 建议。 */
const showAdvice = (row) => {
  const r = get(row.id);
  if (r?.aiSuggestion) message(r.aiSuggestion);
};
</script>

<style scoped>
.inline-notice {
  margin: 18px 24px 0;
  padding: 11px 14px;
  background: #f3f8f2;
  border-radius: 6px;
  font-size: 12px;
  color: #8a9f89;
  display: flex;
  align-items: center;
  gap: 8px;
}

.inline-notice + .table-scroll {
  margin-top: 16px;
}

.wrap-cell {
  white-space: normal;
  line-height: 1.8;
  display: block;
  max-width: 420px;
}

/* AI 外出风险徽标（低危/中危/高危） */
.risk-badge {
  display: inline-block;
  padding: 3px 9px;
  border-radius: 999px;
  font-size: 12px;
  font-weight: 550;
  cursor: pointer;
  margin-right: 10px;
}
.risk-badge.low {
  background: #eaf5ec;
  color: #3f7a4e;
  border: 1px solid #cde5d2;
}
.risk-badge.mid {
  background: #fdf3e0;
  color: #a6762c;
  border: 1px solid #f0d9ae;
}
.risk-badge.high {
  background: #fdeaea;
  color: #b04343;
  border: 1px solid #f2c9c9;
}
</style>
