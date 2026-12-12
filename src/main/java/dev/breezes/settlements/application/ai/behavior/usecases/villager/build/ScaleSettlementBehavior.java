package dev.breezes.settlements.application.ai.behavior.usecases.villager.build;

import dev.breezes.settlements.application.ai.behavior.runtime.AbstractBehavior;
import dev.breezes.settlements.application.ai.behavior.runtime.BehaviorSupport;
import dev.breezes.settlements.application.settlement.scaling.SettlementScalingService;
import dev.breezes.settlements.bootstrap.registry.attachments.AttachmentRegistry;
import dev.breezes.settlements.bootstrap.registry.entities.EntityRegistry;
import dev.breezes.settlements.compat.create.build.BuildPlan;
import dev.breezes.settlements.domain.settlement.model.Settlement;
import dev.breezes.settlements.domain.settlement.model.SettlementLogEntry;
import dev.breezes.settlements.domain.settlement.model.SettlementLogType;
import dev.breezes.settlements.application.settlement.membership.SettlementMembership;
import dev.breezes.settlements.domain.settlement.model.SettlementTier;
import dev.breezes.settlements.domain.time.ClockTicks;
import dev.breezes.settlements.domain.world.CivilDateTime;
import dev.breezes.settlements.application.ai.modeldialogue.service.BuildOrderQueue;
import dev.breezes.settlements.infrastructure.minecraft.entities.transit.BusEntity;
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
 * 聚落自动升级行为（建筑师 / 机械师）：当所属聚落人口越过等级阈值时，把村庄「挖掉、逐个改造」为小镇，
 * 或把小镇改造为城市。
 * <p>
 * 流程（一次触发、一次性执行后停止）：
 * <ol>
 *   <li>从村民的聚落成员附件解析出所属聚落，按人口计算应处等级；</li>
 *   <li>若应处等级高于已改造等级：先<b>清挖</b>旧村庄房屋体积（地面以上的结构），</li>
 *   <li>再按<b>小模型生成的蓝图</b>（离线兜底库 {@code MockBlueprintLibrary}）陆续入队小镇房屋、机械动力造车厂（航空学+柴油动力）、公交站，</li>
 *   <li>并在小镇里<b>生成公交车</b>实体；城市档位则追加城建方块与地铁站（地铁隧道由 {@code BuildSubwayBehavior} 铺设）。</li>
 * </ol>
 * <p>
 * 入队的蓝图由既有的 {@code BuildFromBlueprintBehavior} 村民逐格盖出；改造动作通过去重表保证每个聚落每档只做一次。
 */
@CustomLog(topic = "behavior")
public class ScaleSettlementBehavior extends AbstractBehavior<BaseVillager> {

    private static final int TOWN_HOUSES = 32;
    private static final int CITY_BLOCKS = 30;
    private static final int BUS_COUNT = 3;
    private static final int BUS_STOP_COUNT = 8;
    /** 整座村庄覆盖半径：全村拆除重建，不再只清挖中心一小块。 */
    private static final int DEMOLISH_RADIUS = 44;
    private static final int DEMOLISH_TOP = 18;

    private final SettlementScalingService scalingService;
    private final SettlementStore settlementStore;
    private final BuildOrderQueue buildOrderQueue;

    public ScaleSettlementBehavior(@Nonnull BehaviorSupport support,
                                   @Nonnull SettlementScalingService scalingService,
                                   @Nonnull SettlementStore settlementStore,
                                   @Nonnull BuildOrderQueue buildOrderQueue) {
        super(log, ClockTicks.seconds(4).asTickable(), ClockTicks.minutes(60).asTickable());
        this.scalingService = scalingService;
        this.settlementStore = settlementStore;
        this.buildOrderQueue = buildOrderQueue;
    }

    @Override
    public void doStart(@Nonnull Level world, @Nonnull BaseVillager villager) {
        Optional<SettlementMembership> membership = villager.getExistingData(AttachmentRegistry.SETTLEMENT_MEMBERSHIP);
        if (membership.isEmpty() || !(world instanceof ServerLevel serverLevel)) {
            this.requestStop("No settlement membership");
            return;
        }

        Optional<Settlement> settlementOpt = this.settlementStore.find(serverLevel, membership.get().settlementId());
        if (settlementOpt.isEmpty()) {
            this.requestStop("Settlement not found");
            return;
        }
        Settlement settlement = settlementOpt.get();

        if (!this.scalingService.shouldScale(settlement)) {
            this.requestStop("Settlement already at target tier");
            return;
        }

        SettlementTier target = this.scalingService.tierOf(settlement);
        BlockPos center = this.centerOf(settlement, villager);

        // 1) 挖掉旧村庄房屋（地面以上结构），为改造腾出空间。
        this.demolishRegion(serverLevel, center);

        if (target.isAtLeast(SettlementTier.TOWN)) {
            // 2) 小镇：模型生成的成片房屋 + 机械动力造车厂（航空学+柴油动力）+ 公交站。
            this.enqueueScattered(serverLevel, center, "town_house", TOWN_HOUSES, 12);
            this.enqueueAt(serverLevel, center, "car_factory");
            this.enqueueScattered(serverLevel, center, "bus_stop", BUS_STOP_COUNT, 12);
            this.spawnBuses(serverLevel, center, BUS_COUNT);
            this.logScaled(serverLevel, settlement, SettlementTier.TOWN,
                    "村庄升级为小镇：" + this.scalingService.populationOf(settlement) + " 名村民");
        }

        if (target.isAtLeast(SettlementTier.CITY)) {
            // 3) 城市：城建方块 + 地铁站（地铁隧道由 BuildSubwayBehavior 铺设）。
            this.enqueueScattered(serverLevel, center, "urban_block", CITY_BLOCKS, 15);
            this.enqueueScattered(serverLevel, center, "subway_station", 3, 18);
            this.logScaled(serverLevel, settlement, SettlementTier.CITY,
                    "小镇升级为城市：" + this.scalingService.populationOf(settlement) + " 名村民");
        }

        this.scalingService.recordScaled(settlement.id(), target);
        this.requestStop("Settlement scaled to " + target);
    }

    @Override
    public void tickBehavior(int delta, @Nonnull Level world, @Nonnull BaseVillager villager) {
        // 全部工作在 doStart 一次性完成。
        this.requestStop("done");
    }

    @Override
    public void doStop(@Nonnull Level world, @Nonnull BaseVillager villager) {
        villager.getNavigation().stop();
    }

    @Nonnull
    private BlockPos centerOf(@Nonnull Settlement settlement, @Nonnull BaseVillager villager) {
        var chunk = settlement.bounds().center();
        int wx = chunk.x() * 16 + 8;
        int wz = chunk.z() * 16 + 8;
        int wy = villager.blockPosition().getY();
        return new BlockPos(wx, wy, wz);
    }

    private void demolishRegion(@Nonnull ServerLevel level, @Nonnull BlockPos center) {
        int baseY = center.getY();
        int r2 = DEMOLISH_RADIUS * DEMOLISH_RADIUS;
        for (int dx = -DEMOLISH_RADIUS; dx <= DEMOLISH_RADIUS; dx++) {
            for (int dz = -DEMOLISH_RADIUS; dz <= DEMOLISH_RADIUS; dz++) {
                if (dx * dx + dz * dz > r2) {
                    continue;
                }
                for (int dy = 1; dy <= DEMOLISH_TOP; dy++) {
                    BlockPos p = center.offset(dx, dy, dz);
                    if (level.getBlockState(p).isAir()) {
                        continue;
                    }
                    // 保留地面与地下（仅清挖地面以上的旧房屋结构）。
                    if (p.getY() <= baseY) {
                        continue;
                    }
                    level.setBlock(p, Blocks.AIR.defaultBlockState(), 3);
                }
            }
        }
        log.info("聚落中心 {} 区域已清挖（半径 {}）", center, DEMOLISH_RADIUS);
    }

    private void enqueueAt(@Nonnull ServerLevel level, @Nonnull BlockPos near, @Nonnull String archetype) {
        BuildPlan plan = this.scalingService.planFor(archetype);
        if (plan == null || plan.size() == 0) {
            return;
        }
        UUID jobId = this.buildOrderQueue.submit(plan, level, near);
        log.info("已入队蓝图 {}（任务 {})", archetype, jobId);
    }

    private void enqueueScattered(@Nonnull ServerLevel level, @Nonnull BlockPos center,
                                  @Nonnull String archetype, int count, int ringStep) {
        int side = (int) Math.ceil(Math.sqrt(count));
        int r2 = DEMOLISH_RADIUS * DEMOLISH_RADIUS;
        for (int i = 0; i < count; i++) {
            int ox = (i % side - side / 2) * ringStep;
            int oz = (i / side - side / 2) * ringStep;
            if (ox * ox + oz * oz > r2) {
                continue;
            }
            this.enqueueAt(level, center.offset(ox, 0, oz), archetype);
        }
    }

    private void spawnBuses(@Nonnull ServerLevel level, @Nonnull BlockPos center, int count) {
        for (int i = 0; i < count; i++) {
            int ox = (i % 3 - 1) * 9;
            int oz = (i / 3) * 9;
            BusEntity bus = new BusEntity(EntityRegistry.BUS.get(), level);
            bus.setPos(center.getX() + ox + 0.5, center.getY() + 1.0, center.getZ() + oz + 0.5);
            level.addFreshEntity(bus);
        }
        log.info("已在小镇生成 {} 辆公交车", count);
    }

    private void logScaled(@Nonnull ServerLevel level, @Nonnull Settlement settlement,
                           @Nonnull SettlementTier tier, @Nonnull String detail) {
        UUID id = settlement.id();
        this.settlementStore.update(level, id, stored -> {
            SettlementLogEntry entry = SettlementLogEntry.builder()
                    .date(new CivilDateTime(level.getDayTime()))
                    .type(SettlementLogType.SCALED)
                    .subjectId(id)
                    .subjectName(null)
                    .detail(detail)
                    .build();
            return stored.toBuilder().log(stored.log().append(entry)).build();
        });
    }
}
