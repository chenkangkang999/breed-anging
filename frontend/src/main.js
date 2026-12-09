/**
 * 前端应用入口：创建 Vue 应用实例并挂载到 #app。
 * 同时按顺序引入全局样式（基础样式 / 圣所主题 / 空间动效 / 交互动效）。
 */
import { createApp } from "vue";
import App from "./App.vue";
import "./style.css";
import "./sanctuary.css";
import "./workspace-motion.css";
import "./interaction-motion.css";
createApp(App).mount("#app");
