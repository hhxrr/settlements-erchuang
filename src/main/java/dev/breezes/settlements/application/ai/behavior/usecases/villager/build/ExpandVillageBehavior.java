package dev.breezes.settlements.application.ai.behavior.usecases.villager.build;

import dev.breezes.settlements.application.ai.behavior.runtime.AbstractBehavior;
import dev.breezes.settlements.application.ai.behavior.runtime.BehaviorSupport;
import dev.breezes.settlements.compat.create.CreativeCrateSupplier;
import dev.breezes.settlements.compat.create.build.BuildPlan;
import dev.breezes.settlements.compat.create.build.BuildingSiteFinder;
import dev.breezes.settlements.compat.create.build.HandHousePlan;
import dev.breezes.settlements.domain.time.ClockTicks;
import dev.breezes.settlements.infrastructure.minecraft.entities.villager.BaseVillager;
import dev.breezes.settlements.infrastructure.minecraft.items.BuildOrderItem;
import lombok.CustomLog;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nonnull;
import java.util.Optional;

/**
 * 扩建村庄行为（建筑师能力）：在村庄边缘寻找更远的新空地，增建一座房屋。
 * <p>
 * 与 {@link BuildHouseBehavior} 同构，但搜索半径更大（向外扩张），且消费 VILLAGE_EXPAND 订单。
 * 玩家可在交易菜单多次购买「扩建订单」，每单扩建一座新房。
 */
@CustomLog(topic = "behavior")
public class ExpandVillageBehavior extends AbstractBehavior<BaseVillager> {

    private static final double REACH = 3.5;
    private static final int SEARCH_RADIUS = 64;
    private static final int CRATE_RADIUS = 32;

    private BlockPos siteOrigin;
    private BuildPlan plan;
    private int nextIndex = 0;
    private int placedCount = 0;

    public ExpandVillageBehavior(@Nonnull BehaviorSupport support) {
        super(log, ClockTicks.seconds(2).asTickable(), ClockTicks.seconds(30).asTickable());
    }

    @Override
    public void doStart(@Nonnull Level world, @Nonnull BaseVillager villager) {
        Optional<ItemStack> order = villager.getSettlementsInventory()
                .findFirst(stack -> BuildOrderItem.isOrder(stack));
        if (order.isEmpty() || BuildOrderItem.getPlanType(order.get()) != BuildOrderItem.PlanType.VILLAGE_EXPAND) {
            this.requestStop("No VILLAGE_EXPAND order");
            return;
        }
        this.nextIndex = 0;
        this.placedCount = 0;

        this.plan = HandHousePlan.create();
        Optional<BlockPos> site = BuildingSiteFinder.find(world, villager.blockPosition(),
                SEARCH_RADIUS, HandHousePlan.FOOTPRINT, HandHousePlan.HEIGHT);
        if (site.isEmpty()) {
            this.requestStop("No room to expand village");
            return;
        }
        this.siteOrigin = site.get();
    }

    @Override
    public void tickBehavior(int delta, @Nonnull Level world, @Nonnull BaseVillager villager) {
        if (this.plan == null) {
            this.requestStop("No plan");
            return;
        }
        if (this.nextIndex >= this.plan.size()) {
            this.requestStop("Village expanded (placed " + this.placedCount + ")");
            return;
        }

        BuildPlan.PlaceEntry entry = this.plan.entries().get(this.nextIndex);
        BlockPos target = this.siteOrigin.offset(entry.offset());

        BlockState current = world.getBlockState(target);
        if (current.equals(entry.state())) {
            this.nextIndex++;
            return;
        }

        double dist = Math.sqrt(villager.distanceToSqr(
                target.getX() + 0.5, target.getY() + 0.5, target.getZ() + 0.5));
        if (dist > REACH) {
            villager.getNavigation().moveTo(target.getX() + 0.5, target.getY(), target.getZ() + 0.5, 1.0);
            return;
        }

        if (this.supply(world, villager, entry.state())) {
            world.setBlock(target, entry.state(), 3);
            this.placedCount++;
        }
        this.nextIndex++;
    }

    @Override
    public void doStop(@Nonnull Level world, @Nonnull BaseVillager villager) {
        villager.getNavigation().stop();
        villager.getSettlementsInventory().findFirst(stack -> BuildOrderItem.isOrder(stack))
                .ifPresent(order -> villager.getSettlementsInventory().consumeOrBypassed(order.getItem(), 1));
        this.plan = null;
        this.siteOrigin = null;
        this.nextIndex = 0;
    }

    private boolean supply(@Nonnull Level world, @Nonnull BaseVillager villager, @Nonnull BlockState desired) {
        if (this.siteOrigin != null && CreativeCrateSupplier.hasCrateNear(world, this.siteOrigin, CRATE_RADIUS)) {
            return true;
        }
        return villager.getSettlementsInventory().consumeOrBypassed(desired.getBlock().asItem(), 1);
    }
}
