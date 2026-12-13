<template>
  <div class="filterbar">
    <label class="search-box"
      ><span>{{ tab === "foods" ? "食品搜索" : "客户 / 饮食搜索" }}</span>
      <div class="meal-search">
        <Search :size="16" /><input
          v-model="query"
          :placeholder="
            tab === 'foods'
              ? '输入食品名称或类型'
              : '输入客户姓名、喜好或注意事项'
          "
        /></div
    ></label>
    <label v-if="tab === 'foods'"
      ><span>食品类型</span
      ><select v-model="foodType">
        <option value="">全部类型</option>
        <option v-for="type in types" :key="type">{{ type }}</option>
      </select></label
    >
    <button
      class="secondary reset-filter"
      @click="
        query = '';
        foodType = '';
      "
    >
      重置
    </button>
    <span class="filter-hint">{{
      tab === "foods" ? "营养搭配，健康每一餐" : "每一份喜好，都值得被记住"
    }}</span>
  </div>
  <div :key="tab" class="table-scroll">
    <table v-if="tab === 'foods'" class="foods-table">
      <thead>
        <tr>
          <th>食品名称</th>
          <th>类型</th>
          <th>单价</th>
          <th>清真食品</th>
          <th>已安排餐次</th>
          <th v-if="isAdmin">操作</th>
        </tr>
      </thead>
      <tbody>
        <tr
          v-for="(food, index) in shownRows"
          :key="food.id"
          v-reveal="(index % 4) * 24"
        >
          <td>
            <div class="food-name-cell">
              <span class="food-thumbnail"
                ><Carrot :size="21" /><img
                  v-if="food.foodImg"
                  :src="food.foodImg"
                  :alt="food.foodName"
                  @error="imageError" /></span
              ><strong>{{ food.foodName }}</strong>
            </div>
          </td>
          <td>
            <span class="badge">{{ food.foodType || "未分类" }}</span>
          </td>
          <td class="food-price">
            ¥ {{ Number(food.price || 0).toFixed(2) }}
          </td>
          <td>
            <span v-if="Number(food.isHalal) === 1" class="halal-label"
              ><Leaf :size="14" />清真</span
            ><span v-else class="muted">普通食品</span>
          </td>
          <td>
            {{
              meals.filter((m) => Number(m.foodId) === Number(food.id)).length
            }}
            餐
          </td>
          <td v-if="isAdmin">
            <div class="actions">
              <button class="link" @click="emit('edit', 'food', food)">
                编辑</button
              ><button class="link danger" @click="emit('remove', 'food', food)">
                删除
              </button>
            </div>
          </td>
        </tr>
      </tbody>
    </table>
    <table v-else class="preferences-table">
      <thead>
        <tr>
          <th>客户</th>
          <th>饮食喜好</th>
          <th>注意事项</th>
          <th>备注</th>
          <th v-if="isAdmin">操作</th>
        </tr>
      </thead>
      <tbody>
        <tr
          v-for="(preference, index) in shownRows"
          :key="preference.id"
          v-reveal="(index % 4) * 24"
        >
          <td>
            <div class="preference-customer">
              <span class="avatar">{{
                customerName(preference.customerId).slice(-2)
              }}</span
              ><span
                ><strong>{{ customerName(preference.customerId) }}</strong
                ><small>{{ customerBed(preference.customerId) }}</small></span
              >
            </div>
          </td>
          <td class="wrap-cell">{{ preference.preferences || "—" }}</td>
          <td class="wrap-cell">
            <span :class="{ 'attention-text': preference.attention }">{{
              preference.attention || "—"
            }}</span>
          </td>
          <td class="wrap-cell muted">{{ preference.remark || "—" }}</td>
          <td v-if="isAdmin">
            <div class="actions">
              <button
                class="link"
                @click="emit('edit', 'preference', preference)"
              >
                编辑</button
              ><button
                class="link danger"
                @click="emit('remove', 'preference', preference)"
              >
                删除
              </button>
            </div>
          </td>
        </tr>
      </tbody>
    </table>
    <div v-if="!shownRows.length" class="empty">
      <component :is="tab === 'foods' ? Carrot : Heart" :size="34" />
      <p>
        {{
          query || foodType
            ? "没有找到匹配记录"
            : tab === "foods"
              ? "食品库尚无记录"
              : "还没有客户饮食档案"
        }}
      </p>
      <span>{{
        query || foodType
          ? "试试调整搜索条件。"
          : isAdmin
            ? "点击右上角按钮，添加第一条记录。"
            : "请联系管理员添加。"
      }}</span>
    </div>
  </div>
  <div class="table-footer">
    <span>共 {{ totalRows }} 条记录</span>
    <div class="pagination">
      <button :disabled="page <= 1" @click="page--">上一页</button
      ><span>{{ page }} / {{ pageCount }}</span
      ><button :disabled="page >= pageCount" @click="page++">
        下一页
      </button>
    </div>
  </div>
</template>

<script setup>
/**
 * 食品库 / 饮食偏好列表：搜索筛选 + 前端分页表格。
 * query / foodType / page 通过 defineModel 与父组件双向同步。
 */
import { Carrot, Heart, Leaf, Search } from "lucide-vue-next";
import vReveal from "../revealOnScroll.js";

const props = defineProps({
  tab: { type: String, required: true },
  types: { type: Array, default: () => [] },
  totalRows: { type: Number, required: true },
  shownRows: { type: Array, default: () => [] },
  meals: { type: Array, default: () => [] },
  customers: { type: Array, default: () => [] },
  isAdmin: Boolean,
  pageCount: { type: Number, default: 1 },
});
const query = defineModel("query", { default: "" });
const foodType = defineModel("foodType", { default: "" });
const page = defineModel("page", { default: 1 });
const emit = defineEmits(["edit", "remove"]);

/** 客户 id -> 客户记录（用于姓名与房间展示）。 */
const customerById = (id) =>
  props.customers.find((c) => Number(c.id) === Number(id));
const customerName = (id) => customerById(id)?.customerName || "客户已移除";
const customerBed = (id) =>
  customerById(id)?.roomNo ? `${customerById(id).roomNo} 房间` : "暂无房间";

/** 食品图片加载失败时隐藏图片，回退为图标。 */
function imageError(event) {
  event.target.style.display = "none";
}
</script>

<style scoped>
.meal-search {
  position: relative;
}
.meal-search svg {
  position: absolute;
  left: 11px;
  top: 12px;
  color: #a0b29e;
}
.meal-search input {
  padding-left: 35px;
}
.reset-filter {
  font-size: 13px;
}
.filter-hint {
  font-size: 12px;
  color: #adbaab;
  margin-left: auto;
  padding-bottom: 10px;
}
.food-name-cell {
  display: flex;
  align-items: center;
  gap: 12px;
}
.food-name-cell strong {
  font-size: 14px;
  font-weight: 500;
  color: #50745a;
}
.food-thumbnail {
  position: relative;
  display: grid;
  place-items: center;
  width: 39px;
  height: 39px;
  border-radius: 9px;
  background: #f2f4e8;
  color: #a9b880;
  overflow: hidden;
}
.food-thumbnail img {
  position: absolute;
  inset: 0;
  width: 100%;
  height: 100%;
  object-fit: cover;
  background: #f2f4e8;
}
.food-price {
  font-variant-numeric: tabular-nums;
  color: #5b7e61;
  font-weight: 500;
}
.halal-label {
  display: flex;
  align-items: center;
  gap: 5px;
  color: #89a46e;
  font-size: 12px;
}
.preference-customer {
  display: flex;
  align-items: center;
  gap: 10px;
}
.preference-customer .avatar {
  margin: 0;
  flex-shrink: 0;
  background: #eaf2e7;
  font-size: 12px;
}
.preference-customer strong {
  display: block;
  font-size: 14px;
  font-weight: 500;
  color: #52735c;
}
.preference-customer small {
  display: block;
  font-size: 11px;
  color: #a7b5a4;
  margin-top: 5px;
}
.wrap-cell {
  white-space: normal;
  min-width: 145px;
  max-width: 260px;
  line-height: 1.8;
}
.attention-text {
  color: #b59866;
}
.pagination {
  gap: 12px;
}
.pagination button {
  padding: 3px 9px;
  height: 30px;
}
.empty span {
  font-size: 12px;
  display: block;
}
@media (max-width: 1150px) {
  .filter-hint {
    display: none;
  }
}
</style>
