package dev.breezes.settlements.compat.create.build;

import com.simibubi.create.AllBlocks;
import dev.breezes.settlements.compat.create.CreateCompat;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;

/**
 * 机械动力「铁路」建造：在两个村庄之间铺设 Create 铁轨（不需要火车，仅交通/物流轨道）。
 * <p>
 * 采用直线 + 单步支撑的最简策略：沿主轴逐格推进，遇空则补安山岩支柱，再铺铁轨。
 * 轨道朝向与（可选）道岔联动需在实际游戏内按本地 Create 版本校准。
 */
public final class RailwayBuilder {

    private RailwayBuilder() {
    }

    /**
     * 从 {@code from} 到 {@code to} 铺一条轨道。
     *
     * @return 实际铺设的轨道方块数
     */
    public static int buildTrack(@Nullable Level level, BlockPos from, BlockPos to) {
        if (level == null || !CreateCompat.isLoaded()) {
            return 0;
        }
        Block track = safeBlock(AllBlocks.TRACK);
        Block support = safeBlock(AllBlocks.ANDESITE_CASING);
        if (track == null) {
            track = Blocks.RAIL; // 降级：改用原版铁轨
        }
        BlockState trackState = track.defaultBlockState();
        BlockState supportState = support != null ? support.defaultBlockState() : Blocks.ANDESITE.defaultBlockState();

        int placed = 0;
        int dx = to.getX() - from.getX();
        int dz = to.getZ() - from.getZ();
        int steps = Math.max(Math.abs(dx), Math.abs(dz));
        if (steps == 0) {
            return 0;
        }
        // 沿主轴逐步推进（直线）。若两轴都变化，用台阶式折线避免斜向。
        int stepX = Integer.signum(dx);
        int stepZ = Integer.signum(dz);
        for (int i = 1; i < steps; i++) {
            int x = from.getX() + stepX * (Math.abs(dx) >= Math.abs(dz) ? i : 0);
            int z = from.getZ() + stepZ * (Math.abs(dz) > Math.abs(dx) ? i : 0);
            if (Math.abs(dx) > Math.abs(dz)) {
                z = from.getZ();
            } else if (Math.abs(dz) > Math.abs(dx)) {
                x = from.getX();
            } else {
                // 对角：两轴同步
                x = from.getX() + stepX * i;
                z = from.getZ() + stepZ * i;
            }
            BlockPos ground = new BlockPos(x, from.getY(), z);
            // 找地表
            BlockPos surface = findSurface(level, ground);
            if (surface == null) {
                continue;
            }
            BlockPos trackPos = surface.above();
            if (level.getBlockState(trackPos).isAir()) {
                // 支撑
                if (level.getBlockState(surface).isAir()) {
                    level.setBlock(surface, supportState, 3);
                }
                level.setBlock(trackPos, trackState, 3);
                placed++;
            }
        }
        return placed;
    }

    @Nullable
    private static BlockPos findSurface(Level level, BlockPos column) {
        for (int y = column.getY() + 8; y >= column.getY() - 8; y--) {
            BlockPos p = new BlockPos(column.getX(), y, column.getZ());
            if (!level.getBlockState(p).isAir() && level.getBlockState(p.above()).isAir()) {
                return p;
            }
        }
        return column;
    }

    @Nullable
    private static Block safeBlock(@Nullable Object ref) {
        if (ref instanceof Block b) { return b; }
        if (ref == null) { return null; }
        try {
            Object got = ref.getClass().getMethod("get").invoke(ref);
            return got instanceof Block b2 ? b2 : null;
        } catch (Throwable t) { return null; }
    }
}
