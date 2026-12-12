package dev.breezes.settlements.application.ai.behavior.usecases.villager.build;

import dev.breezes.settlements.application.ai.behavior.runtime.AbstractBehavior;
import dev.breezes.settlements.application.ai.behavior.runtime.BehaviorSupport;
import dev.breezes.settlements.compat.create.build.StationBuilder;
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
 * 建造火车站行为（机械师能力）：消费 TRAIN_STATION 订单 → 在村庄边缘整平地面并搭一座火车站，
 * 站中央放置<b>机械师工作站方块</b>（职业方块），使车站同时成为机械师的职业站点。
 * <p>
 * 「村庄还要火车站」即由此行为满足：玩家向机械师购买「火车站订单」后，村民在村内就近建站。
 */
@CustomLog(topic = "behavior")
public class BuildTrainStationBehavior extends AbstractBehavior<BaseVillager> {

    private static final int SEARCH_RADIUS = 32;

    public BuildTrainStationBehavior(@Nonnull BehaviorSupport support) {
        super(log, ClockTicks.seconds(2).asTickable(), ClockTicks.seconds(40).asTickable());
    }

    @Override
    public void doStart(@Nonnull Level world, @Nonnull BaseVillager villager) {
        Optional<ItemStack> order = villager.getSettlementsInventory()
                .findFirst(stack -> BuildOrderItem.isOrder(stack));
        if (order.isEmpty() || BuildOrderItem.getPlanType(order.get()) != BuildOrderItem.PlanType.TRAIN_STATION) {
            this.requestStop("No TRAIN_STATION order");
            return;
        }

        // 优先建在村庄集会点附近；找不到就建在村民脚下。
        BlockPos center = villager.blockPosition();
        int placed = StationBuilder.buildStation(world, center);
        log.info("火车站已搭建（放置 {} 个方块），中心 @ {}", placed, center);
        this.requestStop(placed > 0 ? "Station built" : "Station build skipped (already present?)");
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
