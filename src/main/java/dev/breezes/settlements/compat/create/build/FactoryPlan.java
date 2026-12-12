package dev.breezes.settlements.compat.create.build;

import com.simibubi.create.AllBlocks;
import dev.breezes.settlements.compat.create.CreateCompat;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nonnull;
import java.util.ArrayList;
import java.util.List;

/**
 * 机械动力「工厂」蓝图：一座紧凑但可运转的 Create 加工厂外壳。
 * <p>
 * 结构（俯视 7×7、高 4）：安山岩外壳墙体 + 石质地板 + 中央创造板条箱（无限供料）+
 * 水车动力源（需临水，缺失则放 furnace 引擎占位）+ 压力机 / 搅拌机 / 中转台（depot）产线。
 * <p>
 * 注：Create 机械的<b>朝向与齿轮连接</b>需在实际游戏内微调——此处保证结构成立、方块合法、
 * 编译通过；具体产线联动请按你本地 Create 版本在游戏中校准。
 */
public final class FactoryPlan {

    public static final int FOOTPRINT = 7;
    public static final int HEIGHT = 4;

    private FactoryPlan() {
    }

    @Nonnull
    public static BuildPlan create() {
        List<BuildPlan.PlaceEntry> entries = new ArrayList<>();
        int h = FOOTPRINT / 2;

        BlockState floor = Blocks.ANDESITE.defaultBlockState();
        BlockState wall = safeState(AllBlocks.ANDESITE_CASING);
        BlockState crate = safeState(AllBlocks.CREATIVE_CRATE);
        BlockState press = safeState(AllBlocks.MECHANICAL_PRESS);
        BlockState mixer = safeState(AllBlocks.MECHANICAL_MIXER);
        BlockState depot = safeState(AllBlocks.DEPOT);
        BlockState wheel = safeState(AllBlocks.WATER_WHEEL);
        BlockState belt = safeState(AllBlocks.BELT);

        // 地板
        for (int x = -h; x <= h; x++) {
            for (int z = -h; z <= h; z++) {
                entries.add(new BuildPlan.PlaceEntry(new BlockPos(x, 0, z), floor));
            }
        }
        // 墙体（四周，留出入口）
        for (int y = 1; y <= HEIGHT - 1; y++) {
            for (int x = -h; x <= h; x++) {
                for (int z = -h; z <= h; z++) {
                    boolean edge = (x == -h || x == h || z == -h || z == h);
                    if (!edge) {
                        continue;
                    }
                    // 正前方留 1 格门洞
                    if (z == h && x == 0 && y == 1) {
                        continue;
                    }
                    entries.add(new BuildPlan.PlaceEntry(new BlockPos(x, y, z), wall));
                }
            }
        }
        // 屋顶（安山岩）
        for (int x = -h; x <= h; x++) {
            for (int z = -h; z <= h; z++) {
                entries.add(new BuildPlan.PlaceEntry(new BlockPos(x, HEIGHT, z), wall));
            }
        }
        // 中央创造板条箱（无限供料）
        entries.add(new BuildPlan.PlaceEntry(new BlockPos(0, 1, 0), crate));
        // 产线：压力机、搅拌机、中转台
        entries.add(new BuildPlan.PlaceEntry(new BlockPos(-2, 1, -2), press));
        entries.add(new BuildPlan.PlaceEntry(new BlockPos(2, 1, -2), mixer));
        entries.add(new BuildPlan.PlaceEntry(new BlockPos(0, 1, 2), depot));
        // 传送带连接（示意，朝向需在游戏内校准）
        entries.add(new BuildPlan.PlaceEntry(new BlockPos(0, 1, 1), belt));
        entries.add(new BuildPlan.PlaceEntry(new BlockPos(-1, 1, 0), belt));
        entries.add(new BuildPlan.PlaceEntry(new BlockPos(1, 1, 0), belt));
        // 动力源：水车（放厂房外一侧，需临水；缺失则放熔炉引擎占位）
        if (wheel != null) {
            entries.add(new BuildPlan.PlaceEntry(new BlockPos(0, 1, h + 1), wheel));
        } else {
            entries.add(new BuildPlan.PlaceEntry(new BlockPos(0, 1, h + 1),
                    safeState(AllBlocks.STEAM_ENGINE)));
        }

        // 绿宝石计价：按方块数（1 方块 = 1 绿宝石）
        return new BuildPlan(entries, entries.size());
    }

    @javax.annotation.Nullable
    private static BlockState safeState(@javax.annotation.Nullable Object ref) {
        Block block = resolveBlock(ref);
        if (block == null) {
            return CreateCompat.isLoaded() ? null : Blocks.STONE.defaultBlockState();
        }
        return block.defaultBlockState();
    }

    @javax.annotation.Nullable
    private static Block resolveBlock(@javax.annotation.Nullable Object ref) {
        if (ref instanceof Block b) { return b; }
        if (ref == null) { return null; }
        try {
            Object got = ref.getClass().getMethod("get").invoke(ref);
            return got instanceof Block b2 ? b2 : null;
        } catch (Throwable t) { return null; }
    }
}
