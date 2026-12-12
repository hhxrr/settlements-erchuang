package dev.breezes.settlements.application.ai.behavior.usecases.villager.build;

import dev.breezes.settlements.application.ai.behavior.runtime.AbstractBehavior;
import dev.breezes.settlements.application.ai.behavior.runtime.BehaviorSupport;
import dev.breezes.settlements.compat.create.build.TerrainRepairer;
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
 * 地形修补行为（机械师能力）：消费 TERRAIN 订单 → 在村民周围整平地形、填平坑洞、清理悬空残骸。
 * <p>
 * 建造/修铁路/建站之后调用，可顺手把现场收拾干净。详见 {@link TerrainRepairer}。
 */
@CustomLog(topic = "behavior")
public class RepairTerrainBehavior extends AbstractBehavior<BaseVillager> {

    private static final int REPAIR_RADIUS = 8;

    public RepairTerrainBehavior(@Nonnull BehaviorSupport support) {
        super(log, ClockTicks.seconds(2).asTickable(), ClockTicks.seconds(30).asTickable());
    }

    @Override
    public void doStart(@Nonnull Level world, @Nonnull BaseVillager villager) {
        Optional<ItemStack> order = villager.getSettlementsInventory()
                .findFirst(stack -> BuildOrderItem.isOrder(stack));
        if (order.isEmpty() || BuildOrderItem.getPlanType(order.get()) != BuildOrderItem.PlanType.TERRAIN) {
            this.requestStop("No TERRAIN order");
            return;
        }

        BlockPos center = villager.blockPosition();
        int changed = TerrainRepairer.repairArea(world, center, REPAIR_RADIUS);
        log.info("地形修补完成（修改 {} 个方块），中心 @ {}", changed, center);
        this.requestStop(changed > 0 ? "Terrain repaired" : "Terrain already flat");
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
