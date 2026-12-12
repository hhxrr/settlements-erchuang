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
 * 建造房屋行为（建筑师核心能力）。
 * <p>
 * 流程：玩家在交易菜单用绿宝石购买「建房订单」→ 村民背包出现订单物品 → 本行为被调度启动 →
 * 自动寻找附近空地 → 按计划逐格放置方块（有创造板条箱时无限供料，否则消耗背包方块）→ 建造完成。
 * <p>
 * 为支持「每 tick 推进一格」的循环，本类直接继承 {@link AbstractBehavior} 而非
 * {@code VillagerStateMachineBehavior}：后者基于一次性 StagedStep，不适合任意长度的逐格循环。
 */
@CustomLog(topic = "behavior")
public class BuildHouseBehavior extends AbstractBehavior<BaseVillager> {

    /** 村民可放置方块的最大水平/垂直触及半径。 */
    private static final double REACH = 3.5;
    /** 选址搜索半径。 */
    private static final int SEARCH_RADIUS = 24;
    /** 判定附近是否有创造板条箱的搜索半径。 */
    private static final int CRATE_RADIUS = 10;

    private BlockPos siteOrigin;
    private BuildPlan plan;
    private BuildOrderItem.PlanType planType = BuildOrderItem.PlanType.HOUSE;
    private int nextIndex = 0;
    private int placedCount = 0;

    public BuildHouseBehavior(@Nonnull BehaviorSupport support) {
        super(log, ClockTicks.seconds(2).asTickable(), ClockTicks.seconds(20).asTickable());
        // 不设置 precondition：由 onBehaviorStart 检查是否有订单，没有则立即停止。
    }

    @Override
    public void doStart(@Nonnull Level world, @Nonnull BaseVillager villager) {
        Optional<ItemStack> order = villager.getSettlementsInventory()
                .findFirst(stack -> BuildOrderItem.isOrder(stack));
        if (order.isEmpty()) {
            this.requestStop("No build order in inventory");
            return;
        }

        this.planType = BuildOrderItem.getPlanType(order.get());
        this.nextIndex = 0;
        this.placedCount = 0;

        if (this.planType != BuildOrderItem.PlanType.HOUSE) {
            this.requestStop("BuildHouseBehavior only handles HOUSE orders");
            return;
        }

        // 房屋计划：生成本地房屋蓝图并选址。
        this.plan = HandHousePlan.create();
        Optional<BlockPos> site = BuildingSiteFinder.find(world, villager.blockPosition(),
                SEARCH_RADIUS, HandHousePlan.FOOTPRINT, HandHousePlan.HEIGHT);
        if (site.isEmpty()) {
            this.requestStop("No suitable build site found");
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
            this.requestStop("Build complete (placed " + this.placedCount + ")");
            return;
        }

        BuildPlan.PlaceEntry entry = this.plan.entries().get(this.nextIndex);
        BlockPos target = this.siteOrigin.offset(entry.offset());

        // 已经是目标方块，跳过以推进进度。
        BlockState current = world.getBlockState(target);
        if (current.equals(entry.state())) {
            this.nextIndex++;
            return;
        }

        // 距离过远：走向目标再放置。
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
        // 建造完成（无论成功/失败）后消费订单物品，避免重复触发。
        villager.getSettlementsInventory().findFirst(stack -> BuildOrderItem.isOrder(stack))
                .ifPresent(order -> villager.getSettlementsInventory().consumeOrBypassed(order.getItem(), 1));
        this.plan = null;
        this.siteOrigin = null;
        this.nextIndex = 0;
    }

    /** 方块供料：优先用附近创造板条箱（无限），否则消耗背包方块。 */
    private boolean supply(@Nonnull Level world, @Nonnull BaseVillager villager, @Nonnull BlockState desired) {
        if (this.siteOrigin != null && CreativeCrateSupplier.hasCrateNear(world, this.siteOrigin, CRATE_RADIUS)) {
            return true;
        }
        return villager.getSettlementsInventory().consumeOrBypassed(desired.getBlock().asItem(), 1);
    }
}
