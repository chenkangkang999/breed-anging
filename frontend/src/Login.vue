<script setup>
/**
 * 登录页：负责账号密码登录、演示账号填充、登录成功后的过渡动画与身份持久化。
 */
import {
  computed,
  nextTick,
  onBeforeUnmount,
  onMounted,
  ref,
  watch,
} from "vue";
import {
  Eye,
  EyeOff,
  LockKeyhole,
  ShieldCheck,
  Sprout,
  UserRound,
} from "lucide-vue-next";

const props = defineProps({ preparing: { type: Boolean, default: false } });
const emit = defineEmits(["authenticated", "login"]);
const roles = { ADMIN: "管理员", CARE: "健康管家" };

let savedAccount = null;
try {
  savedAccount = JSON.parse(
    localStorage.getItem("eldercare-remembered-account") || "null",
  );
} catch {
  /* Use the default account if the saved value is unavailable. */
}
const role = ref(savedAccount?.role === "CARE" ? "CARE" : "ADMIN");
const username = ref(savedAccount?.username || "");
const password = ref("");
const remember = ref(Boolean(savedAccount));
const showPassword = ref(false);
const loading = ref(false);
const error = ref("");
const entering = ref(false);
const revealing = ref(false);
const progressComplete = ref(false);
const reducedMotion = ref(false);
const transitionPanel = ref(null);
const greeting = ref("");
const currentRole = computed(() => roles[role.value]);
let demoAccounts = {};
let editedCredentials = false;
let demoRequestController;
let requestController;
let animationTimer;
let readyTimer;
let revealTimer;
let requestTimeout;
let authenticatedUser;

/** 按当前角色填充演示账号（优先回填用户记住的账号）。 */
function fillDemoAccount() {
  const account = demoAccounts[role.value];
  if (!account?.username || !account?.password) return;

  username.value =
    savedAccount?.role === role.value && savedAccount.username
      ? savedAccount.username
      : account.username;
  password.value = username.value === account.username ? account.password : "";
}

/** 用户手动输入账号/密码时，清除错误提示并标记已编辑。 */
function handleCredentialInput() {
  editedCredentials = true;
  error.value = "";
}

/** 挂载后拉取演示账号配置，用于填充登录表单。 */
onMounted(async () => {
  demoRequestController = new AbortController();
  try {
    const response = await fetch("/api/auth/demo", {
      cache: "no-store",
      signal: demoRequestController.signal,
    });
    if (!response.ok) return;
    const result = await response.json();
    if (!result.enabled) return;
    demoAccounts = result.accounts || {};
    if (!editedCredentials && !loading.value && !entering.value)
      fillDemoAccount();
  } catch {
    // An unavailable demo endpoint still allows clients to enter their credentials manually.
  }
});

/** 登录过渡动画进度完成后，揭开工作台（准备超时则强制揭开）。 */
function revealWorkspace() {
  if (!entering.value || revealing.value || !progressComplete.value) return;
  if (props.preparing) {
    // A slow response must not leave an authenticated user behind an endless curtain.
    readyTimer ||= setTimeout(() => startReveal(), 15000);
    return;
  }
  startReveal();
}

/** 开始播放"进入工作台"的揭幕动画，动画结束后通知父组件。 */
function startReveal() {
  if (revealing.value) return;
  clearTimeout(readyTimer);
  revealing.value = true;
  revealTimer = setTimeout(
    () => {
      entering.value = false;
      emit("login", authenticatedUser);
    },
    reducedMotion.value ? 60 : 980,
  );
}

/** 监听准备状态变化，触发揭幕流程。 */
watch(
  () => props.preparing,
  () => revealWorkspace(),
);

/** 切换登录身份（管理员/健康管家）并重新填充演示账号。 */
function selectRole(nextRole) {
  if (loading.value || entering.value) return;
  role.value = nextRole;
  fillDemoAccount();
  showPassword.value = false;
  error.value = "";
}

/** 执行登录：调用后端接口、保存令牌与用户信息、播放进入动画。 */
async function login() {
  if (loading.value || entering.value) return;
  error.value = "";
  username.value = username.value.trim();
  if (!username.value || !password.value) {
    error.value = "请填写账号和密码后登录。";
    return;
  }
  loading.value = true;
  requestController = new AbortController();
  requestTimeout = setTimeout(() => requestController.abort(), 15000);
  try {
    const response = await fetch("/api/auth/login", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        username: username.value,
        password: password.value,
      }),
      signal: requestController.signal,
    });
    const body = await response.json().catch(() => null);
    const data = body?.data || body;
    if (!response.ok || !data?.token || !data?.user) {
      throw new Error(
        body?.message ||
          body?.msg ||
          (response.status === 401
            ? "账号或密码不正确，请重新输入。"
            : "暂时无法登录，请稍后重试。"),
      );
    }
    sessionStorage.setItem("eldercare-token", data.token);
    sessionStorage.setItem("eldercare-user", JSON.stringify(data.user));
    try {
      if (remember.value) {
        localStorage.setItem(
          "eldercare-remembered-account",
          JSON.stringify({ username: username.value, role: data.user.role }),
        );
      } else {
        localStorage.removeItem("eldercare-remembered-account");
      }
    } catch {
      /* Remembering the account is optional; it must not prevent a successful login. */
    }
    greeting.value = data.user.nickname || currentRole.value;
    authenticatedUser = data.user;
    reducedMotion.value = window.matchMedia(
      "(prefers-reduced-motion: reduce)",
    ).matches;
    progressComplete.value = false;
    revealing.value = false;
    entering.value = true;
    emit("authenticated", data.user);
    await nextTick();
    transitionPanel.value?.focus({ preventScroll: true });
    animationTimer = setTimeout(
      () => {
        progressComplete.value = true;
        revealWorkspace();
      },
      reducedMotion.value ? 180 : 2540,
    );
  } catch (reason) {
    error.value =
      reason.name === "AbortError"
        ? "连接超时，请检查服务是否已启动后重试。"
        : reason instanceof TypeError
          ? "暂时无法连接服务，请稍后重试。"
          : reason.message || "登录失败，请重新尝试。";
  } finally {
    clearTimeout(requestTimeout);
    loading.value = false;
  }
}

/** 组件卸载前清理所有定时器与进行中的网络请求。 */
onBeforeUnmount(() => {
  clearTimeout(animationTimer);
  clearTimeout(readyTimer);
  clearTimeout(revealTimer);
  clearTimeout(requestTimeout);
  demoRequestController?.abort();
  requestController?.abort();
});
</script>

<template>
  <main v-if="!entering" class="login" :aria-busy="loading">
    <div class="login-bg" aria-hidden="true"></div>
    <header class="login-brand brand">
      <div class="brand-mark"><Sprout :size="28" :stroke-width="1.6" /></div>
      <div>
        <h2>东软颐养中心</h2>
        <small>NEUSOFT ELDERCARE</small>
      </div>
    </header>

    <section class="login-copy" aria-label="品牌寄语">
      <div class="eyebrow">CARE WITH HEART · LIVE WITH GRACE</div>
      <div class="copy-line"></div>
      <h1>让每一份关怀<br />都有温暖的回应。</h1>
      <p>
        以专业守护健康，以细心陪伴日常。<br />连接颐养生活的每一个美好时刻。
      </p>
    </section>

    <!-- 登录表单区：身份切换、账号密码、记住账号、提交 -->
    <section class="login-card" aria-labelledby="login-title">
      <p class="welcome">WELCOME BACK</p>
      <h2 id="login-title">欢迎回到颐养中心</h2>
      <p class="subtext">从这里，开启有温度的照护工作。</p>

      <div class="role-tabs" role="tablist" aria-label="登录身份">
        <button
          v-for="(label, key) in roles"
          :id="`role-${key}`"
          :key="key"
          type="button"
          role="tab"
          :aria-selected="role === key"
          aria-controls="login-form"
          :class="{ active: role === key }"
          :disabled="loading || entering"
          @click="selectRole(key)"
        >
          {{ label }}
        </button>
      </div>

      <form
        id="login-form"
        :aria-labelledby="`role-${role}`"
        @submit.prevent="login"
      >
        <label class="field" for="login-username">
          <span>登录账号</span>
          <div class="input-wrap">
            <UserRound :size="19" :stroke-width="1.6" aria-hidden="true" />
            <input
              id="login-username"
              v-model="username"
              name="username"
              type="text"
              autocomplete="username"
              placeholder="请输入登录账号"
              :disabled="loading || entering"
              :aria-invalid="Boolean(error)"
              :aria-describedby="error ? 'login-error' : undefined"
              @input="handleCredentialInput"
            />
          </div>
        </label>

        <label class="field" for="login-password">
          <span>登录密码</span>
          <div class="input-wrap">
            <LockKeyhole :size="18" :stroke-width="1.6" aria-hidden="true" />
            <input
              id="login-password"
              v-model="password"
              name="password"
              :type="showPassword ? 'text' : 'password'"
              autocomplete="current-password"
              placeholder="请输入登录密码"
              style="padding-right: 45px"
              :disabled="loading || entering"
              :aria-invalid="Boolean(error)"
              :aria-describedby="error ? 'login-error' : undefined"
              @input="handleCredentialInput"
            />
            <button
              class="eye"
              type="button"
              :aria-label="showPassword ? '隐藏密码' : '显示密码'"
              :aria-pressed="showPassword"
              :disabled="loading || entering"
              @click="showPassword = !showPassword"
            >
              <EyeOff v-if="showPassword" :size="18" /><Eye v-else :size="18" />
            </button>
          </div>
        </label>

        <div class="remember">
          <label
            ><input
              v-model="remember"
              type="checkbox"
              :disabled="loading || entering"
            />记住账号</label
          >
          <span style="display: inline-flex; align-items: center; gap: 5px"
            ><ShieldCheck :size="14" />安心守护每一天</span
          >
        </div>

        <p v-if="error" id="login-error" class="modal-error" role="alert">
          {{ error }}
        </p>
        <button
          class="primary login-submit"
          type="submit"
          :disabled="loading || entering"
        >
          {{
            loading
              ? "正在验证身份…"
              : entering
                ? "即将进入工作台…"
                : "登录工作台"
          }}
        </button>
      </form>
    </section>

    <footer class="login-footer">东软颐养中心 · 用心服务，让颐养更美好</footer>
  </main>

  <!-- 登录成功后的过渡遮罩：播放入场与揭幕动画 -->
  <Teleport to="body">
    <section
      v-if="entering"
      ref="transitionPanel"
      class="transition-screen login-curtain"
      :class="{ 'is-revealing': revealing, 'prefers-stillness': reducedMotion }"
      role="status"
      aria-live="polite"
      :aria-label="
        revealing ? '登录成功，工作台已就绪' : '登录成功，正在进入工作台'
      "
      tabindex="-1"
    >
      <div class="curtain-content">
        <div class="bloom" aria-hidden="true">
          <div class="brand-mark">
            <Sprout :size="46" :stroke-width="1.5" />
          </div>
        </div>
        <h2>心有所安，颐有所养</h2>
        <p>欢迎回来，{{ greeting }}。美好的一天，从关怀开始。</p>
        <div
          class="loading-track"
          :class="{ 'is-complete': progressComplete }"
          aria-hidden="true"
        >
          <span></span>
        </div>
        <span class="curtain-stage">{{
          progressComplete && preparing
            ? "正在准备您的工作台"
            : progressComplete
              ? "关怀已就绪，开启新的一天"
              : "让每一份关怀，准时抵达"
        }}</span>
      </div>
      <div class="curtain-edge" aria-hidden="true"></div>
    </section>
  </Teleport>
</template>

<style scoped>
.login-curtain {
  overflow: hidden;
  isolation: isolate;
  z-index: 200;
  will-change: transform;
  outline: none;
  box-shadow: 0 20px 80px #174d3b24;
  animation: curtain-arrive 0.4s ease both;
}
.curtain-content {
  display: flex;
  flex-direction: column;
  align-items: center;
  text-align: center;
  padding: 28px;
  transition:
    opacity 0.42s ease,
    transform 0.65s cubic-bezier(0.22, 1, 0.36, 1);
}
.curtain-content .bloom {
  margin-bottom: 35px;
}
.curtain-content .loading-track {
  margin-top: 36px;
}
.curtain-content .loading-track.is-complete span {
  width: 100%;
  animation: none;
}
.curtain-stage {
  margin-top: 17px;
  color: #87a596;
  font-size: 12px;
  letter-spacing: 1.7px;
}
.curtain-edge {
  position: absolute;
  bottom: 0;
  left: 0;
  right: 0;
  height: 2px;
  background: linear-gradient(90deg, transparent, #88b69d80, transparent);
  box-shadow: 0 8px 20px #154d3529;
}
.login-curtain.is-revealing {
  animation: curtain-open 0.98s cubic-bezier(0.76, 0, 0.24, 1) forwards;
  border-radius: 0 0 35px 35px;
}
.login-curtain.is-revealing .curtain-content {
  opacity: 0;
  transform: translateY(-55px) scale(0.97);
}
.login-curtain.is-revealing .bloom::before,
.login-curtain.is-revealing .bloom::after {
  animation-play-state: paused;
}
.login-curtain.prefers-stillness {
  animation: none;
}
.login-curtain.prefers-stillness.is-revealing {
  animation: curtain-soft-exit 0.06s linear forwards;
}
@keyframes curtain-arrive {
  from {
    opacity: 0;
  }
  to {
    opacity: 1;
  }
}
@keyframes curtain-open {
  0% {
    transform: translateY(0);
  }
  12% {
    transform: translateY(0);
  }
  100% {
    transform: translateY(-105%);
  }
}
@keyframes curtain-soft-exit {
  to {
    opacity: 0;
  }
}
@media (max-width: 600px) {
  .curtain-content h2 {
    font-size: 23px;
    letter-spacing: 3px;
  }
  .curtain-content p {
    max-width: 270px;
    line-height: 1.9;
    font-size: 13px;
  }
  .curtain-stage {
    font-size: 11px;
    letter-spacing: 1px;
  }
  .login-curtain.is-revealing {
    border-radius: 0 0 22px 22px;
  }
}
@media (prefers-reduced-motion: reduce) {
  .curtain-content {
    transition: none;
  }
  .login-curtain.is-revealing {
    animation: curtain-soft-exit 0.06s linear forwards;
  }
}
</style>
