package dev.breezes.settlements.application.ai.behavior.usecases.villager.build;

import dev.breezes.settlements.application.ai.behavior.runtime.AbstractBehavior;
import dev.breezes.settlements.application.ai.behavior.runtime.BehaviorSupport;
import dev.breezes.settlements.compat.create.build.RailwayBuilder;
import dev.breezes.settlements.domain.time.ClockTicks;
import dev.breezes.settlements.infrastructure.minecraft.entities.villager.BaseVillager;
import dev.breezes.settlements.infrastructure.minecraft.items.BuildOrderItem;
import dev.breezes.settlements.village.VillageLocator;
import lombok.CustomLog;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

import javax.annotation.Nonnull;
import java.util.Optional;

/**
 * 修建铁路行为（建筑师能力）：消费 RAILWAY 订单 → 定位最近的非废弃村庄 → 用机械动力铁轨连过去。
 * <p>
 * 不需要火车；铁轨仅作为两村之间的交通/物流通道。若找不到目标村庄（未加载/都是废弃村），
 * 则优雅停止并在日志提示。
 */
@CustomLog(topic = "behavior")
public class BuildRailwayBehavior extends AbstractBehavior<BaseVillager> {

    private BlockPos target;

    public BuildRailwayBehavior(@Nonnull BehaviorSupport support) {
        super(log, ClockTicks.seconds(2).asTickable(), ClockTicks.seconds(40).asTickable());
    }

    @Override
    public void doStart(@Nonnull Level world, @Nonnull BaseVillager villager) {
        Optional<ItemStack> order = villager.getSettlementsInventory()
                .findFirst(stack -> BuildOrderItem.isOrder(stack));
        if (order.isEmpty() || BuildOrderItem.getPlanType(order.get()) != BuildOrderItem.PlanType.RAILWAY) {
            this.requestStop("No RAILWAY order");
            return;
        }

        BlockPos origin = villager.blockPosition();
        Optional<BlockPos> next = VillageLocator.findNearestNonAbandoned(world, origin);
        if (next.isEmpty()) {
            log.warn("未找到可连接的非废弃村庄，铁路建造取消");
            this.requestStop("No target village found");
            return;
        }
        this.target = next.get();
        int placed = RailwayBuilder.buildTrack(world, origin, this.target);
        log.info("铁路已铺设 {} 段，目标村庄 @ {}", placed, this.target);
        this.requestStop(placed > 0 ? "Railway built" : "Railway built (0 segments, already connected?)");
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
        this.target = null;
    }
}
