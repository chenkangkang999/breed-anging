package com.neuedu.eldercare.service;

import java.util.List;

/** 院务问答资料。内容描述通用办理流程，具体规定由院方确认。 */
final class EldercareKnowledge {

    private record Topic(String title, String answer, List<String> keywords) {}

    private static final List<Topic> TOPICS =
            List.of(
                    new Topic(
                            "退住与结算",
                            "如果准备搬出，请先告诉前台，问清哪天走、费用怎么算，还有哪些东西要交接。" + "工作人员确认后，会告诉您怎么办手续。",
                            List.of("退住", "退房", "退院", "离院", "结算")),
                    new Topic(
                            "外出与回院",
                            "想出门时，请先告诉管家或前台，几点出去、大约几点回来。" + "回来后，请再和工作人员打个招呼。",
                            List.of("外出", "回院", "请假", "接走", "出门")),
                    new Topic(
                            "家属探访",
                            "来看望家人之前，可以先问前台什么时候能来、到哪儿登记、要不要有人陪同。" + "到院后先找前台登记，时间有变也请提前说一声。",
                            List.of("探视", "探访", "看望", "来访", "探望", "家属", "访客")),
                    new Topic(
                            "膳食服务",
                            "想知道吃什么，可以问前台或食堂；有不爱吃或不能吃的东西，也可以当面告诉工作人员。" + "想换菜的话，请先问问当天能不能调整。",
                            List.of("膳食", "餐", "忌口", "菜单", "吃", "饮食", "配餐", "食堂")),
                    new Topic(
                            "费用与服务范围",
                            "住什么房间、需要哪些照顾，收费可能不一样。" + "办理前可以请前台说清楚收多少钱、包含哪些服务。",
                            List.of("费用", "收费", "价格", "多少钱", "付款", "押金", "自费")),
                    new Topic(
                            "入住咨询",
                            "想来住，可以先问前台有没有空床、能不能参观、要带些什么。" + "需要带的证件和能入住的日期，请向前台问清楚。",
                            List.of("入住", "参观", "床位", "想来住", "材料", "证件")),
                    new Topic(
                            "日常服务",
                            "院里能帮忙照顾日常起居、安排吃饭，也有活动可以参加。" + "想改服务或有问题，可以找管家或前台。",
                            List.of("活动", "服务", "联系", "管家", "反馈")));

    private EldercareKnowledge() {}

    static String instructions() {
        StringBuilder content = new StringBuilder();
        for (Topic topic : TOPICS) {
            content.append(topic.title()).append("：").append(topic.answer()).append("\n");
        }
        return content.toString();
    }

    static String findAnswer(String question) {
        for (Topic topic : TOPICS) {
            for (String keyword : topic.keywords()) {
                if (question.contains(keyword)) {
                    return topic.answer();
                }
            }
        }
        return "";
    }
}
