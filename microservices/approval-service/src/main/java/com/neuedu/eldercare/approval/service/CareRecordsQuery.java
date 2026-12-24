package com.neuedu.eldercare.approval.service;

import static com.neuedu.eldercare.approval.dao.Database.map;
import static com.neuedu.eldercare.approval.dao.Database.number;

import com.neuedu.eldercare.approval.ApiException;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 护理记录查询：负责护理记录列表的关键词检索、客户筛选与分页。
 *
 * <p>查询结果通过左连接关联客户、护理项目和负责管家，即使客户 / 项目已归档
 * 也能显示占位文本（"已归档客户"等），避免历史记录因关联数据缺失而无法展示。
 */
@Component
public class CareRecordsQuery {

    /** 查询字段：基础列 + 关联显示列（客户名、项目名、管家名）。 */
    private static final String SELECT =
            """
            SELECT r.id, r.customer_id, r.item_id, r.service_id, r.user_id,
                   r.nursing_time, r.nursing_content, r.nursing_count,
                   COALESCE(c.customer_name, '已归档客户') AS customer_name,
                   COALESCE(i.nursing_name, '已归档项目') AS item_name,
                   COALESCE(u.nickname, '未分配') AS caregiver_name
            """;

    /** 关联部分：护理记录左连接客户、护理项目、用户表。 */
    private static final String JOINS =
            """
            FROM ec_care_records r
            LEFT JOIN ec_customers c ON c.id = r.customer_id
            LEFT JOIN ec_care_items i ON i.id = r.item_id
            LEFT JOIN ec_users u ON u.id = r.user_id
            """;

    /** 关键词检索时命中的字段列表（统一转小写后模糊匹配）。 */
    private static final List<String> SEARCH_FIELDS =
            List.of(
                    "COALESCE(c.customer_name, '已归档客户')",
                    "COALESCE(i.nursing_name, '已归档项目')",
                    "COALESCE(SUBSTRING(REPLACE(r.nursing_time, 'T', ' '), 1, 16), '—')",
                    "COALESCE(r.nursing_content, '—')",
                    "COALESCE(CAST(r.nursing_count AS CHAR(32)), '—')",
                    "COALESCE(u.nickname, '未分配')");

    private final JdbcTemplate jdbc;

    public CareRecordsQuery(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * 搜索护理记录。
     *
     * <p>普通健康管家只能查看自己负责客户的记录；管理员可查看全部。
     * 使用 REPEATABLE_READ 隔离级别，保证分页过程中数据一致性。
     *
     * @param actor      当前操作者
     * @param keyword    关键词（可为空）
     * @param customerId 客户 ID（可为空）
     * @param page       页码，从 1 开始
     * @param size       每页条数，1~100
     * @param export     是否导出全部（忽略分页，返回全量结果）
     */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Map<String, Object> search(
            Map<String, Object> actor,
            String keyword,
            Long customerId,
            int page,
            int size,
            boolean export) {
        if (page < 1 || size < 1 || size > 100 || (customerId != null && customerId < 1)) {
            throw new ApiException(400, "护理记录的筛选或分页参数不正确");
        }
        String q = keyword.strip().toLowerCase(Locale.ROOT);
        if (q.length() > 200) {
            throw new ApiException(400, "查询关键词不能超过 200 字");
        }

        boolean admin = AccountService.admin(actor);
        List<String> conditions = new ArrayList<>();
        List<Object> parameters = new ArrayList<>();
        String joins = JOINS;
        if (!admin) {
            // 非管理员：限定管家本人 + 本人负责的客户
            long actorId = number(actor.get("id"));
            joins += " AND u.id = ? ";
            parameters.add(actorId);
            conditions.add("c.user_id = ?");
            parameters.add(actorId);
        }
        if (customerId != null) {
            conditions.add("r.customer_id = ?");
            parameters.add(customerId);
        }
        if (!q.isEmpty()) {
            // 关键词模糊匹配：转义 !、%、_ 后再拼 LIKE，避免用户输入破坏匹配语义
            List<String> keywordConditions = new ArrayList<>();
            String pattern = "%" + q.replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%";
            for (String field : SEARCH_FIELDS) {
                keywordConditions.add("LOWER(" + field + ") LIKE ? ESCAPE '!'");
                parameters.add(pattern);
            }
            conditions.add("(" + String.join(" OR ", keywordConditions) + ")");
        }
        String source =
                joins + (conditions.isEmpty() ? "" : " WHERE " + String.join(" AND ", conditions));
        String ordered = SELECT + source + " ORDER BY r.id DESC";
        if (export) {
            // 导出：不分页，返回全部匹配记录
            var rows = jdbc.query(ordered, CareRecordsQuery::readRow, parameters.toArray());
            return map("rows", rows, "total", rows.size(), "page", 1, "size", rows.size());
        }
        long total =
                jdbc.queryForObject("SELECT COUNT(*) " + source, Long.class, parameters.toArray());
        parameters.add(size);
        parameters.add((long) (page - 1) * size);
        var rows =
                jdbc.query(
                        ordered + " LIMIT ? OFFSET ?",
                        CareRecordsQuery::readRow,
                        parameters.toArray());
        return map("rows", rows, "total", total, "page", page, "size", size);
    }

    /** 把一行查询结果转换为前端可用的 Map（驼峰命名）。 */
    private static Map<String, Object> readRow(ResultSet row, int rowNumber) throws SQLException {
        return map(
                "id",
                row.getLong("id"),
                "customerId",
                row.getObject("customer_id"),
                "itemId",
                row.getObject("item_id"),
                "serviceId",
                row.getObject("service_id"),
                "userId",
                row.getObject("user_id"),
                "nursingTime",
                row.getString("nursing_time"),
                "nursingContent",
                row.getString("nursing_content"),
                "nursingCount",
                row.getObject("nursing_count"),
                "customerName",
                row.getString("customer_name"),
                "itemName",
                row.getString("item_name"),
                "caregiverName",
                row.getString("caregiver_name"));
    }
}
