import { computed, reactive, ref, watch } from "vue";
import { user } from "./useAppState";

// 工作台和悬浮窗共用一份聊天。这里只把角色选择留在这台电脑上。
export const assistants = [
  {
    id: "reception",
    name: "前台客服",
    hint: "想来参观、办理入住，或是接家人外出，都可以问我。",
    prompts: ["现在有几张空床？", "入住要带什么？", "家属怎么来探望？"],
  },
  {
    id: "nursing",
    name: "护理助手",
    hint: "可以查今天的护理记录数，也可以问怎样录入护理、补买服务。",
    prompts: [
      "今天有几条护理记录？",
      "护理服务怎么续费？",
      "日常护理怎么录入？",
    ],
  },
  {
    id: "meals",
    name: "膳食助手",
    hint: "想知道哪天吃什么，或是有东西不能吃，可以在这里问。",
    prompts: ["今天午餐吃什么？", "明天的菜单是什么？", "有忌口怎么登记？"],
  },
];

export const role = ref("reception");
export const assistant = computed(() =>
  assistants.find((item) => item.id === role.value),
);
const threads = reactive({});
export const messages = computed({
  get: () => threads[role.value] || [],
  set: (rows) => {
    threads[role.value] = rows;
  },
});
export const busy = ref(false);

watch(
  () => user.value?.id,
  (id) => {
    for (const key of Object.keys(threads)) delete threads[key];
    const saved = id && localStorage.getItem("eldercare-assistant-" + id);
    role.value = assistants.some((item) => item.id === saved)
      ? saved
      : "reception";
  },
  { immediate: true, flush: "sync" },
);

export function chooseRole(id) {
  if (busy.value) return;
  role.value = id;
  localStorage.setItem("eldercare-assistant-" + user.value.id, id);
}
