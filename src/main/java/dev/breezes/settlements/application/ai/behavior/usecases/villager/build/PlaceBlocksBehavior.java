package dev.breezes.settlements.application.ai.behavior.usecases.villager.build;

import dev.breezes.settlements.application.ai.behavior.runtime.AbstractBehavior;
import dev.breezes.settlements.application.ai.behavior.runtime.BehaviorSupport;
import dev.breezes.settlements.compat.create.CreativeCrateSupplier;
import dev.breezes.settlements.domain.time.ClockTicks;
import dev.breezes.settlements.infrastructure.minecraft.entities.villager.BaseVillager;
import lombok.CustomLog;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nonnull;
import java.util.Optional;

/**
 * 通用放置方块行为（建筑师/机械师的通用能力：铺地基、搭简易结构）。
 * <p>
 * 启动后在村民脚下铺设一块 5×5 的方块平台（取自身背包里的方块；若附近有创造板条箱则无限供料）。
 * 用于「可以放置方块」的需求，可作为手搓建筑的前置步骤。
 */
@CustomLog(topic = "behavior")
public class PlaceBlocksBehavior extends AbstractBehavior<BaseVillager> {

    private static final int FOOTPRINT = 5;
    private static final double REACH = 3.5;

    private BlockPos origin;
    private int dx, dz;
    private BlockState toPlace;

    public PlaceBlocksBehavior(@Nonnull BehaviorSupport support) {
        super(log, ClockTicks.seconds(2).asTickable(), ClockTicks.seconds(15).asTickable());
    }

    @Override
    public void doStart(@Nonnull Level world, @Nonnull BaseVillager villager) {
        this.origin = villager.blockPosition().below(); // 平台铺在脚下地面
        this.dx = -FOOTPRINT / 2;
        this.dz = -FOOTPRINT / 2;

        // 优先用背包里的第一个方块物品，否则用创造板条箱供料时退化为圆石。
        Optional<ItemStack> blockItem = villager.getSettlementsInventory()
                .findFirst(stack -> stack.getItem() instanceof net.minecraft.world.item.BlockItem);
        if (blockItem.isPresent()) {
            this.toPlace = ((net.minecraft.world.item.BlockItem) blockItem.get().getItem()).getBlock().defaultBlockState();
        } else if (CreativeCrateSupplier.hasCrateNear(world, villager.blockPosition(), 10)) {
            this.toPlace = Blocks.COBBLESTONE.defaultBlockState();
        } else {
            this.toPlace = Blocks.DIRT.defaultBlockState();
        }
    }

    @Override
    public void tickBehavior(int delta, @Nonnull Level world, @Nonnull BaseVillager villager) {
        if (this.dz > FOOTPRINT / 2) {
            this.requestStop("Platform placed");
            return;
        }
        BlockPos target = this.origin.offset(this.dx, 1, this.dz);

        double dist = Math.sqrt(villager.distanceToSqr(
                target.getX() + 0.5, target.getY() + 0.5, target.getZ() + 0.5));
        if (dist > REACH) {
            villager.getNavigation().moveTo(target.getX() + 0.5, target.getY(), target.getZ() + 0.5, 1.0);
            return;
        }

        if (world.getBlockState(target).isAir() || world.getBlockState(target).getBlock() == Blocks.DIRT) {
            boolean ok = this.supply(world, villager);
            if (ok) {
                world.setBlock(target, this.toPlace, 3);
            }
        }

        this.dx++;
        if (this.dx > FOOTPRINT / 2) {
            this.dx = -FOOTPRINT / 2;
            this.dz++;
        }
    }

    @Override
    public void doStop(@Nonnull Level world, @Nonnull BaseVillager villager) {
        villager.getNavigation().stop();
    }

    private boolean supply(@Nonnull Level world, @Nonnull BaseVillager villager) {
        if (CreativeCrateSupplier.hasCrateNear(world, villager.blockPosition(), 10)) {
            return true;
        }
        return villager.getSettlementsInventory().consumeOrBypassed(this.toPlace.getBlock().asItem(), 1);
    }
}
