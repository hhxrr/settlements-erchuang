package dev.breezes.settlements.application.ai.behavior.usecases.villager.build;

import dev.breezes.settlements.application.ai.behavior.runtime.AbstractBehavior;
import dev.breezes.settlements.application.ai.behavior.runtime.BehaviorSupport;
import dev.breezes.settlements.compat.create.CreateCompat;
import dev.breezes.settlements.compat.create.CreateMachineBuilder;
import dev.breezes.settlements.compat.create.build.BuildingSiteFinder;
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
 * 建造机械动力机械行为（机械师 / 工厂工人的核心能力）。
 * <p>
 * 消费一张 MACHINE 类型的「建房订单」，在附近空地调用 {@link CreateMachineBuilder} 放置
 * 一套机械动力设备。机械动力未安装时优雅降级（放下原版方块占位）。
 * <p>
 * 扩展点：当前放置「迷你动力站」（水车 + 安山岩外壳）。要增加更多机械（传送带、压力机、
 * 搅拌机产线），在 {@link CreateMachineBuilder} 中追加对应方法并在此调用即可。
 */
@CustomLog(topic = "behavior")
public class ConstructMachineBehavior extends AbstractBehavior<BaseVillager> {

    private static final int SEARCH_RADIUS = 24;

    public ConstructMachineBehavior(@Nonnull BehaviorSupport support) {
        super(log, ClockTicks.seconds(2).asTickable(), ClockTicks.seconds(20).asTickable());
    }

    @Override
    public void doStart(@Nonnull Level world, @Nonnull BaseVillager villager) {
        Optional<ItemStack> order = villager.getSettlementsInventory()
                .findFirst(stack -> BuildOrderItem.isOrder(stack));
        if (order.isEmpty() || BuildOrderItem.getPlanType(order.get()) != BuildOrderItem.PlanType.MACHINE) {
            this.requestStop("No MACHINE order");
            return;
        }

        Optional<BlockPos> site = BuildingSiteFinder.find(world, villager.blockPosition(),
                SEARCH_RADIUS, 3, 4);
        BlockPos origin = site.orElse(villager.blockPosition().above()).above();

        if (CreateCompat.isLoaded()) {
            boolean ok = CreateMachineBuilder.buildMiniPowerStation(world, origin);
            this.requestStop(ok ? "Machine constructed" : "Machine construction partially failed");
        } else {
            world.setBlock(origin, net.minecraft.world.level.block.Blocks.STONE.defaultBlockState(), 3);
            this.requestStop("Create not loaded; placed placeholder");
        }
    }

    @Override
    public void tickBehavior(int delta, @Nonnull Level world, @Nonnull BaseVillager villager) {
        // 全部工作在 doStart 内同步完成（放置类），此处立即结束。
        this.requestStop("done");
    }

    @Override
    public void doStop(@Nonnull Level world, @Nonnull BaseVillager villager) {
        villager.getNavigation().stop();
        villager.getSettlementsInventory().findFirst(stack -> BuildOrderItem.isOrder(stack))
                .ifPresent(order -> villager.getSettlementsInventory().consumeOrBypassed(order.getItem(), 1));
    }
}
