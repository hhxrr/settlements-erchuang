package dev.breezes.settlements.application.ai.behavior.usecases.villager.build;

import dev.breezes.settlements.application.ai.behavior.runtime.AbstractBehavior;
import dev.breezes.settlements.application.ai.behavior.runtime.BehaviorSupport;
import dev.breezes.settlements.domain.time.ClockTicks;
import dev.breezes.settlements.infrastructure.minecraft.entities.villager.BaseVillager;
import lombok.CustomLog;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

import javax.annotation.Nonnull;

/**
 * 破坏方块行为（建筑师/机械师的通用能力：清场、拆旧）。
 * <p>
 * 启动后在村民脚下 5×5 占地、高度 3 的区域内逐格清除方块（空气/基岩跳过）。
 * 用于「可以破坏方块」的需求，也作为拆除旧建筑的基础能力。
 */
@CustomLog(topic = "behavior")
public class BreakBlocksBehavior extends AbstractBehavior<BaseVillager> {

    private static final int FOOTPRINT = 5;
    private static final int HEIGHT = 3;
    private static final double REACH = 3.5;

    private BlockPos origin;
    private int dx, dy, dz;

    public BreakBlocksBehavior(@Nonnull BehaviorSupport support) {
        super(log, ClockTicks.seconds(2).asTickable(), ClockTicks.seconds(15).asTickable());
    }

    @Override
    public void doStart(@Nonnull Level world, @Nonnull BaseVillager villager) {
        this.origin = villager.blockPosition();
        this.dx = -FOOTPRINT / 2;
        this.dy = 1;
        this.dz = -FOOTPRINT / 2;
    }

    @Override
    public void tickBehavior(int delta, @Nonnull Level world, @Nonnull BaseVillager villager) {
        if (this.dy > HEIGHT) {
            this.requestStop("Demolition complete");
            return;
        }
        BlockPos target = this.origin.offset(this.dx, this.dy, this.dz);

        double dist = Math.sqrt(villager.distanceToSqr(
                target.getX() + 0.5, target.getY() + 0.5, target.getZ() + 0.5));
        if (dist > REACH) {
            villager.getNavigation().moveTo(target.getX() + 0.5, target.getY(), target.getZ() + 0.5, 1.0);
            return;
        }

        Block block = world.getBlockState(target).getBlock();
        if (block != Blocks.AIR && block != Blocks.BEDROCK && block != Blocks.WATER && block != Blocks.LAVA) {
            world.setBlock(target, Blocks.AIR.defaultBlockState(), 3);
        }

        // 三维游标推进
        this.dx++;
        if (this.dx > FOOTPRINT / 2) {
            this.dx = -FOOTPRINT / 2;
            this.dz++;
            if (this.dz > FOOTPRINT / 2) {
                this.dz = -FOOTPRINT / 2;
                this.dy++;
            }
        }
    }

    @Override
    public void doStop(@Nonnull Level world, @Nonnull BaseVillager villager) {
        villager.getNavigation().stop();
    }
}
