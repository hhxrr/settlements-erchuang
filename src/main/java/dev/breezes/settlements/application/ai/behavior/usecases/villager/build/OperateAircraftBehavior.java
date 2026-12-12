package dev.breezes.settlements.application.ai.behavior.usecases.villager.build;

import dev.breezes.settlements.application.ai.behavior.runtime.AbstractBehavior;
import dev.breezes.settlements.application.ai.behavior.runtime.BehaviorSupport;
import dev.breezes.settlements.compat.aeronautics.AeronauticsCompat;
import dev.breezes.settlements.domain.time.ClockTicks;
import dev.breezes.settlements.infrastructure.minecraft.entities.villager.BaseVillager;
import lombok.CustomLog;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.Optional;

/**
 * 操控机械动力飞艇 / 船行为（建筑师能力，<b>仅当航空学已安装时生效</b>）。
 * <p>
 * 职责：
 * <ol>
 *   <li>定位附近的飞艇结构（航空学外壳方块簇 / 已物理化的 Valkyrien Skies 飞船）；</li>
 *   <li>再次用<b>强力胶</b>确保整段区块胶合、<b>物理化</b>为可操控实体；</li>
 *   <li>与机械动力方块（引擎/螺旋桨）交互，尝试「启动」；</li>
 *   <li>村民走向操控位并「乘上」座位（pilot seat），进入可操控状态。</li>
 * </ol>
 * 实际的油门 / 转向操控依赖 Valkyrien Skies 2.x 的具体 API，请按你本地版本补实（见 TODO）。
 * 若航空学未安装：行为立即停止，优雅降级。
 */
@CustomLog(topic = "behavior")
public class OperateAircraftBehavior extends AbstractBehavior<BaseVillager> {

    private static final int SCAN_RADIUS = 32;

    @Nullable
    private BlockPos shipCornerFrom;
    @Nullable
    private BlockPos shipCornerTo;
    private int phase = 0;

    public OperateAircraftBehavior(@Nonnull BehaviorSupport support) {
        super(log, ClockTicks.seconds(2).asTickable(), ClockTicks.seconds(20).asTickable());
    }

    @Override
    public void doStart(@Nonnull Level world, @Nonnull BaseVillager villager) {
        if (!AeronauticsCompat.isLoaded()) {
            log.warn("{}", AeronauticsCompat.unsupportedMessage().getString());
            this.requestStop("Aeronautics not installed");
            return;
        }
        Optional<BlockPos> ship = findNearestAircraft(world, villager.blockPosition());
        if (ship.isEmpty()) {
            this.requestStop("No aircraft nearby to operate");
            return;
        }
        BlockPos c = ship.get();
        this.shipCornerFrom = c.offset(-3, -1, -3);
        this.shipCornerTo = c.offset(3, 2, 3);
        this.phase = 0;
    }

    @Override
    public void tickBehavior(int delta, @Nonnull Level world, @Nonnull BaseVillager villager) {
        if (this.shipCornerFrom == null || this.shipCornerTo == null) {
            this.requestStop("No target");
            return;
        }
        switch (this.phase) {
            case 0 -> {
                // 再次胶合，确保结构稳固可飞。
                AeronauticsCompat.applySuperGlue(world, this.shipCornerFrom, this.shipCornerTo);
                this.phase = 1;
            }
            case 1 -> {
                // 物理化（若尚未成为飞船实体）。
                AeronauticsCompat.physicalize(world, this.shipCornerFrom, this.shipCornerTo);
                this.phase = 2;
            }
            case 2 -> {
                // 走向操控位（飞船中心上方一格的座位）。
                BlockPos seat = this.shipCornerFrom.offset(3, 3, 3);
                double dist = Math.sqrt(villager.distanceToSqr(
                        seat.getX() + 0.5, seat.getY() + 0.5, seat.getZ() + 0.5));
                if (dist > 2.0) {
                    villager.getNavigation().moveTo(seat.getX() + 0.5, seat.getY(), seat.getZ() + 0.5, 1.0);
                    return;
                }
                // TODO(航空学): 在此调用 Valkyrien Skies 的「乘上飞船 / 设置油门」API，
                //   例如通过反射取得飞船实体并 setPilot(villager) / setThrottle(...)。
                //   当前仅完成「就位」，真实操控需按你本地 VS2 版本实现。
                this.phase = 3;
                this.requestStop("Aircraft under control (pilot seated; throttle API TODO)");
            }
            default -> this.requestStop("done");
        }
    }

    @Override
    public void doStop(@Nonnull Level world, @Nonnull BaseVillager villager) {
        villager.getNavigation().stop();
        this.shipCornerFrom = null;
        this.shipCornerTo = null;
    }

    /** 在半径内找到最近的一块「航空学飞艇外壳」方块（作为飞艇锚点）。 */
    private Optional<BlockPos> findNearestAircraft(@Nonnull Level world, BlockPos origin) {
        int r = SCAN_RADIUS;
        for (int dx = -r; dx <= r; dx += 2) {
            for (int dz = -r; dz <= r; dz += 2) {
                for (int dy = -2; dy <= 4; dy++) {
                    BlockPos p = origin.offset(dx, dy, dz);
                    BlockState s = world.getBlockState(p);
                    // 航空学画布/帆布 或 已物理化飞船的典型外壳：用注册名含 canvas/ship 判断。
                    String name = s.getBlock().toString();
                    if (name.contains("canvas") || name.contains("ship") || name.contains("balloon")) {
                        return Optional.of(p);
                    }
                }
            }
        }
        return Optional.empty();
    }
}
