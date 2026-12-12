package dev.breezes.settlements.compat.create.build;

import dev.breezes.settlements.compat.create.CreateCompat;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;

/**
 * 地形修补（机械师能力）：在一片区域内填平坑洞、清理悬空方块、把地面大致整平到邻格高度。
 * <p>
 * 算法（启发式，局部、保守）：
 * <ul>
 *   <li>对每根列 (x,z)：取四邻格的「地表高度」最大值作为本列目标高度；若本列低于目标，则用泥土向上填到目标
 *       （最顶层铺草方块），从而填平坑洞；</li>
 *   <li>在目标高度上方一个小带（3 格）内，清理「下方悬空」的方块（移除残骸/被炸飞的方块），避免误删真实建筑
 *       （建筑通常高于此带，不会被清）。</li>
 * </ul>
 * 该逻辑刻意保守：不挖高、不整体重铺，仅做「填坑 + 清悬空」，适合建造/修铁路后的局部修补。
 * <p>
 * 机械动力未安装时也可用（纯原版方块），但 Create 在场时会优先用安山岩等材质做地基。
 */
public final class TerrainRepairer {

    private TerrainRepairer() {
    }

    /**
     * 修补以 {@code center} 为中心、半径 {@code radius} 的方形区域地形。
     *
     * @return 实际修改的方块数
     */
    public static int repairArea(@Nullable Level level, @Nullable BlockPos center, int radius) {
        if (level == null || center == null || radius <= 0) {
            return 0;
        }
        int r = Math.min(radius, 16);
        Block fill = CreateCompat.isLoaded() ? safeBlock(com.simibubi.create.AllBlocks.ANDESITE_CASING) : null;
        Block filler = fill != null ? fill : Blocks.DIRT;
        Block top = Blocks.GRASS_BLOCK;

        int changed = 0;
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                int x = center.getX() + dx;
                int z = center.getZ() + dz;
                int surf = surfaceY(level, x, z, center.getY());
                if (surf < 0) {
                    continue;
                }
                int maxN = Math.max(
                        surfaceY(level, x + 1, z, center.getY()),
                        Math.max(surfaceY(level, x - 1, z, center.getY()),
                                Math.max(surfaceY(level, x, z + 1, center.getY()),
                                        surfaceY(level, x, z - 1, center.getY()))));
                if (maxN < 0) {
                    maxN = surf;
                }
                int target = Math.min(maxN, surf + 6); // 防止深坑一次填太猛；也避免被高树带飞

                // 1) 填坑：从本列地表 +1 填到 target
                if (target > surf) {
                    for (int y = surf + 1; y <= target; y++) {
                        BlockPos p = new BlockPos(x, y, z);
                        if (level.getBlockState(p).isAir() || level.getBlockState(p).getFluidState().isSource()) {
                            BlockState toSet = (y == target) ? top.defaultBlockState() : filler.defaultBlockState();
                            level.setBlock(p, toSet, 3);
                            changed++;
                        }
                    }
                }

                // 2) 清理悬空：target 上方 1~3 格内，若下方是空气则移除（残骸）
                for (int y = target + 1; y <= target + 3; y++) {
                    BlockPos p = new BlockPos(x, y, z);
                    BlockPos below = p.below();
                    if (!level.getBlockState(below).isAir()
                            && !level.getBlockState(below).getFluidState().isSource()) {
                        continue; // 有支撑，保留
                    }
                    BlockState here = level.getBlockState(p);
                    if (!here.isAir() && !here.getFluidState().isSource()) {
                        level.setBlock(p, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3);
                        changed++;
                    }
                }
            }
        }
        return changed;
    }

    /** 返回 (x,z) 列的地表高度（最顶层非空气、非水源方块的 y）；找不到返回 -1。 */
    private static int surfaceY(Level level, int x, int z, int baseY) {
        int best = -1;
        for (int y = baseY + 12; y >= baseY - 12; y--) {
            if (y < level.getMinBuildHeight() || y > level.getMaxBuildHeight() - 1) {
                continue;
            }
            BlockPos p = new BlockPos(x, y, z);
            BlockState s = level.getBlockState(p);
            if (!s.isAir() && !s.getFluidState().isSource()) {
                best = y;
                break;
            }
        }
        return best;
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
