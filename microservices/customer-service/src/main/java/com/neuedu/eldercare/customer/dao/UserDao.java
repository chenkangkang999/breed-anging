package com.neuedu.eldercare.customer.dao;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 用户表 DAO：负责 ec_users（系统账号）的增删改查。
 */
public class UserDao {

    private final Database db;

    public UserDao(Database db) {
        this.db = db;
    }

    /** 查询全部账号。 */
    public List<Map<String, Object>> all() {
        return db.all("users");
    }

    /** 按主键查询账号，不存在返回 404。 */
    public Map<String, Object> byId(long id) {
        return db.get("users", id);
    }

    /** 按主键查询账号，返回 Optional（供会话校验使用）。 */
    public Optional<Map<String, Object>> findById(long id) {
        return db.findBy("users", "id", id).stream().findFirst();
    }

    /** 按登录名查询账号，返回 Optional（登录与唯一性校验使用）。 */
    public Optional<Map<String, Object>> byUsername(String username) {
        return db.findBy("users", "username", username).stream().findFirst();
    }

    /** 新增账号。 */
    public Map<String, Object> insert(Map<String, Object> data) {
        return db.insert("users", data);
    }

    /** 修改账号。 */
    public Map<String, Object> update(long id, Map<String, Object> data) {
        return db.update("users", id, data);
    }

    /** 删除账号。 */
    public void delete(long id) {
        db.delete("users", id);
    }
}
