/**
 * 导航配置：定义侧边栏导航项与各模块下的二级页签。
 * 仅负责界面结构（模块入口与页签标题），不包含业务数据。
 */
import {
  LayoutDashboard,
  Users,
  BedDouble,
  HeartPulse,
  HandHeart,
  Utensils,
  ShieldCheck,
  Wallet,
} from "lucide-vue-next";

/** 侧边栏导航项：id 为模块标识，admin 表示仅管理员可见。 */
export const navigation = [
  {
    id: "dashboard",
    name: "颐养工作台",
    icon: LayoutDashboard,
    caption: "工作空间",
  },
  { id: "customers", name: "客户管理", icon: Users, sub: "长者信息与出入院" },
  { id: "beds", name: "床位管理", icon: BedDouble, admin: true },
  { id: "nursing", name: "护理管理", icon: HeartPulse },
  { id: "steward", name: "健康管家", icon: HandHeart },
  { id: "meals", name: "膳食管理", icon: Utensils, admin: true },
  { id: "pay", name: "在线缴费", icon: Wallet, sub: "支付宝沙箱支付", admin: true },
  { id: "users", name: "用户管理", icon: ShieldCheck, admin: true },
];

/** 各模块下的二级页签，[key, 标题] 形式。 */
export const tabs = {
  customers: [
    ["customers", "入住登记"],
    ["checkouts", "退住登记"],
    ["outings", "外出登记"],
  ],
  beds: [
    ["map", "床位示意图"],
    ["bedHistory", "床位使用详情"],
  ],
  nursing: [
    ["careItems", "护理项目"],
    ["careLevels", "护理级别"],
    ["customerCare", "客户护理设置"],
    ["careRecords", "护理记录"],
  ],
  steward: [
    ["assignments", "设置服务对象"],
    ["services", "服务关注"],
    ["daily", "日常护理"],
  ],
};
