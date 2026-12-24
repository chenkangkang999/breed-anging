package com.neuedu.eldercare.approval.service;

import static com.neuedu.eldercare.approval.dao.Database.*;

import com.neuedu.eldercare.approval.ApiException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.Arrays;
import java.util.Map;

/**
 * 输入校验工具：集中提供各业务服务共用的参数断言与格式解析。
 *
 * <p>校验失败统一抛出 {@link ApiException}(400)，提示信息可直接展示给用户。
 * 抽取成独立工具类后，各业务服务不再各自实现一套校验逻辑。
 */
final class Validations {

    private Validations() {}

    /** 断言条件成立，否则抛出 400 业务异常。 */
    static void require(boolean ok, String message) {
        if (!ok) throw new ApiException(400, message);
    }

    /** 校验给定字段均为非空文本，否则提示缺少必填项。 */
    static void required(Map<String, Object> data, String... fields) {
        for (String field : fields) require(!text(data.get(field)).isEmpty(), "请填写必填项：" + field);
    }

    /** 解析日期字符串（取前 10 位），格式错误抛 400。 */
    static LocalDate date(Object v, String label) {
        try {
            return LocalDate.parse(text(v).substring(0, 10));
        } catch (Exception e) {
            throw new ApiException(400, label + "格式应为yyyy-MM-dd");
        }
    }

    /** 解析日期或日期时间字符串，支持 yyyy-MM-dd 与 yyyy-MM-ddTHH:mm。 */
    static LocalDateTime dateTime(Object v, String label) {
        String value = text(v);
        try {
            return value.length() == 10
                    ? LocalDate.parse(value).atStartOfDay()
                    : LocalDateTime.parse(value);
        } catch (DateTimeParseException e) {
            throw new ApiException(400, label + "格式应为yyyy-MM-ddTHH:mm");
        }
    }

    /** 校验开始日期不晚于结束日期。 */
    static void dates(Map<String, Object> m, String start, String end) {
        LocalDate s = date(m.get(start), start), e = date(m.get(end), end);
        require(!e.isBefore(s), "结束日期不能早于开始日期");
    }

    /** 校验数值为正整数。 */
    static void positive(Object value, String label) {
        require(number(value) > 0, label + "必须为正整数");
    }

    /** 校验数值为非负小数（或整数）。 */
    static void decimal(Object value, String label) {
        try {
            require(new BigDecimal(text(value)).signum() >= 0, label + "不可小于0");
        } catch (NumberFormatException e) {
            throw new ApiException(400, label + "格式错误");
        }
    }

    /** 校验值属于允许的取值集合。 */
    static void oneOf(Object value, String field, String... allowed) {
        require(Arrays.asList(allowed).contains(text(value)), field + "取值不正确");
    }
}
