package dev.breezes.settlements.compat.create.build;

import com.simibubi.create.AllBlocks;
import dev.breezes.settlements.compat.create.CreateCompat;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

import javax.annotation.Nullable;

/**
 * 机械动力「火车」建造（机械师核心能力）。
 * <p>
 * 在已铺好的铁轨（或就近新建一段铁轨）上放置一列机械动力火车。
 * <p>
 * <b>实现说明（务必在真实整合包里校准）：</b>
 * 机械动力的火车是一套由轨道 + 车厢装配而成的 contraption，真正的「可行驶火车」需要在游戏内用扳手 /
 * 装配台把方块装配成 Train 实体。这里先以方块搭出一个<b>静态火车外形</b>（安山岩外壳 + 齿轮车轮 +
 * 熔炉引擎 + 座位），保证「能看见一列火车停在轨道上」；要让它真正跑起来，请在游戏内对这列方块执行
 * Create 的火车装配流程（或后续接入 {@code com.simibubi.create.content.trains} 的 Train API）。
 * <p>
 * 未安装机械动力时优雅降级：铺原版铁轨 + 一个矿车实体占位。
 */
public final class TrainBuilder {

    private TrainBuilder() {
    }

    /** 火车长度（车厢数，沿 X 轴）。 */
    private static final int TRAIN_LENGTH = 5;

    /**
     * 在 {@code origin} 附近铺设一段短铁轨并放上火车。
     *
     * @return 实际放置的方块数（不含实体）
     */
    public static int buildTrain(@Nullable Level level, @Nullable BlockPos origin) {
        if (level == null || origin == null) {
            return 0;
        }
        if (!CreateCompat.isLoaded()) {
            return buildVanillaFallback(level, origin);
        }

        Block track = safeBlock(AllBlocks.TRACK);
        Block casing = safeBlock(AllBlocks.ANDESITE_CASING);
        Block wheel = safeBlock(AllBlocks.COGWHEEL);
        Block engine = safeBlock(AllBlocks.STEAM_ENGINE);
        Block seat = safeBlock(Blocks.OAK_STAIRS);

        BlockState trackState = orientTrack(track != null ? track.defaultBlockState() : Blocks.RAIL.defaultBlockState());
        if (casing == null) {
            casing = Blocks.STONE;
        }
        if (wheel == null) {
            wheel = Blocks.COBBLESTONE;
        }
        if (engine == null) {
            engine = Blocks.FURNACE;
        }
        if (seat == null) {
            seat = Blocks.OAK_SLAB;
        }

        BlockPos ground = findSurface(level, origin);
        int placed = 0;

        // 1) 铺一段铁轨（沿 +X 方向，长度 = 火车长度 + 缓冲）
        int railLen = TRAIN_LENGTH + 1;
        for (int i = 0; i <= railLen; i++) {
            BlockPos railPos = ground.above().offset(i, 0, 0);
            if (level.getBlockState(railPos).isAir()) {
                if (level.getBlockState(railPos.below()).isAir()) {
                    level.setBlock(railPos.below(), casing.defaultBlockState(), 3);
                }
                level.setBlock(railPos, trackState, 3);
                placed++;
            }
        }

        // 2) 在铁轨上搭一列静态火车外形（外壳 + 车轮 + 引擎 + 座位）
        for (int i = 0; i < TRAIN_LENGTH; i++) {
            BlockPos base = ground.above().offset(i, 0, 0); // 铁轨所在层
            BlockPos body = base.above();                    // 车体层
            // 车轮（铁轨两侧）
            if (level.getBlockState(base.offset(0, -1, 1)).isAir()) {
                level.setBlock(base.offset(0, -1, 1), wheel.defaultBlockState(), 3);
                placed++;
            }
            if (level.getBlockState(base.offset(0, -1, -1)).isAir()) {
                level.setBlock(base.offset(0, -1, -1), wheel.defaultBlockState(), 3);
                placed++;
            }
            // 车体
            if (level.getBlockState(body).isAir()) {
                BlockState part = (i == 0) ? engine.defaultBlockState() : casing.defaultBlockState();
                level.setBlock(body, part, 3);
                placed++;
            }
            // 车顶座位（仅车头/车尾）
            if (i == 0 || i == TRAIN_LENGTH - 1) {
                BlockPos roof = body.above();
                if (level.getBlockState(roof).isAir()) {
                    level.setBlock(roof, seat.defaultBlockState(), 3);
                    placed++;
                }
            }
        }
        return placed;
    }

    private static BlockState orientTrack(BlockState trackState) {
        try {
            return trackState.setValue(BlockStateProperties.AXIS, Direction.Axis.X);
        } catch (Throwable t) {
            return trackState;
        }
    }

    private static int buildVanillaFallback(Level level, BlockPos origin) {
        BlockPos ground = findSurface(level, origin);
        int placed = 0;
        for (int i = 0; i <= TRAIN_LENGTH + 1; i++) {
            BlockPos railPos = ground.above().offset(i, 0, 0);
            if (level.getBlockState(railPos).isAir()) {
                level.setBlock(railPos, Blocks.RAIL.defaultBlockState(), 3);
                placed++;
            }
        }
        // 放一个矿车占位（让「火车」可见可互动）
        try {
            net.minecraft.world.entity.vehicle.Minecart cart =
                    new net.minecraft.world.entity.vehicle.Minecart(level,
                            ground.getX() + 1.5, ground.above().getY() + 0.5, ground.getZ() + 0.5);
            level.addFreshEntity(cart);
        } catch (Throwable t) {
            // 实体创建失败不致命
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
