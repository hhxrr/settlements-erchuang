package dev.breezes.settlements.application.ai.behavior.usecases.villager.build;

import dev.breezes.settlements.application.ai.behavior.runtime.AbstractBehavior;
import dev.breezes.settlements.application.ai.behavior.runtime.BehaviorSupport;
import dev.breezes.settlements.compat.create.CreateCompat;
import dev.breezes.settlements.domain.time.ClockTicks;
import dev.breezes.settlements.infrastructure.minecraft.entities.villager.BaseVillager;
import lombok.CustomLog;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.Property;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.Optional;

/**
 * 运转工厂行为（工厂工人日常例程，<b>无需订单</b>）。
 * <p>
 * 在村庄工厂内巡视：定位最近的机械动力机械方块，走过去「值守」，并尝试将其运行中状态置为开启
 * （若方块有 running/active/lit 之类的布尔属性）。机械动力机械大多在有动力时自动加工，
 * 因此本行为主要保证设备处于「已激活 / 已供料」状态，并作为可扩展的「工厂操作」钩子。
 * <p>
 * 未安装机械动力时立即降级停止。具体品类加工联动请在游戏内按需扩展。
 */
@CustomLog(topic = "behavior")
public class OperateFactoryBehavior extends AbstractBehavior<BaseVillager> {

    private static final int SCAN_RADIUS = 24;
    private static final String CREATE_NAMESPACE = "create";

    @Nullable
    private BlockPos target;
    private boolean done = false;

    public OperateFactoryBehavior(@Nonnull BehaviorSupport support) {
        super(log, ClockTicks.seconds(3).asTickable(), ClockTicks.seconds(25).asTickable());
    }

    @Override
    public void doStart(@Nonnull Level world, @Nonnull BaseVillager villager) {
        if (!CreateCompat.isLoaded()) {
            this.requestStop("Create not loaded");
            return;
        }
        this.target = findNearestCreateMachine(world, villager.blockPosition()).orElse(null);
        this.done = false;
        if (this.target == null) {
            this.requestStop("No Create machine nearby");
        }
    }

    @Override
    public void tickBehavior(int delta, @Nonnull Level world, @Nonnull BaseVillager villager) {
        if (this.target == null || this.done) {
            this.requestStop("done");
            return;
        }
        double dist = Math.sqrt(villager.distanceToSqr(
                this.target.getX() + 0.5, this.target.getY() + 0.5, this.target.getZ() + 0.5));
        if (dist > 2.5) {
            villager.getNavigation().moveTo(this.target.getX() + 0.5, this.target.getY(), this.target.getZ() + 0.5, 1.0);
            return;
        }
        // 到达设备旁：尝试把「运行中」布尔属性置为 true（如方块支持）。
        BlockState state = world.getBlockState(this.target);
        BlockState activated = tryActivate(state);
        if (activated != state) {
            world.setBlock(this.target, activated, 3);
        }
        this.done = true;
        this.requestStop("Machine supervised" + (activated != state ? " & activated" : ""));
    }

    @Override
    public void doStop(@Nonnull Level world, @Nonnull BaseVillager villager) {
        villager.getNavigation().stop();
        this.target = null;
    }

    /** 找到半径内最近的机械动力方块。 */
    private Optional<BlockPos> findNearestCreateMachine(@Nonnull Level world, BlockPos origin) {
        int r = SCAN_RADIUS;
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                for (int dy = -2; dy <= 4; dy++) {
                    BlockPos p = origin.offset(dx, dy, dz);
                    Block block = world.getBlockState(p).getBlock();
                    ResourceLocation key = BuiltInRegistries.BLOCK.getKey(block);
                    if (CREATE_NAMESPACE.equals(key.getNamespace())) {
                        return Optional.of(p);
                    }
                }
            }
        }
        return Optional.empty();
    }

    /** 若方块带 running/active/lit 等布尔属性，将其置 true。 */
    private BlockState tryActivate(BlockState state) {
        for (Property<?> prop : state.getProperties()) {
            if (prop instanceof BooleanProperty bool && isRunningName(prop.getName())) {
                return state.setValue(bool, true);
            }
        }
        return state;
    }

    private boolean isRunningName(String name) {
        return name.contains("running") || name.contains("active") || name.contains("lit")
                || name.contains("powered") || name.contains("enabled");
    }
}
