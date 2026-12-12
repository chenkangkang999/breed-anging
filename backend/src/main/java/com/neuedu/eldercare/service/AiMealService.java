package com.neuedu.eldercare.service;

import static com.neuedu.eldercare.dao.Database.map;
import static com.neuedu.eldercare.dao.Database.number;
import static com.neuedu.eldercare.dao.Database.text;
import static com.neuedu.eldercare.service.Validations.require;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.neuedu.eldercare.ApiException;
import com.neuedu.eldercare.config.DeepSeekClient;
import com.neuedu.eldercare.dao.AiMealDao;
import com.neuedu.eldercare.dao.Database;

import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * AI 膳食安全审查服务：用 DeepSeek 把长者忌口与食品属性抽取成标签， 再用规则比对每日排餐，揪出「忌口 vs 菜品」冲突并给出替代建议。
 *
 * <p>三层设计（答辩可讲）：
 *
 * <ol>
 *   <li>LLM 结构化抽取：饮食偏好文本 -> 忌口标签，膳食库 -> 属性标签；
 *   <li>本地规则比对：忌口标签与食品标签按冲突对照表匹配，秒级、可解释；
 *   <li>LLM 生成建议：冲突说明与替代菜品推荐。
 * </ol>
 */
@Service
public class AiMealService {

    /** 长者忌口标签词表（LLM 只允许输出这些词，保证规则可解释）。 */
    private static final List<String> DIET_TAGS = List.of("清真", "低糖", "软食", "少盐", "忌辛辣", "忌油腻");

    /** 食品属性标签词表（清真由 isHalal 字段本地判定，不交给 LLM）。 */
    private static final List<String> FOOD_TAGS =
            List.of("含猪肉", "高糖", "坚硬", "高盐", "辛辣", "油腻", "低糖", "软食", "清淡", "高蛋白");

    /** 冲突对照表：忌口标签 -> 不允许出现的食品标签。 */
    private static final Map<String, String> CONFLICTS =
            Map.of(
                    "清真", "含猪肉",
                    "低糖", "高糖",
                    "软食", "坚硬",
                    "少盐", "高盐",
                    "忌辛辣", "辛辣",
                    "忌油腻", "油腻");

    private final Database db;
    private final AiMealDao tags;
    private final DeepSeekClient deepSeek;
    private final ObjectMapper json;

    public AiMealService(Database db, DeepSeekClient deepSeek, ObjectMapper json) {
        this.db = db;
        this.tags = new AiMealDao(db);
        this.deepSeek = deepSeek;
        this.json = json;
    }

    // ---------- 标签同步 ----------

    /**
     * 增量同步标签：只为「没有任何标签」的在住客户与食品调用 LLM 补抽。 已有标签的记录不动（改过偏好的客户请用 {@link #syncTags} 全量重建）。
     *
     * @return 是否补抽了新标签
     */
    private boolean syncMissingTags() {
        Set<Long> taggedFoods = new LinkedHashSet<>();
        for (Map<String, Object> r : tags.allFoodTags()) taggedFoods.add(number(r.get("foodId")));
        Set<Long> taggedCustomers = new LinkedHashSet<>();
        for (Map<String, Object> r : tags.allDietTags())
            taggedCustomers.add(number(r.get("customerId")));

        Set<Long> missingFoods = new LinkedHashSet<>();
        for (Map<String, Object> f : db.all("foods"))
            if (!taggedFoods.contains(number(f.get("id")))) missingFoods.add(number(f.get("id")));
        Set<Long> missingCustomers = new LinkedHashSet<>();
        for (Map<String, Object> c : db.findBy("customers", "status", "在住"))
            if (!taggedCustomers.contains(number(c.get("id"))))
                missingCustomers.add(number(c.get("id")));

        List<Map<String, Object>> dietRows =
                missingCustomers.isEmpty() ? List.of() : extractDietTags(missingCustomers);
        List<Map<String, Object>> foodRows =
                missingFoods.isEmpty() ? List.of() : extractFoodTags(missingFoods);
        if (dietRows.isEmpty() && foodRows.isEmpty()) return false;
        db.mutate(
                () -> {
                    for (Map<String, Object> row : dietRows) db.insert("diet_tags", row);
                    for (Map<String, Object> row : foodRows) db.insert("food_tags", row);
                    return null;
                });
        return true;
    }

    /** 重建长者忌口标签与食品属性标签（仅管理员，全量覆盖）。 */
    public Object syncTags(Map<String, Object> user) {
        AccountService.adminOnly(user);
        // LLM 调用放事务外执行，避免网络请求长时间占用数据库事务
        List<Map<String, Object>> dietRows = extractDietTags(Set.of());
        List<Map<String, Object>> foodRows = extractFoodTags(Set.of());
        db.mutate(
                () -> {
                    tags.replaceDietTags(dietRows);
                    tags.replaceFoodTags(foodRows);
                    return null;
                });
        return map("message", "饮食要求已更新", "dietTags", dietRows.size(), "foodTags", foodRows.size());
    }

    /**
     * LLM 从长者饮食偏好文本中抽取忌口标签。
     *
     * @param onlyCustomerIds 只处理这些客户；传空集合表示处理全部在住客户
     */
    private List<Map<String, Object>> extractDietTags(Set<Long> onlyCustomerIds) {
        List<Map<String, Object>> customers = new ArrayList<>();
        for (Map<String, Object> c : db.findBy("customers", "status", "在住")) {
            long id = number(c.get("id"));
            if (!onlyCustomerIds.isEmpty() && !onlyCustomerIds.contains(id)) continue;
            Map<String, Object> p =
                    db.findBy("preferences", "customerId", id).stream()
                            .findFirst()
                            .orElse(Map.of());
            customers.add(
                    map(
                            "id",
                            id,
                            "preferences",
                            text(p.get("preferences"))
                                    + " "
                                    + text(p.get("attention"))
                                    + " "
                                    + text(p.get("remark"))));
        }
        if (customers.isEmpty()) return List.of();
        String system =
                "你是养老机构的膳食安全助手。请从每位长者的饮食偏好文本中抽取忌口标签。"
                        + "只允许使用词表："
                        + String.join("、", DIET_TAGS)
                        + "。"
                        + "文本中没有对应忌口则输出空数组。只输出 JSON，格式："
                        + "{\"customers\":[{\"id\":1,\"tags\":[\"低糖\",\"软食\"]}]}";
        String user = jsonValueString(map("customers", customers));
        JsonNode root = parseLlmJson(deepSeek.chat(system, user, true));
        List<Map<String, Object>> rows = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        for (JsonNode n : root.path("customers")) {
            long customerId = n.path("id").asLong();
            for (JsonNode t : n.path("tags"))
                if (t.isTextual()
                        && DIET_TAGS.contains(t.asText())
                        && seen.add(customerId + ":" + t.asText()))
                    rows.add(map("customerId", customerId, "tag", t.asText()));
        }
        return rows;
    }

    /**
     * LLM 给膳食库打属性标签（清真标签由 isHalal 字段本地判定）。
     *
     * @param onlyFoodIds 只处理这些食品；传空集合表示处理全部食品
     */
    private List<Map<String, Object>> extractFoodTags(Set<Long> onlyFoodIds) {
        List<Map<String, Object>> foods = new ArrayList<>();
        for (Map<String, Object> f : db.all("foods")) {
            long id = number(f.get("id"));
            if (!onlyFoodIds.isEmpty() && !onlyFoodIds.contains(id)) continue;
            foods.add(
                    map(
                            "id",
                            id,
                            "name",
                            text(f.get("foodName")),
                            "type",
                            text(f.get("foodType"))));
        }
        List<Map<String, Object>> rows = new ArrayList<>();
        if (!foods.isEmpty()) {
            String system =
                    "你是养老机构的膳食安全助手。请给每道菜打属性标签。"
                            + "只允许使用词表："
                            + String.join("、", FOOD_TAGS)
                            + "。"
                            + "没有匹配的标签则输出空数组。只输出 JSON，格式："
                            + "{\"foods\":[{\"id\":1,\"tags\":[\"高糖\",\"坚硬\"]}]}";
            String user = jsonValueString(map("foods", foods));
            JsonNode root = parseLlmJson(deepSeek.chat(system, user, true));
            Set<String> seen = new LinkedHashSet<>();
            for (JsonNode n : root.path("foods")) {
                long foodId = n.path("id").asLong();
                for (JsonNode t : n.path("tags"))
                    if (t.isTextual()
                            && FOOD_TAGS.contains(t.asText())
                            && seen.add(foodId + ":" + t.asText()))
                        rows.add(map("foodId", foodId, "tag", t.asText()));
            }
        }
        // 本地规则兜底：isHalal=1 的菜强制打上「清真」，避免 LLM 漏标
        Set<String> seen = new LinkedHashSet<>();
        for (Map<String, Object> r : rows)
            seen.add(number(r.get("foodId")) + ":" + text(r.get("tag")));
        for (Map<String, Object> f : db.all("foods"))
            if ((onlyFoodIds.isEmpty() || onlyFoodIds.contains(number(f.get("id"))))
                    && number(f.get("isHalal")) == 1
                    && seen.add(number(f.get("id")) + ":清真"))
                rows.add(map("foodId", number(f.get("id")), "tag", "清真"));
        return rows;
    }

    // ---------- 安全审查 ----------

    /** 审查指定星期的排餐，返回忌口冲突列表与替代建议（仅管理员）。 */
    public Map<String, Object> review(Map<String, Object> user, String weekDay) {
        AccountService.adminOnly(user);
        if (!Set.of("周一", "周二", "周三", "周四", "周五", "周六", "周日").contains(weekDay))
            throw new ApiException(400, "请选择周一到周日中的一天");
        // 增量同步：只为「还没有标签」的在住客户与食品补抽标签，
        // 新增的长者偏好 / 新食品在下次审查时自动生效
        boolean synced = syncMissingTags();

        // 标签索引：foodId -> 标签集合，customerId -> 标签集合
        Map<Long, List<String>> foodTagIndex = new LinkedHashMap<>();
        for (Map<String, Object> r : tags.allFoodTags())
            foodTagIndex
                    .computeIfAbsent(number(r.get("foodId")), k -> new ArrayList<>())
                    .add(text(r.get("tag")));
        Map<Long, List<String>> dietTagIndex = new LinkedHashMap<>();
        for (Map<String, Object> r : tags.allDietTags())
            dietTagIndex
                    .computeIfAbsent(number(r.get("customerId")), k -> new ArrayList<>())
                    .add(text(r.get("tag")));
        // 在住长者索引：id -> {姓名, 房号}
        Map<Long, Map<String, Object>> customers = new LinkedHashMap<>();
        for (Map<String, Object> c : db.findBy("customers", "status", "在住"))
            customers.put(
                    number(c.get("id")),
                    map("name", text(c.get("customerName")), "roomNo", text(c.get("roomNo"))));

        // 规则比对：当日每餐 × 每位在住长者的忌口
        List<Map<String, Object>> conflicts = new ArrayList<>();
        Map<Long, Map<String, Object>> foodsById = new LinkedHashMap<>();
        for (Map<String, Object> f : db.all("foods")) foodsById.put(number(f.get("id")), f);
        for (Map<String, Object> m : db.all("meals")) {
            if (!weekDay.equals(text(m.get("weekDay")))) continue;
            long mealId = number(m.get("id"));
            long foodId = number(m.get("foodId"));
            Map<String, Object> food = foodsById.get(foodId);
            if (food == null) continue;
            List<String> foodTags = new ArrayList<>(foodTagIndex.getOrDefault(foodId, List.of()));
            for (Map.Entry<Long, List<String>> e : dietTagIndex.entrySet()) {
                if (!customers.containsKey(e.getKey())) continue;
                for (String dietTag : e.getValue()) {
                    String forbidden = CONFLICTS.get(dietTag);
                    if (forbidden != null && foodTags.contains(forbidden))
                        conflicts.add(
                                map(
                                        "mealId", mealId,
                                        "mealType", number(m.get("mealType")),
                                        "foodId", foodId,
                                        "foodName", text(food.get("foodName")),
                                        "customerId", e.getKey(),
                                        "customerName", customers.get(e.getKey()).get("name"),
                                        "roomNo", customers.get(e.getKey()).get("roomNo"),
                                        "dietTag", dietTag,
                                        "foodTag", forbidden));
                }
            }
        }

        // LLM 为每个冲突推荐替代食品
        if (!conflicts.isEmpty()) {
            List<Map<String, Object>> foodList = new ArrayList<>();
            for (Map<String, Object> f : db.all("foods"))
                foodList.add(
                        map(
                                "id",
                                number(f.get("id")),
                                "name",
                                text(f.get("foodName")),
                                "tags",
                                foodTagIndex.getOrDefault(number(f.get("id")), List.of())));
            String system =
                    "你是养老机构的菜单助手。请为每项不适合的菜推荐一道可以换的菜。只从给出的食品列表里选（用 id"
                        + " 表示），推荐的菜要符合对应长者的饮食要求。理由只写一句让长者听得懂的话。找不到合适的菜时，suggestFoodId 写 0。只输出"
                        + " JSON，格式："
                        + "{\"conflicts\":[{\"mealId\":5,\"suggestFoodId\":3,\"reason\":\"山药小米粥糖少，煮得也软。\"}]}";
            String prompt = jsonValueString(map("foods", foodList, "conflicts", conflicts));
            JsonNode root = parseLlmJson(deepSeek.chat(system, prompt, true));
            Map<Long, JsonNode> byMealId = new LinkedHashMap<>();
            for (JsonNode n : root.path("conflicts")) byMealId.put(n.path("mealId").asLong(), n);
            for (Map<String, Object> c : conflicts) {
                JsonNode n = byMealId.get(number(c.get("mealId")));
                c.put("suggestFoodId", n == null ? 0 : n.path("suggestFoodId").asLong());
                c.put("reason", n == null ? "暂时没找到合适的菜" : n.path("reason").asText(""));
            }
        }
        return map("weekDay", weekDay, "synced", synced, "conflicts", conflicts);
    }

    /** 一键替换冲突菜品（同天同餐不允许重复安排同一食品）。 */
    public Object replaceMeal(Map<String, Object> user, long mealId, long newFoodId) {
        AccountService.adminOnly(user);
        return db.mutate(
                () -> {
                    db.lockRow("meals", mealId);
                    Map<String, Object> meal = db.get("meals", mealId);
                    db.get("foods", newFoodId);
                    require(
                            db.all("meals").stream()
                                    .noneMatch(
                                            m ->
                                                    number(m.get("id")) != mealId
                                                            && number(m.get("foodId")) == newFoodId
                                                            && text(m.get("weekDay"))
                                                                    .equals(
                                                                            text(
                                                                                    meal.get(
                                                                                            "weekDay")))
                                                            && number(m.get("mealType"))
                                                                    == number(
                                                                            meal.get("mealType"))),
                            "这顿饭已经有这道菜了");
                    db.update("meals", mealId, map("foodId", newFoodId));
                    return map("message", "已替换");
                });
    }

    // ---------- 工具方法 ----------

    /** 解析 LLM 返回的 JSON 文本，解析失败给出可读错误。 */
    private JsonNode parseLlmJson(String content) {
        try {
            return json.readTree(content);
        } catch (Exception e) {
            throw new ApiException(502, "DeepSeek 返回格式异常：" + content);
        }
    }

    /** 把对象序列化为 JSON 字符串。 */
    private String jsonValueString(Object value) {
        try {
            return json.writeValueAsString(value);
        } catch (Exception e) {
            throw new ApiException(500, "JSON 序列化失败：" + e.getMessage());
        }
    }
}
