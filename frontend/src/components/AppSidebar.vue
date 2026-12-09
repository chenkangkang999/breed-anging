<template>
  <aside class="sidebar">
    <div class="brand">
      <div class="brand-mark">
        <Sprout :size="25" :stroke-width="1.7" />
      </div>
      <div>
        <h2>东软颐养中心</h2>
        <small>NEUSOFT ELDERCARE</small>
      </div>
    </div>
    <div class="nav-caption">康养服务管理</div>
    <nav class="primary-navigation" aria-label="主要功能">
      <button
        v-for="n in visibleNav"
        :key="n.id"
        class="nav-item"
        :class="{ active: section === n.id }"
        :aria-current="section === n.id ? 'page' : undefined"
        @click="go(n.id)"
        :title="n.name"
      >
        <component :is="n.icon" :stroke-width="1.65" />
        <span>{{ n.name }}</span>
      </button>
    </nav>
    <div class="sidebar-tip">
      <Sprout :size="23" :stroke-width="1.4" />
      <h4>让每一天，都被温柔以待</h4>
      <p>用专业守护健康<br />用温度传递陪伴</p>
    </div>
    <div class="sidebar-bottom">
      <i class="connection-dot"></i>智慧康养 · 用心守护
    </div>
  </aside>
</template>

<script setup>
/**
 * 侧边栏：品牌区 + 主导航（按角色过滤）+ 品牌标语。
 * 依赖共享状态与导航逻辑，不接收任何 props。
 */
import { Sprout } from "lucide-vue-next";
import { useAppState } from "../composables/useAppState";
import { go } from "../composables/useNavigation";

const { visibleNav, section } = useAppState();
</script>
