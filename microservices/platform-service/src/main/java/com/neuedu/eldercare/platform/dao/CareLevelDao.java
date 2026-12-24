package com.neuedu.eldercare.platform.dao;

import static com.neuedu.eldercare.platform.dao.Database.map;
import static com.neuedu.eldercare.platform.dao.Database.number;

import java.util.List;
import java.util.Map;

/**
 * 护理级别 DAO：负责 ec_care_levels（护理级别）与 ec_level_items（级别-项目关联）的增删改查。
 */
public class CareLevelDao {

    private final Database db;

    public CareLevelDao(Database db) {
        this.db = db;
    }

    /** 查询全部护理级别（不含项目关联）。 */
    public List<Map<String, Object>> all() {
        return db.all("care_levels");
    }

    /** 查询全部护理级别，并附上每个级别包含的护理项目 id 列表（itemIds），供前端展示。 */
    public List<Map<String, Object>> levels() {
        List<Map<String, Object>> rows = db.all("care_levels");
        List<Map<String, Object>> links = db.all("level_items");
        for (var row : rows)
            row.put(
                    "itemIds",
                    links.stream()
                            .filter(l -> number(l.get("levelId")) == number(row.get("id")))
                            .map(l -> l.get("itemId"))
                            .toList());
        return rows;
    }

    /** 按主键查询级别，不存在返回 404。 */
    public Map<String, Object> byId(long id) {
        return db.get("care_levels", id);
    }

    /** 新增护理级别。 */
    public Map<String, Object> insert(Map<String, Object> data) {
        return db.insert("care_levels", data);
    }

    /** 修改护理级别。 */
    public Map<String, Object> update(long id, Map<String, Object> data) {
        return db.update("care_levels", id, data);
    }

    /** 删除护理级别。 */
    public void delete(long id) {
        db.delete("care_levels", id);
    }

    // ---------- 级别与护理项目的关联（level_items） ----------

    /** 查询某个级别包含的全部项目关联。 */
    public List<Map<String, Object>> linksByLevel(long levelId) {
        return db.findBy("level_items", "levelId", levelId);
    }

    /** 查询某个项目被哪些级别引用。 */
    public List<Map<String, Object>> linksByItem(long itemId) {
        return db.findBy("level_items", "itemId", itemId);
    }

    /** 判断级别与项目之间是否存在关联。 */
    public boolean linkExists(long levelId, long itemId) {
        return db.all("level_items").stream()
                .anyMatch(
                        l ->
                                number(l.get("levelId")) == levelId
                                        && number(l.get("itemId")) == itemId);
    }

    /** 新增一条级别-项目关联。 */
    public Map<String, Object> insertLink(long levelId, long itemId) {
        return db.insert("level_items", map("levelId", levelId, "itemId", itemId));
    }

    /** 删除一条级别-项目关联。 */
    public void deleteLink(long id) {
        db.delete("level_items", id);
    }

    /** 删除某级别的全部项目关联（级别变更时重建关联前调用）。 */
    public void deleteLinksByLevel(long levelId) {
        for (var link : linksByLevel(levelId)) deleteLink(number(link.get("id")));
    }

    /** 删除某项目的全部级别引用（删除护理项目前调用）。 */
    public void deleteLinksByItem(long itemId) {
        for (var link : linksByItem(itemId)) deleteLink(number(link.get("id")));
    }
}
