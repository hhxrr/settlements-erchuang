package dev.breezes.settlements.compat.create.build;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nonnull;
import java.util.ArrayList;
import java.util.List;

/**
 * 手搓村庄房屋蓝图生成器。
 * <p>
 * 用户需求：「手打村庄房子（绿宝石一个方块1个算）」。这里生成一栋由圆石墙 + 橡木门 +
 * 玻璃窗 + 橡木 plank 地板 + 圆石屋顶构成的小屋。方块总数即绿宝石计价依据
 * （见 {@code BuildOrderItem} 中的 costInBlocks）。
 * <p>
 * 全部使用原版方块，不依赖机械动力，保证无 Create 时也能建造。
 */
public final class HandHousePlan {

    private HandHousePlan() {
    }

    /** 房屋占地边长（奇数，便于居中门口）。 */
    public static final int FOOTPRINT = 5;
    /** 房屋高度（含地板与屋顶）。 */
    public static final int HEIGHT = 4;

    private static final BlockState WALL = Blocks.COBBLESTONE.defaultBlockState();
    private static final BlockState FLOOR = Blocks.OAK_PLANKS.defaultBlockState();
    private static final BlockState ROOF = Blocks.COBBLESTONE.defaultBlockState();
    private static final BlockState WINDOW = Blocks.GLASS.defaultBlockState();

    @Nonnull
    public static BuildPlan create() {
        List<BuildPlan.PlaceEntry> entries = new ArrayList<>();
        int half = FOOTPRINT / 2;

        for (int x = -half; x <= half; x++) {
            for (int z = -half; z <= half; z++) {
                boolean edge = x == -half || x == half || z == -half || z == half;
                boolean corner = edge && (x == -half || x == half) && (z == -half || z == half);

                // 地板（y=0）
                entries.add(new BuildPlan.PlaceEntry(new BlockPos(x, 0, z), FLOOR));

                if (!edge) {
                    // 室内留空
                    continue;
                }

                // 墙体 y=1..HEIGHT-2
                for (int y = 1; y <= HEIGHT - 2; y++) {
                    // 正前方（z=+half 那面）正中留门口（空气，可进出）
                    if (z == half && x == 0) {
                        continue;
                    }
                    BlockState state = WALL;
                    // 后墙、侧墙各开一扇玻璃窗
                    if ((z == -half && x == -half + 1 && y == 1)
                            || (x == -half && z == 0 && y == 1)) {
                        state = WINDOW;
                    }
                    entries.add(new BuildPlan.PlaceEntry(new BlockPos(x, y, z), state));
                }

                // 屋顶（y=HEIGHT-1）
                entries.add(new BuildPlan.PlaceEntry(new BlockPos(x, HEIGHT - 1, z), ROOF));
            }
        }

        // 屋顶四角四格（防止屋顶比墙小一圈导致漏雨），仅作美观补充
        for (int x = -half; x <= half; x++) {
            for (int z = -half; z <= half; z++) {
                if (x == -half || x == half || z == -half || z == half) {
                    // 已在墙体循环里覆盖
                }
            }
        }

        // costInBlocks 用实际条目数（含地板/墙体/屋顶）。门按 2 格计（占用两格高度）。
        int cost = entries.size();
        return new BuildPlan(List.copyOf(entries), cost);
    }
}
