package dev.breezes.settlements.compat.create.build;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nonnull;
import java.util.Optional;

/**
 * 自动选址：在建筑者附近寻找一块平坦、空旷、地面坚实的空地。
 * <p>
 * 用户需求：「换完会自动找空地建」。算法：以村民当前位置为圆心，在 searchRadius 内
 * 螺旋/网格扫描，找到一个 footprint×footprint 区域满足：
 * <ul>
 *   <li>地面（y=0 参考层）是实心方块（非空气/非液体）</li>
 *   <li>该区域上方 height 格均为空气（可建造）</li>
 * </ul>
 * 返回该区域「地面原点」（即 Plan 的 y=0 对应层）。找不到返回 empty。
 */
public final class BuildingSiteFinder {

    private BuildingSiteFinder() {
    }

    /**
     * @param level        世界
     * @param around       参考中心（通常取村民当前位置）
     * @param searchRadius 最大搜索半径（水平）
     * @param footprint    建筑占地边长
     * @param height       需要清空的高度
     * @return 地面原点（footprint 区域左下角下方一格的地面），或 empty
     */
    @Nonnull
    public static Optional<BlockPos> find(@Nonnull Level level,
                                          @Nonnull BlockPos around,
                                          int searchRadius,
                                          int footprint,
                                          int height) {
        int half = footprint / 2;
        for (int r = 2; r <= searchRadius; r++) {
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz++) {
                    // 只在环上扫描，减少重复
                    if (Math.abs(dx) != r && Math.abs(dz) != r) {
                        continue;
                    }
                    BlockPos candidate = around.offset(dx, 0, dz);
                    if (isSuitable(level, candidate, half, footprint, height)) {
                        return Optional.of(candidate);
                    }
                }
            }
        }
        return Optional.empty();
    }

    private static boolean isSuitable(@Nonnull Level level, @Nonnull BlockPos groundOrigin, int half, int footprint, int height) {
        // 地面层（y = groundOrigin.y）必须是实心，且下方也实心（不会悬空）
        BlockPos center = groundOrigin.offset(0, 0, 0);
        BlockState ground = level.getBlockState(center);
        if (!isSolid(ground) || isLiquid(ground)) {
            return false;
        }
        BlockState below = level.getBlockState(center.below());
        if (!isSolid(below)) {
            return false;
        }

        // 检查 footprint 区域上方 height 格是否都是空气
        for (int x = -half; x <= half; x++) {
            for (int z = -half; z <= half; z++) {
                for (int y = 1; y <= height; y++) {
                    BlockState s = level.getBlockState(center.offset(x, y, z));
                    if (!s.isAir()) {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    private static boolean isSolid(@Nonnull BlockState state) {
        Block block = state.getBlock();
        return block != Blocks.AIR && block != Blocks.WATER && block != Blocks.LAVA
                && !state.isAir();
    }

    private static boolean isLiquid(@Nonnull BlockState state) {
        return state.getBlock() == Blocks.WATER || state.getBlock() == Blocks.LAVA;
    }
}
