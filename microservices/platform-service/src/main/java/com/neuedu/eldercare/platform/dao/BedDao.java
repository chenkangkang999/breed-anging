package com.neuedu.eldercare.platform.dao;

import java.util.List;
import java.util.Map;

/**
 * 床位表 DAO：负责 ec_beds 的查询，以及床位占用 / 释放 / 状态变更等
 * 跨表原子操作（内部调用 {@link Database} 的条件更新）。
 */
public class BedDao {

    private final Database db;

    public BedDao(Database db) {
        this.db = db;
    }

    /** 查询全部床位。 */
    public List<Map<String, Object>> all() {
        return db.all("beds");
    }

    /** 按主键查询床位，不存在返回 404。 */
    public Map<String, Object> byId(long id) {
        return db.get("beds", id);
    }

    /** 修改床位信息。 */
    public Map<String, Object> update(long id, Map<String, Object> data) {
        return db.update("beds", id, data);
    }

    /** 条件更新式占用床位：仅当床位空闲且无生效占用记录时成功。 */
    public void claim(long id) {
        db.claimBed(id);
    }

    /** 释放床位：仅当该床无生效历史占用、且无其他在住客户时置为空闲。 */
    public void release(long bedId, long customerId) {
        db.releaseBed(bedId, customerId);
    }

    /** 变更已占用床位的状态（如"有人"->"外出"）。 */
    public void changeOccupiedStatus(long bedId, long customerId, String expected, String next) {
        db.changeOccupiedBedStatus(bedId, customerId, expected, next);
    }
}
