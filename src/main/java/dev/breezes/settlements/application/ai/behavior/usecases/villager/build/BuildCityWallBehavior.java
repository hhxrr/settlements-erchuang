package dev.breezes.settlements.application.ai.behavior.usecases.villager.build;

import dev.breezes.settlements.application.ai.behavior.runtime.AbstractBehavior;
import dev.breezes.settlements.application.ai.behavior.runtime.BehaviorSupport;
import dev.breezes.settlements.compat.create.build.BuildPlan;
import dev.breezes.settlements.compat.create.build.CreateWallBuilder;
import dev.breezes.settlements.domain.time.ClockTicks;
import dev.breezes.settlements.infrastructure.minecraft.entities.villager.BaseVillager;
import lombok.CustomLog;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nonnull;

/**
 * 建造机械动力城墙（机械师）：以村庄中心为基准，沿正方形周界逐格砌起带垛口与四角引擎角楼的城墙。
 * 材料优先机械动力 casing/铜饰/蒸汽引擎，未加载 Create 时退化为原版安山岩 + 铜块 + 红石块。
 */
@CustomLog(topic = "behavior")
public class BuildCityWallBehavior extends AbstractBehavior<BaseVillager> {

    private static final int HALF = 24;
    private static final int HEIGHT = 4;
    private static final double REACH = 3.5;

    private BuildPlan plan;
    private BlockPos origin;
    private int index = 0;

    public BuildCityWallBehavior(@Nonnull BehaviorSupport support) {
        super(log, ClockTicks.seconds(2).asTickable(), ClockTicks.minutes(30).asTickable());
    }

    @Override
    public void doStart(@Nonnull Level world, @Nonnull BaseVillager villager) {
        // 以村民所属家 / 当前位置为村庄中心
        BlockPos center = dev.breezes.settlements.application.ai.behavior.usecases.villager.domestic.DomesticUtil
                .homeOf(villager).map(g -> g.pos()).orElse(villager.blockPosition());
        this.origin = center;
        this.plan = CreateWallBuilder.build(world, center, HALF, HEIGHT);
        this.index = 0;
        if (this.plan.size() == 0) {
            this.requestStop("Empty wall plan");
        }
    }

    @Override
    public void tickBehavior(int delta, @Nonnull Level world, @Nonnull BaseVillager villager) {
        if (this.index >= this.plan.size()) {
            this.requestStop("Wall complete");
            return;
        }
        BuildPlan.PlaceEntry entry = this.plan.entries().get(this.index);
        BlockPos target = entry.toWorld(this.origin);

        double dist = Math.sqrt(villager.distanceToSqr(
                target.getX() + 0.5, target.getY() + 0.5, target.getZ() + 0.5));
        if (dist > REACH) {
            villager.getNavigation().moveTo(target.getX() + 0.5, target.getY(), target.getZ() + 0.5, 1.0);
            return;
        }

        BlockState state = entry.state();
        if (world.getBlockState(target).isAir() || world.getBlockState(target).getBlock() != state.getBlock()) {
            world.setBlock(target, state, 3);
        }
        this.index++;
    }

    @Override
    public void doStop(@Nonnull Level world, @Nonnull BaseVillager villager) {
        villager.getNavigation().stop();
    }
}
