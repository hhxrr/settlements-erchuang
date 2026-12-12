package dev.breezes.settlements.application.ai.behavior.usecases.villager.build;

import dev.breezes.settlements.application.ai.behavior.runtime.AbstractBehavior;
import dev.breezes.settlements.application.ai.behavior.runtime.BehaviorSupport;
import dev.breezes.settlements.application.ai.modeldialogue.service.BuildOrderQueue;
import dev.breezes.settlements.compat.create.CreativeCrateSupplier;
import dev.breezes.settlements.compat.create.build.BuildPlan;
import dev.breezes.settlements.domain.time.ClockTicks;
import dev.breezes.settlements.infrastructure.minecraft.entities.villager.BaseVillager;
import lombok.CustomLog;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nonnull;
import java.util.Optional;

/**
 * 按「模型对话建造」蓝图逐格施工的行为（建筑师 / 机械师核心能力之一）。
 * <p>
 * 启动后从 {@link BuildOrderQueue} 认领一份待建蓝图，自动选址原点，然后像
 * {@link BuildHouseBehavior} 那样每 tick 推进一格：走向目标 → 取料（附近有创造板条箱则无限供料，
 * 否则消耗背包方块）→ 落地方块。盖完或失败都把任务出队。
 */
@CustomLog(topic = "behavior")
public class BuildFromBlueprintBehavior extends AbstractBehavior<BaseVillager> {

    private static final double REACH = 3.5;
    private static final int CRATE_RADIUS = 10;

    private final BuildOrderQueue queue;
    private BuildOrderQueue.PendingJob job;
    private int nextIndex = 0;
    private int placedCount = 0;

    public BuildFromBlueprintBehavior(@Nonnull BehaviorSupport support, @Nonnull BuildOrderQueue queue) {
        super(log, ClockTicks.seconds(2).asTickable(), ClockTicks.seconds(20).asTickable());
        this.queue = queue;
    }

    @Override
    public void doStart(@Nonnull Level world, @Nonnull BaseVillager villager) {
        Optional<BuildOrderQueue.PendingJob> claimed = this.queue.claimNext(villager);
        if (claimed.isEmpty()) {
            this.requestStop("No blueprint job queued");
            return;
        }
        this.job = claimed.get();
        this.nextIndex = 0;
        this.placedCount = 0;
    }

    @Override
    public void tickBehavior(int delta, @Nonnull Level world, @Nonnull BaseVillager villager) {
        if (this.job == null) {
            this.requestStop("No job");
            return;
        }
        BuildPlan plan = this.job.plan;
        if (this.nextIndex >= plan.size()) {
            this.requestStop("Blueprint build complete (placed " + this.placedCount + ")");
            return;
        }

        BuildPlan.PlaceEntry entry = plan.entries().get(this.nextIndex);
        BlockPos target = this.job.origin.offset(entry.offset());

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

        boolean ok = this.supply(world, villager, entry.state());
        if (ok) {
            world.setBlock(target, entry.state(), 3);
            this.placedCount++;
        }
        this.nextIndex++;
    }

    @Override
    public void doStop(@Nonnull Level world, @Nonnull BaseVillager villager) {
        villager.getNavigation().stop();
        if (this.job != null) {
            this.queue.complete(this.job.jobId);
        }
        this.job = null;
        this.nextIndex = 0;
        this.placedCount = 0;
    }

    private boolean supply(@Nonnull Level world, @Nonnull BaseVillager villager, @Nonnull BlockState desired) {
        if (this.job != null && CreativeCrateSupplier.hasCrateNear(world, this.job.origin, CRATE_RADIUS)) {
            return true;
        }
        return villager.getSettlementsInventory().consumeOrBypassed(desired.getBlock().asItem(), 1);
    }
}
