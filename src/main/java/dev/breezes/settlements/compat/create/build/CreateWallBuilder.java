package dev.breezes.settlements.compat.create.build;

import dev.breezes.settlements.compat.create.CreateBlockRefs;
import dev.breezes.settlements.compat.create.CreateCompat;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nonnull;
import java.util.ArrayList;
import java.util.List;

/**
 * 机械动力风格城墙：以某中心为村庄边界，沿正方形周界筑起带垛口与四角「引擎角楼」的城墙。
 * <p>
 * 材料优先使用机械动力的 casing / 铜饰 / 蒸汽引擎（需 Create 已加载）；未加载时整体退化为
 * 原版安山岩 + 铜块 + 红石块，仍能围出一座像样的村墙。
 * <p>
 * 一侧预留城门缺口（gate），便于村民进出。
 */
public final class CreateWallBuilder {

    private CreateWallBuilder() {
    }

    /**
     * @param center 村庄中心（通常是钟/家设置块所在）
     * @param half   城墙半边长（方块）
     * @param height 城墙高度（方块）
     * @return 相对 center 的放置计划
     */
    @Nonnull
    public static BuildPlan build(@Nonnull Level level, @Nonnull BlockPos center, int half, int height) {
        List<BuildPlan.PlaceEntry> entries = new ArrayList<>();

        Block casing = CreateCompat.isLoaded() ? CreateBlockRefs.wallCasing() : Blocks.ANDESITE;
        Block trim = CreateCompat.isLoaded() ? CreateBlockRefs.wallTrim() : Blocks.COPPER_BLOCK;
        Block power = CreateCompat.isLoaded() ? CreateBlockRefs.wallPower() : Blocks.REDSTONE_BLOCK;
        if (casing == null) {
            casing = Blocks.ANDESITE;
        }
        if (trim == null) {
            trim = Blocks.COPPER_BLOCK;
        }
        if (power == null) {
            power = Blocks.REDSTONE_BLOCK;
        }
        BlockState casingState = casing.defaultBlockState();
        BlockState trimState = trim.defaultBlockState();
        BlockState powerState = power.defaultBlockState();

        int ground = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE, center.getX(), center.getZ());
        int baseY = ground - center.getY(); // 相对原点的基准层

        // 周界：四边逐格
        for (int x = -half; x <= half; x++) {
            for (int z = -half; z <= half; z++) {
                boolean onEdge = x == -half || x == half || z == -half || z == half;
                if (!onEdge) {
                    continue;
                }
                // 城门缺口：南边中段留 3 格宽通道
                if (z == half && Math.abs(x) <= 1) {
                    continue;
                }
                for (int y = 0; y < height; y++) {
                    BlockState state = casingState;
                    // 顶部加一层铜饰垛口
                    if (y == height - 1) {
                        state = (x % 2 == 0) ? trimState : casingState;
                    }
                    entries.add(new BuildPlan.PlaceEntry(new BlockPos(x, baseY + y, z), state));
                }
            }
        }

        // 四角引擎角楼（高出 1 层，并放一颗动力源）
        int[][] corners = {{-half, -half}, {half, -half}, {-half, half}, {half, half}};
        for (int[] c : corners) {
            for (int y = 0; y < height + 1; y++) {
                entries.add(new BuildPlan.PlaceEntry(new BlockPos(c[0], baseY + y, c[1]), trimState));
            }
            entries.add(new BuildPlan.PlaceEntry(new BlockPos(c[0], baseY + height + 1, c[1]), powerState));
        }

        return new BuildPlan(entries, entries.size());
    }
}
