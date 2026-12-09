<script setup>
// 护理场景插画组件：通过 variant 切换 garden（庭院）/ care（照护）/ reading（阅读）三种手绘 SVG 场景
defineProps({ variant: { type: String, default: "garden" } });
</script>

<template>
  <svg class="care-scene" viewBox="0 0 240 150" fill="none" aria-hidden="true">
    <ellipse cx="126" cy="134" rx="96" ry="8" fill="#bed4c7" opacity=".23" />
    <path
      d="M24 100C2 61 40 13 80 27c17-32 80-28 99 7 41-5 63 25 51 59-17 42-174 58-206 7Z"
      fill="#e3f0e5"
    />
    <circle cx="181" cy="29" r="16" fill="#f2dcad" opacity=".8" />
    <g v-if="variant === 'care'">
      <path d="M73 112V92c0-23 19-36 45-36s46 13 46 36v21" fill="#d0e4d5" />
      <path
        d="M69 107c18-7 27-2 41 10l12 9 18-12c13-9 26-12 39-4"
        stroke="#62917a"
        stroke-width="15"
        stroke-linecap="round"
      />
      <path
        d="M118 96c-36-23-24-45-8-41 6 1 9 5 11 8 3-5 8-9 13-8 18 0 24 25-16 41Z"
        fill="#dba692"
      />
      <path
        d="m117 78 4 5 9-12"
        stroke="#fff5ee"
        stroke-width="3"
        stroke-linecap="round"
        stroke-linejoin="round"
      />
      <path
        d="M47 107V58m0 28c-18-1-20-15-16-19 15 0 19 12 16 19Zm0-15c19-2 24-16 20-21-18-1-22 11-20 21Z"
        stroke="#77a98c"
        stroke-width="2"
        fill="#b3cdb7"
      />
      <path d="M34 107h28l-5 23H40l-6-23Z" fill="#d0b69b" />
    </g>
    <g v-else-if="variant === 'reading'">
      <rect x="51" y="102" width="137" height="8" rx="4" fill="#b49677" />
      <path
        d="m64 110-7 23m119-23 6 23"
        stroke="#b49677"
        stroke-width="5"
        stroke-linecap="round"
      />
      <path
        d="M72 78c15-7 29-6 43 2 13-8 29-9 43-2v25c-14-6-29-6-43 1-14-7-29-7-43-1V78Z"
        fill="#f9f3e6"
        stroke="#a8bca5"
        stroke-width="2"
      />
      <path
        d="M115 81v21M82 86l21 1m-21 6 21 1m24-7 21-1m-21 9 21-2"
        stroke="#becdb7"
        stroke-width="2"
        stroke-linecap="round"
      />
      <path d="M166 88h17v12c-1 8-16 8-17 0V88Z" fill="#d4a18b" />
      <path
        d="M183 90c15-1 13 13 0 10m-9-18c-9-9 7-12-2-20"
        stroke="#d4a18b"
        stroke-width="2"
        stroke-linecap="round"
      />
      <path
        d="M42 103V56m0 20c-16 0-23-15-17-19 14 1 19 11 17 19Zm0 11c19 1 27-13 20-18-14 0-21 9-20 18Z"
        stroke="#709a79"
        stroke-width="2"
        fill="#b4ceb4"
      />
      <path d="M30 105h25l-5 25H35l-5-25Z" fill="#a0b99d" />
    </g>
    <g v-else>
      <rect x="103" y="47" width="88" height="74" rx="25" fill="#cadfd1" />
      <path
        d="M118 102V84c0-14 10-21 19-21h4c11 0 20 7 20 21v18"
        fill="#eff5e9"
      />
      <path d="M98 102h99v24H98z" fill="#a7c7b1" />
      <path
        d="M109 127v6m76-6v6"
        stroke="#7fa58b"
        stroke-width="5"
        stroke-linecap="round"
      />
      <path
        d="M60 107V44m0 32C39 76 28 54 36 46c20 1 28 15 24 30Zm0 14c25 0 42-21 33-31-23 0-36 15-33 31Zm0-33c17-2 24-19 18-25-16 2-22 12-18 25Z"
        stroke="#6b9679"
        stroke-width="2"
        fill="#b5cfb4"
      />
      <path d="M41 105h39l-7 28H48l-7-28Z" fill="#d2b89a" />
      <path
        d="M45 106h31"
        stroke="#ead7bb"
        stroke-width="5"
        stroke-linecap="round"
      />
      <circle cx="211" cy="83" r="4" fill="#d8aa92" />
      <circle cx="93" cy="31" r="3" fill="#9fbea6" />
    </g>
  </svg>
</template>

<style scoped>
.care-scene {
  display: block;
  height: auto;
  pointer-events: none;
}
</style>
