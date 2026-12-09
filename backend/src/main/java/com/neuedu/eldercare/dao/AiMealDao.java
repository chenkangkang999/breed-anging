package com.neuedu.eldercare.dao;

import static com.neuedu.eldercare.dao.Database.number;

import java.util.List;
import java.util.Map;

/**
 * AI 膳食审查相关标签表 DAO：食品属性标签与长者忌口标签的批量读写。
 */
public class AiMealDao {

    private final Database db;

    public AiMealDao(Database db) {
        this.db = db;
    }

    /** 查询全部食品属性标签。 */
    public List<Map<String, Object>> allFoodTags() {
        return db.all("food_tags");
    }

    /** 查询全部长者忌口标签。 */
    public List<Map<String, Object>> allDietTags() {
        return db.all("diet_tags");
    }

    /** 全量重建食品标签（调用方需在事务内执行）。 */
    public void replaceFoodTags(List<Map<String, Object>> rows) {
        replace("food_tags", rows);
    }

    /** 全量重建忌口标签（调用方需在事务内执行）。 */
    public void replaceDietTags(List<Map<String, Object>> rows) {
        replace("diet_tags", rows);
    }

    /** 清空旧标签后批量插入新标签。 */
    private void replace(String table, List<Map<String, Object>> rows) {
        for (Map<String, Object> r : db.all(table)) db.delete(table, number(r.get("id")));
        for (Map<String, Object> r : rows) db.insert(table, r);
    }
}
