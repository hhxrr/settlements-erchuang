package dev.breezes.settlements.application.ai.behavior.usecases.villager.build;

import dev.breezes.settlements.application.ai.behavior.runtime.AbstractBehavior;
import dev.breezes.settlements.application.ai.behavior.runtime.BehaviorSupport;
import dev.breezes.settlements.bootstrap.registry.attachments.AttachmentRegistry;
import dev.breezes.settlements.compat.create.build.BuildPlan;
import dev.breezes.settlements.compat.create.build.ShandongHousePlan;
import dev.breezes.settlements.domain.time.ClockTicks;
import dev.breezes.settlements.infrastructure.minecraft.entities.villager.BaseVillager;
import lombok.CustomLog;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nonnull;

/**
 * 村庄房屋改造（建筑师）：把一座现有村屋重建成「山东农村风貌」——带小院子的砖瓦房 / 两层小楼，
 * 工作房则不设床。布局由村民的 {@code VILLAGER_HOUSE_STYLE} 附件决定（默认一层带院）。
 * <p>
 * 实现上：以家/当前位置为原点，清空其外壳体积后，按 {@link ShandongHousePlan} 逐格落地。
 * 这是「整治村民房子」的核心行为；后续可接入村庄生成流水线做整村统一翻新。
 */
@CustomLog(topic = "behavior")
public class RemodelHouseBehavior extends AbstractBehavior<BaseVillager> {

    private static final double REACH = 3.5;

    private BuildPlan plan;
    private BlockPos origin;
    private int index = 0;

    public RemodelHouseBehavior(@Nonnull BehaviorSupport support) {
        super(log, ClockTicks.seconds(2).asTickable(), ClockTicks.minutes(30).asTickable());
    }

    @Override
    public void doStart(@Nonnull Level world, @Nonnull BaseVillager villager) {
        BlockPos center = dev.breezes.settlements.application.ai.behavior.usecases.villager.domestic.DomesticUtil
                .homeOf(villager).map(g -> g.pos()).orElse(villager.blockPosition());
        // 布局：优先附件指定，否则一层带院
        ShandongHousePlan.Layout layout = ShandongHousePlan.Layout.COURTYARD;
        if (villager.hasData(AttachmentRegistry.VILLAGER_HOUSE_STYLE)) {
            int style = villager.getData(AttachmentRegistry.VILLAGER_HOUSE_STYLE);
            layout = switch (style) {
                case 1 -> ShandongHousePlan.Layout.TWO_STORY;
                case 2 -> ShandongHousePlan.Layout.WORKSHOP;
                default -> ShandongHousePlan.Layout.COURTYARD;
            };
        }
        this.origin = center;
        this.plan = ShandongHousePlan.of(layout);
        this.index = 0;
        if (this.plan.size() == 0) {
            this.requestStop("Empty remodel plan");
        }
    }

    @Override
    public void tickBehavior(int delta, @Nonnull Level world, @Nonnull BaseVillager villager) {
        if (this.index >= this.plan.size()) {
            this.requestStop("Remodel complete");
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
        if (world.getBlockState(target).getBlock() != state.getBlock()) {
            world.setBlock(target, state, 3);
        }
        this.index++;
    }

    @Override
    public void doStop(@Nonnull Level world, @Nonnull BaseVillager villager) {
        villager.getNavigation().stop();
    }
}
