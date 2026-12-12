<template>
  <DashboardHero />
  <div class="stats-grid">
    <div
      v-for="(s, index) in stats"
      :key="s.title"
      v-reveal="index * 45"
      class="stat-card"
    >
      <div class="stat-title">{{ s.title }}</div>
      <div class="stat-value">
        {{ s.value }}<small>{{ s.unit }}</small>
      </div>
      <div class="stat-note">{{ s.note }}</div>
      <div class="stat-icon">
        <component :is="s.icon" :size="19" :stroke-width="1.6" />
      </div>
    </div>
  </div>
  <div class="dashboard-grid">
    <section v-reveal class="panel">
      <div class="panel-header">
        <h3>入住动态<small>近六个月</small></h3>
        <div class="chart-legend">
          <span><i></i>入住人数</span><span><i></i>退住人数</span>
        </div>
      </div>
      <div class="panel-body">
        <div class="line-chart">
          <svg
            viewBox="-20 -5 540 150"
            preserveAspectRatio="none"
            role="img"
            aria-label="近六个月入住和退住人数趋势"
          >
            <defs>
              <linearGradient id="area" x1="0" y1="0" x2="0" y2="1">
                <stop
                  offset="0%"
                  stop-color="#90bba0"
                  stop-opacity=".25"
                />
                <stop
                  offset="100%"
                  stop-color="#90bba0"
                  stop-opacity="0"
                />
              </linearGradient>
            </defs>
            <g v-for="i in 4" :key="i">
              <line
                x1="0"
                :y1="i * 30"
                x2="500"
                :y2="i * 30"
                stroke="#edf2ed"
                stroke-dasharray="4 4"
              />
              <text
                x="-19"
                :y="i * 30 + 3"
                fill="#a6b3a7"
                font-size="8"
              >
                {{ Math.round(chartMax * (1 - i / 4)) }}
              </text>
            </g>
            <polygon
              :points="'0,120 ' + chartPoints(chartCounts) + ' 500,120'"
              fill="url(#area)"
            />
            <polyline
              :points="chartPoints(chartOuts)"
              fill="none"
              stroke="#c8dccb"
              stroke-width="2"
              stroke-linecap="round"
              stroke-linejoin="round"
            />
            <polyline
              :points="chartPoints(chartCounts)"
              fill="none"
              stroke="#5b997c"
              stroke-width="2.2"
              stroke-linecap="round"
              stroke-linejoin="round"
            />
            <circle
              v-for="(n, i) in chartCounts"
              :key="i"
              :cx="i * 100"
              :cy="120 - (n / chartMax) * 105"
              r="3"
              fill="#fff"
              stroke="#5b997c"
              stroke-width="2"
            >
              <title>{{ chartMonths[i] }} 入住 {{ n }} 位</title>
            </circle>
          </svg>
        </div>
        <div class="chart-months">
          <span v-for="m in chartMonths" :key="m"
            >{{ Number(m.slice(5)) }}月</span
          >
        </div>
        <div class="inhabit-note">
          <Sprout :size="16" />
          <span>每一个新的相遇，都值得用心迎接</span>
        </div>
      </div>
    </section>
    <section v-reveal="55" class="panel home-occupancy">
      <CareScene class="mini-plant" variant="garden" />
      <div class="panel-header">
        <h3>{{ isAdmin ? "床位使用概览" : "我的服务提醒" }}</h3>
        <button
          class="link"
          @click="
            go(isAdmin ? 'beds' : 'steward', isAdmin ? 'map' : 'services')
          "
        >
          查看详情
        </button>
      </div>
      <div v-if="isAdmin" class="panel-body">
        <div class="occupancy">
          <div class="donut">
            <svg viewBox="0 0 100 100">
              <circle
                cx="50"
                cy="50"
                r="39"
                stroke="#edf3ed"
                stroke-width="11"
                fill="none"
              />
              <circle
                cx="50"
                cy="50"
                r="39"
                stroke="#639c7d"
                stroke-width="11"
                fill="none"
                :stroke-dasharray="`${(occupancy / 100) * 245} 245`"
                stroke-linecap="round"
              />
            </svg>
            <div class="donut-center">
              <strong
                >{{ occupancy
                }}<span style="font-size: 14px">%</span></strong
              ><span>当前使用率</span>
            </div>
          </div>
          <div class="donut-legend">
            <div>
              <i></i>在院床位<b
                >{{
                  state.beds.filter((b) => b.status === "有人").length
                }}
                张</b
              >
            </div>
            <div>
              <i style="background: #b5ccb4"></i>外出床位<b
                >{{
                  state.beds.filter((b) => b.status === "外出").length
                }}
                张</b
              >
            </div>
            <div>
              <i style="background: #e7eee6"></i>空闲床位<b
                >{{
                  state.beds.filter((b) => b.status === "空闲").length
                }}
                张</b
              >
            </div>
          </div>
        </div>
        <div class="occupancy-note">
          共 {{ state.beds.length }} 张床位 · {{ floors.length }}
          个楼层，静候温暖相遇
        </div>
        <div class="inhabit-note">
          <Sprout :size="16" />
          <span
            ><strong>安心居所</strong> ·
            每一处风景，都有温暖相伴</span
          >
        </div>
      </div>
      <div v-else class="panel-body">
        <div
          v-for="s in nearServices.slice(0, 3)"
          :key="s.id"
          class="task-row"
        >
          <HandHeart :size="20" />
          <div>
            <strong
              >{{ customerName(s.customerId) }} ·
              {{ itemName(s.itemId) }}</strong
            ><small
              >剩余 {{ s.nurseNumber }} 次 ·
              {{ s.maturityTime }} 到期</small
            >
          </div>
          <span class="badge amber">{{ serviceStatus(s) }}</span>
        </div>
        <div v-if="!nearServices.length" class="empty">
          所有服务均在正常进行中
        </div>
      </div>
    </section>
  </div>
  <section class="panel quick-panel" aria-labelledby="quick-services-title">
    <div class="panel-header">
      <h3 id="quick-services-title">常用服务</h3>
      <div class="quick-tools">
        <AiServiceChat />
        <span>高效处理每一天的工作</span>
      </div>
      <CareScene class="quick-header-art" variant="reading" />
    </div>
    <div class="quick-grid">
      <button
        v-reveal="0"
        class="quick-item"
        @click="
          isAdmin
            ? (go('customers', 'customers'), open('customers'))
            : (go('steward', 'daily'), open('record'))
        "
      >
        <UserPlus
          class="quick-icon"
          :size="21"
          :stroke-width="1.6"
          aria-hidden="true"
        />
        <span class="quick-title">{{
          isAdmin ? "长者入住" : "日常护理"
        }}</span>
        <span class="quick-description">{{
          isAdmin ? "开启安心颐养生活" : "记录每一次关怀"
        }}</span>
        <ChevronRight
          class="quick-arrow"
          :size="15"
          aria-hidden="true"
        />
      </button>
      <button
        v-reveal="45"
        class="quick-item"
        @click="go('customers', 'outings')"
      >
        <CalendarCheck
          class="quick-icon"
          :size="21"
          :stroke-width="1.6"
          aria-hidden="true"
        />
        <span class="quick-title">外出登记</span>
        <span class="quick-description">出入有记录，关怀不间断</span>
        <ChevronRight
          class="quick-arrow"
          :size="15"
          aria-hidden="true"
        />
      </button>
      <button
        v-reveal="90"
        class="quick-item"
        @click="go('nursing', 'careRecords')"
      >
        <HeartPulse
          class="quick-icon"
          :size="21"
          :stroke-width="1.6"
          aria-hidden="true"
        />
        <span class="quick-title">护理记录</span>
        <span class="quick-description">让专业服务有迹可循</span>
        <ChevronRight
          class="quick-arrow"
          :size="15"
          aria-hidden="true"
        />
      </button>
      <button
        v-reveal="135"
        class="quick-item"
        @click="go('steward', 'services')"
      >
        <HandHeart
          class="quick-icon"
          :size="21"
          :stroke-width="1.6"
          aria-hidden="true"
        />
        <span class="quick-title">服务关注</span>
        <span class="quick-description">每一份需求，及时回应</span>
        <ChevronRight
          class="quick-arrow"
          :size="15"
          aria-hidden="true"
        />
      </button>
    </div>
  </section>
  <div class="attention-layout">
    <section v-reveal class="panel today-list">
      <div class="panel-header">
        <h3>
          今日关注<small>{{ taskList.length }} 项提醒</small>
        </h3>
        <span>用细心，照见需要</span>
      </div>
      <div class="panel-body">
        <button
          v-for="(t, i) in taskList"
          :key="i"
          class="task-row"
          style="width: 100%; text-align: left"
          @click="go(t.section, t.tab)"
        >
          <div class="task-symbol">
            <ClipboardCheck :size="17" />
          </div>
          <div>
            <strong>{{ t.title }}</strong
            ><small>{{ t.sub }}</small>
          </div>
          <span class="badge amber">{{ t.label }}</span>
        </button>
        <div v-if="!taskList.length" class="empty">
          <CareScene class="empty-scene" variant="care" />
          今日暂无待处理提醒，继续用心守护。
        </div>
      </div>
    </section>
    <aside v-reveal="55" class="slow-living-card">
      <div class="slow-living-copy">
        <div class="eyebrow">MOMENTS THAT MATTER</div>
        <h3>关怀藏在细节里，<br />温暖落在日常中。</h3>
        <p>一杯温茶，一次倾听，<br />都是值得被认真对待的好时光。</p>
      </div>
      <CareScene variant="reading" />
    </aside>
  </div>
</template>

<script setup>
/**
 * 工作台概览视图：统计卡片、入住趋势图、常用服务与今日关注。
 * 数据全部来自 useOverview / useAppState 等逻辑层，本组件只负责展示。
 */
import {
  Sprout,
  HandHeart,
  UserPlus,
  CalendarCheck,
  HeartPulse,
  ChevronRight,
  ClipboardCheck,
} from "lucide-vue-next";
import DashboardHero from "../DashboardHero.vue";
import CareScene from "../CareScene.vue";
import AiServiceChat from "./AiServiceChat.vue";
import vReveal from "../revealOnScroll.js";
import { useAppState } from "../composables/useAppState";
import { useOverview } from "../composables/useOverview";
import { useLookup } from "../composables/useLookup";
import { go } from "../composables/useNavigation";
import { open } from "../composables/useModal";

const { state, isAdmin } = useAppState();
const {
  stats,
  occupancy,
  floors,
  chartMonths,
  chartMax,
  chartCounts,
  chartOuts,
  chartPoints,
  taskList,
  nearServices,
} = useOverview();
const { customerName, itemName, serviceStatus } = useLookup();
</script>

<style scoped>
.quick-tools {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-inline-end: 128px;
  white-space: nowrap;
}

.quick-tools > span {
  color: #637568;
  font-size: 12px;
}

@media (max-width: 600px) {
  .quick-tools {
    flex-wrap: wrap;
    justify-content: flex-end;
    gap: 4px;
    margin-inline-end: 0;
  }

  .quick-tools > span {
    font-size: 10px;
  }
}

.occupancy-note {
  text-align: center;
  font-size: 11px;
  color: #a0afa1;
  padding-bottom: 2px;
}
</style>
