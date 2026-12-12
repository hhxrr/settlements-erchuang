package dev.breezes.settlements.compat.create.build;

import dev.breezes.settlements.bootstrap.registry.blocks.BlockRegistry;
import dev.breezes.settlements.compat.create.CreateCompat;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;

/**
 * 火车站建造（机械师能力）：在村庄边缘 / 铁轨旁搭一座简易车站。
 * <p>
 * 结构：一块 7×5 的站台（安山岩/圆石）+ 一圈矮墙 + 顶棚（台阶）+ 中央放置
 * <b>机械师工作站方块</b>（即「职业方块」），让车站同时也是机械师的职业站点。
 * <p>
 * 建造前会先调用 {@link TerrainRepairer#repairArea} 把车站所在地面整平，避免悬空/坑洞。
 */
public final class StationBuilder {

    private StationBuilder() {
    }

    private static final int HALF_X = 3;
    private static final int HALF_Z = 2;

    /**
     * 在 {@code center} 处建造一座火车站。
     *
     * @return 实际放置的方块数
     */
    public static int buildStation(@Nullable Level level, @Nullable BlockPos center) {
        if (level == null || center == null) {
            return 0;
        }
        // 先整平地面（TerrainRepairer 在 Create 缺失时会用原版泥土/草方块降级，可安全调用）
        TerrainRepairer.repairArea(level, center, Math.max(HALF_X, HALF_Z) + 1);

        Block floor = CreateCompat.isLoaded() ? safeBlock(com.simibubi.create.AllBlocks.ANDESITE_CASING) : null;
        if (floor == null) {
            floor = Blocks.ANDESITE;
        }
        Block wall = Blocks.COBBLESTONE;
        Block roof = Blocks.OAK_SLAB;
        Block jobBlock = BlockRegistry.MECHANIC_STATION.get();

        BlockPos ground = findSurface(level, center);
        int placed = 0;

        for (int dx = -HALF_X; dx <= HALF_X; dx++) {
            for (int dz = -HALF_Z; dz <= HALF_Z; dz++) {
                BlockPos p = ground.offset(dx, 1, dz);
                if (level.getBlockState(p).isAir()) {
                    level.setBlock(p, floor.defaultBlockState(), 3);
                    placed++;
                }
                // 四周矮墙
                boolean edge = dx == -HALF_X || dx == HALF_X || dz == -HALF_Z || dz == HALF_Z;
                if (edge) {
                    BlockPos wallPos = p.above();
                    if (level.getBlockState(wallPos).isAir()) {
                        level.setBlock(wallPos, wall.defaultBlockState(), 3);
                        placed++;
                    }
                    // 顶棚
                    BlockPos roofPos = wallPos.above();
                    if (level.getBlockState(roofPos).isAir()) {
                        level.setBlock(roofPos, roof.defaultBlockState(), 3);
                        placed++;
                    }
                }
            }
        }

        // 中央放置机械师工作站方块（职业方块）
        BlockPos jobPos = ground.offset(0, 2, 0);
        if (level.getBlockState(jobPos).isAir()) {
            level.setBlock(jobPos, jobBlock.defaultBlockState(), 3);
            placed++;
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
