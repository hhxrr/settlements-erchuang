package dev.breezes.settlements.application.ai.behavior.usecases.villager.build;

import dev.breezes.settlements.application.ai.behavior.runtime.AbstractBehavior;
import dev.breezes.settlements.application.ai.behavior.runtime.BehaviorSupport;
import dev.breezes.settlements.compat.aeronautics.AeronauticsCompat;
import dev.breezes.settlements.compat.create.CreateCompat;
import dev.breezes.settlements.compat.create.build.BuildingSiteFinder;
import dev.breezes.settlements.domain.time.ClockTicks;
import dev.breezes.settlements.infrastructure.minecraft.entities.villager.BaseVillager;
import dev.breezes.settlements.infrastructure.minecraft.items.BuildOrderItem;
import lombok.CustomLog;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.Optional;

/**
 * 搭建机械动力飞艇 / 船行为（建筑师能力，<b>仅当航空学已安装时生效</b>）。
 * <p>
 * 流程：消费 AIRCRAFT 订单 → 选址 → 铺一层飞艇外壳（航空学画布/帆布，缺失时回退原版木板）+
 * 中央动力源（机械动力熔炉引擎）→ 用<b>强力胶</b>把整段区块浇固 → <b>物理化</b>为可操控的飞船实体。
 * <p>
 * 若航空学未安装：本行为在 {@code doStart} 立即停止，不影响其他功能（优雅降级）。
 */
@CustomLog(topic = "behavior")
public class BuildAircraftBehavior extends AbstractBehavior<BaseVillager> {

    private static final int SIZE = 5;
    private static final int SEARCH_RADIUS = 48;

    @Nullable
    private BlockPos origin;
    private int phase = 0; // 0=铺板 1=动力 2=胶合 3=物理化
    private int ix = -SIZE / 2, iz = -SIZE / 2;

    public BuildAircraftBehavior(@Nonnull BehaviorSupport support) {
        super(log, ClockTicks.seconds(2).asTickable(), ClockTicks.seconds(30).asTickable());
    }

    @Override
    public void doStart(@Nonnull Level world, @Nonnull BaseVillager villager) {
        Optional<ItemStack> order = villager.getSettlementsInventory()
                .findFirst(stack -> BuildOrderItem.isOrder(stack));
        if (order.isEmpty() || BuildOrderItem.getPlanType(order.get()) != BuildOrderItem.PlanType.AIRCRAFT) {
            this.requestStop("No AIRCRAFT order");
            return;
        }
        if (!AeronauticsCompat.isLoaded()) {
            log.warn("{}", AeronauticsCompat.unsupportedMessage().getString());
            this.requestStop("Aeronautics not installed");
            return;
        }
        Optional<BlockPos> site = BuildingSiteFinder.find(world, villager.blockPosition(),
                SEARCH_RADIUS, SIZE, 3);
        this.origin = site.orElse(villager.blockPosition().above(2));
        this.phase = 0;
        this.ix = -SIZE / 2;
        this.iz = -SIZE / 2;
    }

    @Override
    public void tickBehavior(int delta, @Nonnull Level world, @Nonnull BaseVillager villager) {
        if (this.origin == null) {
            this.requestStop("No site");
            return;
        }
        // 阶段 0/1：逐格铺设飞艇平台与中央动力源。
        if (this.phase <= 1) {
            if (!this.layDeck(world)) {
                this.phase = 2;
            }
            return;
        }
        // 阶段 2：强力胶浇固整段区块。
        if (this.phase == 2) {
            BlockPos from = this.origin.offset(-SIZE / 2, 0, -SIZE / 2);
            BlockPos to = this.origin.offset(SIZE / 2, 2, SIZE / 2);
            AeronauticsCompat.applySuperGlue(world, from, to);
            this.phase = 3;
            return;
        }
        // 阶段 3：物理化（生成可飞行实体）。
        if (this.phase == 3) {
            BlockPos from = this.origin.offset(-SIZE / 2, 0, -SIZE / 2);
            BlockPos to = this.origin.offset(SIZE / 2, 2, SIZE / 2);
            AeronauticsCompat.physicalize(world, from, to);
            this.phase = 4;
            this.requestStop("Aircraft assembled (super-glued + physicalized)");
        }
    }

    /** 逐格铺设一层甲板；铺完返回 false。 */
    private boolean layDeck(@Nonnull Level world) {
        if (this.origin == null) {
            return false;
        }
        BlockState shell = AeronauticsCompat.aircraftShell(Blocks.OAK_PLANKS.defaultBlockState());
        BlockState power = CreateCompat.isLoaded()
                ? net.minecraft.world.level.block.Blocks.AIR.defaultBlockState() // 占位，动力由下方分支放置
                : Blocks.OAK_PLANKS.defaultBlockState();
        // 中央放机械动力熔炉引擎（若可用），其余铺外壳。
        int cx = this.origin.getX(), cz = this.origin.getZ(), cy = this.origin.getY();
        BlockPos p = new BlockPos(cx + this.ix, cy, cz + this.iz);
        if (this.ix == 0 && this.iz == 0 && this.phase == 0) {
            // 动力源：优先机械动力熔炉引擎
            if (CreateCompat.isLoaded()) {
                try {
                    world.setBlock(p, com.simibubi.create.AllBlocks.STEAM_ENGINE.get().defaultBlockState(), 3);
                } catch (Throwable t) {
                    world.setBlock(p, Blocks.FURNACE.defaultBlockState(), 3);
                }
            } else {
                world.setBlock(p, Blocks.FURNACE.defaultBlockState(), 3);
            }
        } else {
            world.setBlock(p, shell, 3);
        }
        // 推进游标
        this.ix++;
        if (this.ix > SIZE / 2) {
            this.ix = -SIZE / 2;
            this.iz++;
            if (this.iz > SIZE / 2) {
                this.phase = (this.phase == 0) ? 1 : 2;
                return false; // 甲板铺完
            }
        }
        return true;
    }

    @Override
    public void doStop(@Nonnull Level world, @Nonnull BaseVillager villager) {
        villager.getNavigation().stop();
        villager.getSettlementsInventory().findFirst(stack -> BuildOrderItem.isOrder(stack))
                .ifPresent(order -> villager.getSettlementsInventory().consumeOrBypassed(order.getItem(), 1));
        this.origin = null;
    }
}
