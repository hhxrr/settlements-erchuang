package dev.breezes.settlements.application.ai.behavior.usecases.villager.build;

import dev.breezes.settlements.application.ai.behavior.runtime.AbstractBehavior;
import dev.breezes.settlements.application.ai.behavior.runtime.BehaviorSupport;
import dev.breezes.settlements.application.settlement.scaling.SettlementScalingService;
import dev.breezes.settlements.bootstrap.registry.attachments.AttachmentRegistry;
import dev.breezes.settlements.domain.settlement.model.Settlement;
import dev.breezes.settlements.application.settlement.membership.SettlementMembership;
import dev.breezes.settlements.domain.settlement.model.SettlementTier;
import dev.breezes.settlements.domain.time.ClockTicks;
import dev.breezes.settlements.infrastructure.minecraft.entities.villager.BaseVillager;
import dev.breezes.settlements.application.settlement.persistence.SettlementStore;
import lombok.CustomLog;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;

import javax.annotation.Nonnull;
import java.util.Optional;
import java.util.UUID;

/**
 * 建造地铁行为（机械师，仅城市）：在城市地下挖出隧道并铺设充能铁轨，构成地铁雏形。
 * <p>
 * 触发条件由 {@link SettlementScalingService} 把关：仅当聚落已是 {@link SettlementTier#CITY} 且尚未铺设地铁时执行，
 * 执行一次后标记完成。隧道在地面以下数格处，沿一条直道铺设（每若干格一节充能铁轨 + 其下红石块供能）。
 */
@CustomLog(topic = "behavior")
public class BuildSubwayBehavior extends AbstractBehavior<BaseVillager> {

    private static final int LENGTH = 48;
    private static final int DEPTH = 4;
    private static final int POWER_EVERY = 4;

    private final SettlementScalingService scalingService;
    private final SettlementStore settlementStore;

    public BuildSubwayBehavior(@Nonnull BehaviorSupport support,
                               @Nonnull SettlementScalingService scalingService,
                               @Nonnull SettlementStore settlementStore) {
        super(log, ClockTicks.seconds(2).asTickable(), ClockTicks.minutes(30).asTickable());
        this.scalingService = scalingService;
        this.settlementStore = settlementStore;
    }

    @Override
    public void doStart(@Nonnull Level world, @Nonnull BaseVillager villager) {
        Optional<SettlementMembership> membership = villager.getExistingData(AttachmentRegistry.SETTLEMENT_MEMBERSHIP);
        if (membership.isEmpty() || !(world instanceof ServerLevel serverLevel)) {
            this.requestStop("No settlement membership");
            return;
        }
        UUID settlementId = membership.get().settlementId();
        Optional<Settlement> settlementOpt = this.settlementStore.find(serverLevel, settlementId);
        if (settlementOpt.isEmpty()) {
            this.requestStop("Settlement not found");
            return;
        }
        Settlement settlement = settlementOpt.get();

        if (this.scalingService.tierOf(settlement) != SettlementTier.CITY) {
            this.requestStop("Subway only for cities");
            return;
        }
        if (!this.scalingService.needsSubway(settlementId)) {
            this.requestStop("Subway already built");
            return;
        }

        var chunk = settlement.bounds().center();
        int baseY = villager.blockPosition().getY();
        BlockPos start = new BlockPos(chunk.x() * 16 + 8, baseY - DEPTH, chunk.z() * 16 + 8);

        int placed = this.carveAndLay(serverLevel, start);
        this.scalingService.markSubway(settlementId);
        log.info("地铁隧道已铺设 {} 段 @ {}", placed, start);
        this.requestStop(placed > 0 ? "Subway built" : "Subway built (0 segments)");
    }

    @Override
    public void tickBehavior(int delta, @Nonnull Level world, @Nonnull BaseVillager villager) {
        this.requestStop("done");
    }

    @Override
    public void doStop(@Nonnull Level world, @Nonnull BaseVillager villager) {
        villager.getNavigation().stop();
    }

    private int carveAndLay(@Nonnull ServerLevel level, @Nonnull BlockPos start) {
        int placed = 0;
        for (int i = 0; i < LENGTH; i++) {
            BlockPos p = start.offset(i, 0, 0);
            // 地板
            level.setBlock(p.below(1), Blocks.STONE.defaultBlockState(), 3);
            // 隧道空腔
            level.setBlock(p, Blocks.AIR.defaultBlockState(), 3);
            level.setBlock(p.above(1), Blocks.AIR.defaultBlockState(), 3);
            level.setBlock(p.above(2), Blocks.AIR.defaultBlockState(), 3);
            // 铁轨：每隔 POWER_EVERY 一段用充能铁轨，其下铺红石块供能
            if (i % POWER_EVERY == 0) {
                level.setBlock(p.below(1), Blocks.REDSTONE_BLOCK.defaultBlockState(), 3);
                level.setBlock(p, Blocks.POWERED_RAIL.defaultBlockState(), 3);
            } else {
                level.setBlock(p, Blocks.RAIL.defaultBlockState(), 3);
            }
            placed++;
        }
        return placed;
    }
}
