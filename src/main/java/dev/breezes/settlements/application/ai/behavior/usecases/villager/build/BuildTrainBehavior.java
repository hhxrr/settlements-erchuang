package dev.breezes.settlements.application.ai.behavior.usecases.villager.build;

import dev.breezes.settlements.application.ai.behavior.runtime.AbstractBehavior;
import dev.breezes.settlements.application.ai.behavior.runtime.BehaviorSupport;
import dev.breezes.settlements.compat.create.build.TrainBuilder;
import dev.breezes.settlements.domain.time.ClockTicks;
import dev.breezes.settlements.infrastructure.minecraft.entities.villager.BaseVillager;
import dev.breezes.settlements.infrastructure.minecraft.items.BuildOrderItem;
import lombok.CustomLog;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

import javax.annotation.Nonnull;
import java.util.Optional;

/**
 * 建造火车行为（机械师核心能力）：消费 TRAIN 订单 → 在村庄附近铺设一段铁轨并放上机械动力火车。
 * <p>
 * 真正的「可行驶火车」需在游戏内完成 Create 的火车装配（见 {@link TrainBuilder} 说明）；本行为先以方块搭出
 * 静态火车外形并保证铁轨就绪，机械动力未安装时降级为原版铁轨 + 矿车。
 */
@CustomLog(topic = "behavior")
public class BuildTrainBehavior extends AbstractBehavior<BaseVillager> {

    public BuildTrainBehavior(@Nonnull BehaviorSupport support) {
        super(log, ClockTicks.seconds(2).asTickable(), ClockTicks.seconds(40).asTickable());
    }

    @Override
    public void doStart(@Nonnull Level world, @Nonnull BaseVillager villager) {
        Optional<ItemStack> order = villager.getSettlementsInventory()
                .findFirst(stack -> BuildOrderItem.isOrder(stack));
        if (order.isEmpty() || BuildOrderItem.getPlanType(order.get()) != BuildOrderItem.PlanType.TRAIN) {
            this.requestStop("No TRAIN order");
            return;
        }

        BlockPos origin = villager.blockPosition();
        int placed = TrainBuilder.buildTrain(world, origin);
        log.info("火车已搭建（放置 {} 个方块），原点 @ {}", placed, origin);
        this.requestStop(placed > 0 ? "Train built" : "Train build skipped (already present?)");
    }

    @Override
    public void tickBehavior(int delta, @Nonnull Level world, @Nonnull BaseVillager villager) {
        this.requestStop("done");
    }

    @Override
    public void doStop(@Nonnull Level world, @Nonnull BaseVillager villager) {
        villager.getNavigation().stop();
        villager.getSettlementsInventory().findFirst(stack -> BuildOrderItem.isOrder(stack))
                .ifPresent(order -> villager.getSettlementsInventory().consumeOrBypassed(order.getItem(), 1));
    }
}
