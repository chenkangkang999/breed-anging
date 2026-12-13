package com.neuedu.eldercare.service;

import java.util.List;

/** 系统操作入口与角色说明。这里的名称与页面导航保持一致。 */
final class AiOperationGuide {

    record Entry(
            String path,
            String instructions,
            String adminInstructions,
            boolean adminOnly,
            List<String> keywords) {

        String instructions(boolean admin) {
            return admin ? instructions + adminInstructions : instructions;
        }
    }

    private static final List<Entry> ENTRIES =
            List.of(
                    new Entry(
                            "护理管理 → 护理项目",
                            "点击「新增护理项目」，填好编号、名称、单价、周期和次数，核对后保存。",
                            "",
                            true,
                            List.of("新增护理项目", "护理项目在哪", "添加护理项目")),
                    new Entry(
                            "护理管理 → 护理级别",
                            "先新增护理级别，再为这个级别配置需要的护理项目。",
                            "",
                            true,
                            List.of("新增护理级别", "护理级别在哪", "配置护理项目")),
                    new Entry(
                            "护理管理 → 护理记录",
                            "先选长者或输入想查的字，再点「查询」。点「详情」可以看这条记录，"
                                    + "点「导出当前筛选结果」可以下载成表格。健康管家只能看自己负责的长者的记录。",
                            "",
                            false,
                            List.of("护理记录", "护理历史", "查看护理", "查护理", "查询护理")),
                    new Entry(
                            "健康管家 → 日常护理",
                            "在长者所在行点击「录入护理」，选择已购买的项目并填入实际执行情况，核对后保存。",
                            "",
                            false,
                            List.of("日常护理", "录入护理", "护理怎么录", "新增护理记录", "护理扣次", "扣次", "扣减次数")),
                    new Entry(
                            "客户管理 → 外出登记",
                            "点击「提交外出申请」，选择长者并填写外出时间与预计回院时间。审批通过且未登记回院的申请可点击「回院登记」。外出审批由管理员办理。",
                            "管理员可在待审批记录点击「审批」。",
                            false,
                            List.of("外出", "回院", "请假")),
                    new Entry(
                            "客户管理 → 退住登记",
                            "点击「提交退住申请」，填写退住类型和申请原因。查看已有申请可点击「详情」。退住审批由管理员办理。",
                            "管理员可在待审批记录点击「审批」。",
                            false,
                            List.of("退住", "退院")),
                    new Entry(
                            "健康管家 → 服务关注",
                            "可以查询已购服务、剩余次数和到期日。购买或续费由管理员办理。",
                            "管理员可点「购买护理服务」或选择已有服务行的「续费」。",
                            false,
                            List.of("服务关注", "购买护理", "购买服务", "续费", "已购服务", "剩余次数")),
                    new Entry(
                            "客户管理 → 入住登记",
                            "点击「新增入住」，填写长者资料、选择空闲床位，核对后保存。",
                            "",
                            true,
                            List.of("入住登记", "新增入住", "办理入住", "入住")),
                    new Entry(
                            "床位管理 → 床位示意图",
                            "选择楼层查看床位状态。要查询使用历史，请切换至「床位使用详情」。",
                            "",
                            true,
                            List.of("床位管理", "床位示意", "空床位", "床位", "房间分配")),
                    new Entry(
                            "护理管理 → 客户护理设置",
                            "找到对应长者后，点击「设置级别」选择护理级别。",
                            "",
                            true,
                            List.of("客户护理设置", "设置级别", "给长者设置护理级别")),
                    new Entry(
                            "用户管理",
                            "点击「新增用户」添加账号，或通过对应行的「修改」更新信息。",
                            "",
                            true,
                            List.of("用户管理", "新增用户", "添加账号", "修改账号", "账号")),
                    new Entry(
                            "在线缴费",
                            "在这里可以查看缴费记录，也可以添加演示缴费。",
                            "",
                            true,
                            List.of("在线缴费", "沙箱", "支付", "缴费")),
                    new Entry(
                            "膳食管理 → 膳食日历",
                            "按星期和早、中、晚餐看菜单。想改食品资料，点「食品库」。想改长者爱吃或不能吃的东西，点「饮食偏好」。",
                            "",
                            true,
                            List.of("膳食管理", "膳食日历", "食品库", "排餐", "饮食偏好", "忌口", "菜单")));

    private AiOperationGuide() {}

    static Entry find(String question) {
        Entry best = null;
        int matchedLength = 0;
        for (Entry entry : ENTRIES) {
            for (String word : entry.keywords()) {
                if (word.length() > matchedLength && question.contains(word)) {
                    best = entry;
                    matchedLength = word.length();
                }
            }
        }
        return best;
    }

    static String examples(boolean admin) {
        return admin
                ? "请说明具体的操作。可以问怎么查护理记录、哪里办理外出、如何录入住，或在哪里查看床位。"
                : "请说明具体的操作。可以问怎么查护理记录、如何录入日常护理，或在哪里提交外出和退住申请。";
    }
}
