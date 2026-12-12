package dev.breezes.settlements.application.ai.behavior.usecases.villager.build;

import dev.breezes.settlements.application.ai.behavior.runtime.AbstractBehavior;
import dev.breezes.settlements.application.ai.behavior.runtime.BehaviorSupport;
import dev.breezes.settlements.compat.create.CreativeCrateSupplier;
import dev.breezes.settlements.compat.create.build.BuildPlan;
import dev.breezes.settlements.compat.create.build.BuildingSiteFinder;
import dev.breezes.settlements.compat.create.build.FactoryPlan;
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
 * 建造机械动力工厂行为（工厂工人核心能力）。
 * <p>
 * 消费 FACTORY 订单：自动寻空地 → 按 {@link FactoryPlan} 逐格放置（有创造板条箱无限供料）→ 建成可运转工厂。
 * 与 {@link BuildHouseBehavior} 同构，区别在于蓝图与选址范围（工厂占地更大）。
 */
@CustomLog(topic = "behavior")
public class BuildFactoryBehavior extends AbstractBehavior<BaseVillager> {

    private static final double REACH = 3.5;
    private static final int SEARCH_RADIUS = 40;
    private static final int CRATE_RADIUS = 24;

    private BlockPos siteOrigin;
    private BuildPlan plan;
    private int nextIndex = 0;
    private int placedCount = 0;

    public BuildFactoryBehavior(@Nonnull BehaviorSupport support) {
        super(log, ClockTicks.seconds(2).asTickable(), ClockTicks.seconds(30).asTickable());
    }

    @Override
    public void doStart(@Nonnull Level world, @Nonnull BaseVillager villager) {
        Optional<ItemStack> order = villager.getSettlementsInventory()
                .findFirst(stack -> BuildOrderItem.isOrder(stack));
        if (order.isEmpty() || BuildOrderItem.getPlanType(order.get()) != BuildOrderItem.PlanType.FACTORY) {
            this.requestStop("No FACTORY order");
            return;
        }
        this.nextIndex = 0;
        this.placedCount = 0;

        this.plan = FactoryPlan.create();
        Optional<BlockPos> site = BuildingSiteFinder.find(world, villager.blockPosition(),
                SEARCH_RADIUS, FactoryPlan.FOOTPRINT, FactoryPlan.HEIGHT);
        if (site.isEmpty()) {
            this.requestStop("No suitable build site for factory");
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
            this.requestStop("Factory built (placed " + this.placedCount + ")");
            return;
        }

        BuildPlan.PlaceEntry entry = this.plan.entries().get(this.nextIndex);
        BlockPos target = this.siteOrigin.offset(entry.offset());

        BlockState current = world.getBlockState(target);
        if (entry.state() != null && current.equals(entry.state())) {
            this.nextIndex++;
            return;
        }
        if (entry.state() == null) {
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
