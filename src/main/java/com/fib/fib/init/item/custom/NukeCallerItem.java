package com.fib.fib.init.item.custom;

import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraftforge.client.extensions.common.IClientItemExtensions;
import software.bernie.geckolib.animatable.GeoItem;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.util.GeckoLibUtil;

import java.util.List;
import java.util.function.Consumer;

/**
 * 打击呼叫器（Nuke Caller）。
 *
 * <p>可重复使用、无耐久。按住右键 5 秒完成坐标锁定，
 * 锁定后 3 分钟核弹落在目标上方并起爆。</p>
 *
 * <h2>为什么不走原版「使用物品」机制</h2>
 * <p>之前用 {@code Item.use()} + {@code getUseDuration()} 实现长按，有两个硬伤：</p>
 * <ol>
 *   <li>原版会在「使用」期间播放手臂动作，且到达 duration 后自动
 *       {@code completeUsingItem()} → {@code releaseUsing()}，把进度打断；</li>
 *   <li>客户端与服务端的 {@code useItemRemaining} 稍有不同步，进度就会提前归零。</li>
 * </ol>
 *
 * <p>现在改为：<b>{@code use()} 只转告「按下」这一件事，
 * 长按计时完全由客户端 {@code NukeCallerClientHandler} 在 tick 里做</b>，
 * 再用 {@code CallerInputPacket} 把「按住/松开」同步给服务端累计。
 * 物品不进入「使用中」状态，因此没有手臂动作，也不会被使用结束打断。</p>
 */
public class NukeCallerItem extends Item implements GeoItem {

    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);

    public NukeCallerItem(Properties properties) {
        super(properties);
    }

    /**
     * 右键：只通知「开始长按」。
     *
     * <p>返回 {@link InteractionResultHolder#pass} 而不是 consume，
     * 避免把物品标记成「使用中」——那才会触发原版的举物动画与自动结束。</p>
     */
    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        // 完全交给客户端的 CallerInputPacket 驱动，这里只拒绝原版交互
        // （不返回 PASS / SUCCESS，避免客户端每 tick 重发的 use 包干扰状态机）
        return InteractionResultHolder.fail(stack);
    }

    @Override
    public boolean isEnchantable(ItemStack stack) {
        return false;
    }

    @Override
    public boolean isBarVisible(ItemStack stack) {
        return false;
    }

    @Override
    public void appendHoverText(ItemStack stack, Level level, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("item.fib_mod.nuke_caller.desc"));
        tooltip.add(Component.translatable("item.fib_mod.nuke_caller.desc2"));
        super.appendHoverText(stack, level, tooltip, flag);
    }

    // ==================================================================
    // GeckoLib
    // ==================================================================

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        // 呼叫器没有导出动画，不需要控制器
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return this.cache;
    }

    /**
     * 客户端渲染扩展：把 3D 渲染器挂到物品上。
     *
     * <p><b>注意</b>：只有把物品模型改成 {@code builtin/entity}
     * （见 {@code models/item/nuke_caller.json}）后，Forge 才会走自定义渲染这条路；
     * 否则 {@code ItemRenderer} 里的 {@code isCustomRenderer()} 为 false，
     * 会直接用 2D 贴图画，这里返回的渲染器根本不会被调用。</p>
     */
    @Override
    public void initializeClient(Consumer<IClientItemExtensions> consumer) {
        consumer.accept(new IClientItemExtensions() {
            private BlockEntityWithoutLevelRenderer renderer;

            @Override
            public BlockEntityWithoutLevelRenderer getCustomRenderer() {
                if (this.renderer == null) {
                    this.renderer = new com.fib.fib.client.render.item.NukeCallerItemRenderer();
                }
                return this.renderer;
            }
        });
    }
}
