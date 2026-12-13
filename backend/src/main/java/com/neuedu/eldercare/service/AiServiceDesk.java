package com.neuedu.eldercare.service;

import static com.neuedu.eldercare.dao.Database.number;

import com.neuedu.eldercare.ApiException;
import com.neuedu.eldercare.dao.CareRecordDao;
import com.neuedu.eldercare.dao.Database;
import com.neuedu.eldercare.service.AiAssistantService.ChatMessage;
import com.neuedu.eldercare.service.AiAssistantService.Reply;

import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** 客服只查汇总数字和菜单。由登录账号决定能看什么，AI 角色只决定如何解答。 */
@Service
public class AiServiceDesk {
    private final Database db;
    private final CareRecordDao records;

    public AiServiceDesk(Database db) {
        this.db = db;
        this.records = new CareRecordDao(db);
    }

    static String instructions(String role) {
        return switch (role) {
            case "reception" -> "你是前台客服，帮助长者和家属了解入住、探访、外出和退住手续。";
            case "nursing" -> "你是护理助手，向工作人员说明护理设置、购买续费、扣次和记录查询。";
            case "meals" -> "你是膳食助手，解释每周排餐、饮食偏好和忌口登记。不要给出医疗或营养处方。";
            default -> throw new ApiException(400, "请在前台客服、护理助手和膳食助手里选一个");
        };
    }

    /** 能直接核实的答案从本地读取，不把业务记录发给模型。 */
    public Reply lookup(Map<String, Object> user, String question, List<ChatMessage> history) {
        boolean admin = AccountService.admin(user);
        // 空床数量：从床位表实时统计，只允许管理员查看具体数字
        if (question.contains("空床") || question.contains("床位还剩") || question.contains("剩余床位")) {
            if (!admin) return new Reply("空床数量请向前台或管理员确认。", "system");
            long count =
                    db.jdbc.queryForObject(
                            "SELECT COUNT(*) FROM ec_beds WHERE status='空闲'", Long.class);
            return new Reply("现在有 " + count + " 张空床。办理入住时，请再确认选中的床位是否空闲。", "system", "床位示意图");
        }
        // 今日护理记录数：管理员看全院，健康管家只看自己负责的长者
        if ((question.contains("今天") || question.contains("今日"))
                && question.contains("护理")
                && containsAny(question, "多少", "几条", "几次", "统计")) {
            long count =
                    admin
                            ? records.countTodayForAdmin()
                            : records.countTodayForCaregiver(number(user.get("id")));
            String scope = admin ? "全院" : "您负责的长者";
            return new Reply(scope + "今天已有 " + count + " 条护理记录。可以打开记录，按日期查看明细。", "system", "护理记录");
        }
        // 忌口、过敏、饮食调整类问题：本地回答不了，放行给大模型结合知识库解答
        if (containsAny(question, "忌口", "不能吃", "适合", "建议", "可以吃", "应该吃", "怎么", "修改", "添加", "过敏")) {
            return null;
        }
        // 追问“那明天呢”沿用上一餐，追问“晚餐呢”沿用上一天。
        if (!history.isEmpty()) {
            ChatMessage last = history.get(history.size() - 1);
            String answer = last.content();
            if ("assistant".equals(last.role()) && answer.matches("(?s)周[一二三四五六日]的菜单\\n.*")) {
                if (question.matches("那?(今天|明天|后天|(?:周|星期)[一二三四五六日天])呢?[？?]?")) {
                    String previousMeal = "";
                    if (answer.lines().count() == 2) {
                        for (String meal : List.of("早餐", "午餐", "晚餐")) {
                            if (answer.contains(meal + "：")) previousMeal = meal;
                        }
                    }
                    return menu(question + previousMeal, admin);
                }
                if (question.matches("那?[早午晚][饭餐](呢|吃什么|吃啥|有什么菜)?[？?]?")) {
                    return menu(answer.substring(0, 2) + question, admin);
                }
            }
        }
        // 菜单类问题：直接查本地排餐表，不经过大模型，回答快且不会编造菜名
        if (containsAny(question, "吃什么", "吃啥", "有什么菜", "菜单", "吃的是什么", "吃哪些", "餐呢", "饭呢", "食谱")
                || question.matches(".*[早午晚][餐饭](有什么|有啥|安排|是什么)?[？?]?")) {
            return menu(question, admin);
        }
        return null;
    }

    private static boolean containsAny(String text, String... words) {
        for (String word : words) {
            if (text.contains(word)) return true;
        }
        return false;
    }

    private Reply menu(String question, boolean admin) {
        // 日期解析：默认今天，问题里带“明天/后天”就顺延；再把星期几换成“周X”
        LocalDate date = LocalDate.now(ZoneId.of("Asia/Shanghai"));
        if (question.contains("明天")) date = date.plusDays(1);
        if (question.contains("后天")) date = date.plusDays(2);
        String[] days = {"周一", "周二", "周三", "周四", "周五", "周六", "周日"};
        String day = days[date.getDayOfWeek().getValue() - 1];
        // 统一成“周X”再匹配，兼容“星期天/周天”等写法；问题里明确说了周几就以问题为准
        String normalized = question.replace("星期", "周").replace("周天", "周日");
        for (String name : days) {
            if (normalized.contains(name)) day = name;
        }
        // 餐次解析：未指定餐次就三餐都查，指定了只查对应餐次
        String[] meals = {"早餐", "午餐", "晚餐"};
        int selected = 0;
        if (containsAny(question, "早饭", "早餐", "早上")) selected = 1;
        if (containsAny(question, "午饭", "午餐", "中午")) selected = 2;
        if (containsAny(question, "晚饭", "晚餐", "晚上")) selected = 3;
        List<String> lines = new ArrayList<>();
        for (int i = 1; i <= meals.length; i++) {
            if (selected != 0 && selected != i) continue;
            // 按“周X + 餐次”查排餐表并拼接菜名；没排菜时提示去问食堂
            List<String> foods =
                    db.jdbc.queryForList(
                            "SELECT f.food_name FROM ec_meals m JOIN ec_foods f ON f.id=m.food_id "
                                    + "WHERE m.week_day=? AND m.meal_type=? ORDER BY m.id",
                            String.class,
                            day,
                            i);
            lines.add(
                    meals[i - 1]
                            + "："
                            + (foods.isEmpty() ? "还没排好，请问一下食堂" : String.join("、", foods)));
        }
        return new Reply(day + "的菜单\n" + String.join("\n", lines), "system", admin ? "膳食管理" : null);
    }
}
