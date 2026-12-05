package com.fib.fib.miscellaneous.turret;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import java.util.List;

/**
 * 炮塔模块物品（设计稿 §3 模块表 + §4 智能模块）。
 *
 * <p>每个模块<b>都有代价</b>，不是纯加成。参数直接写在枚举里，
 * 避免再开一套 json 数据表 —— 这些数值要和服务端逻辑强耦合，
 * 放代码里改起来反而直观。</p>
 */
public enum TurretModule {

    /** 智能模块：四合一（索敌/提前量/预警/IFF）。占唯一智能槽。 */
    SMART("smart", "智能模块", SlotKind.SMART,
            "+25% 探测半径，可算弹道提前量，默认不打玩家",
            "占掉唯一智能槽；工作时蓝光暴露位置"),

    /** 装甲板：减伤 + 加血。 */
    ARMOR_PLATE("armor_plate", "装甲板", SlotKind.ARMOR,
            "血量 +150，受到伤害 ÷1.6",
            "云台转速 −20%（装甲增重）"),

    /** 冷却组件：过热阈值提高。 */
    COOLING("cooling", "冷却组件", SlotKind.MODULE,
            "过热上限 +80%（加特林可长点射）",
            "被打中时 15% 概率损坏"),

    /** 稳定器：被击退时精度不崩。 */
    STABILIZER("stabilizer", "稳定器", SlotKind.MODULE,
            "受击退/载具上时精度不崩",
            "云台转速 −10%"),

    /** 自动供弹：从相邻容器补弹。 */
    AUTO_FEED("auto_feed", "自动供弹", SlotKind.MODULE,
            "从相邻容器自动补弹",
            "补弹时 1 秒硬直，不能开火"),

    /** 热成像：穿黑暗索敌。 */
    THERMAL("thermal", "热成像", SlotKind.MODULE,
            "探测半径 +25%，黑暗中也有效",
            "对亡灵类冷目标识别变慢"),

    /** 维修纳米机：缓慢回血。 */
    REPAIR_NANO("repair_nano", "维修纳米机", SlotKind.MODULE,
            "每 5 秒回 1 点结构值",
            "战斗中失效；耗电大户");

    /** 模块可放入哪类槽。 */
    public enum SlotKind {
        /** 智能槽（只有一个）。 */
        SMART,
        /** 装甲槽。 */
        ARMOR,
        /** 通用模块槽（两个）。 */
        MODULE
    }

    private final String id;
    private final String displayName;
    private final SlotKind slotKind;
    private final String benefit;
    private final String cost;

    TurretModule(String id, String displayName, SlotKind slotKind,
                 String benefit, String cost) {
        this.id = id;
        this.displayName = displayName;
        this.slotKind = slotKind;
        this.benefit = benefit;
        this.cost = cost;
    }

    public String getId() {
        return id;
    }

    public String getDisplayName() {
        return displayName;
    }

    public SlotKind getSlotKind() {
        return slotKind;
    }

    public String getBenefit() {
        return benefit;
    }

    public String getCost() {
        return cost;
    }

    /** 物品 → 模块。不是模块物品返回 null。 */
    public static TurretModule of(ItemStack stack) {
        if (stack.isEmpty() || !(stack.getItem() instanceof ModuleItem mi)) {
            return null;
        }
        return mi.getModule();
    }

    /** 模块物品。 */
    public static class ModuleItem extends Item {

        private final TurretModule module;

        public ModuleItem(TurretModule module, Properties properties) {
            super(properties);
            this.module = module;
        }

        public TurretModule getModule() {
            return module;
        }

        @Override
        public void appendHoverText(ItemStack stack, Level level,
                                    List<Component> tooltip, TooltipFlag flag) {
            tooltip.add(Component.literal(module.getBenefit())
                    .withStyle(ChatFormatting.GREEN));
            tooltip.add(Component.literal("代价：" + module.getCost())
                    .withStyle(ChatFormatting.RED));
            super.appendHoverText(stack, level, tooltip, flag);
        }
    }
}
