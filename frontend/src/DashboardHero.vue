<script setup>
// 工作台首页横幅：展示品牌标语与温馨的颐养庭院氛围
import { HandHeart, Leaf, Sprout, Sun } from "lucide-vue-next";
</script>

<template>
  <div class="dashboard-hero">
    <img
      src="/assets/home-banner.png"
      alt="晨光中的康养庭院，木亭、花园步道与绿植横向铺展"
    />
    <div class="hero-shade"></div>
    <div class="hero-text">
      <div class="eyebrow">SLOW LIVING · THOUGHTFUL CARING</div>
      <h2>把日常，过成好时光</h2>
      <p>
        一窗暖阳，一份安心，一路有人相伴。<br />让专业的照护，成为有温度的日常。
      </p>
      <div class="hero-tags">
        <span><Sun :size="14" />向阳而居</span>
        <span><Sprout :size="14" />自然相伴</span>
        <span><HandHeart :size="14" />用心照护</span>
      </div>
    </div>
    <div class="hero-note"><Leaf :size="14" />颐养庭院 · 悠然时光</div>
  </div>
</template>
