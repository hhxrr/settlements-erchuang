package dev.breezes.settlements.compat.create.build;

import com.simibubi.create.AllBlocks;
import dev.breezes.settlements.bootstrap.registry.blocks.BlockRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;

/**
 * 演示用建筑计划：<b>机械动力方块</b>建造的火车站与飞艇。
 * <p>
 * 飞艇严格按二创设定：上部气球蒙皮（aeronautics envelope）、下部木结构吊舱、
 * 顶部热空气燃烧室（adjustable_burner）、旁边红石拉杆（lever），
 * 尾部 Create 传动轴/齿轮箱 + 航空学螺旋桨。村民在 SettlementScaleDemo 里
 * 依次演出「逐格搭建 → 涂强力胶 → 物理组装 → 挖掉物理组装器」。
 */
public final class DemoStructures {

    private DemoStructures() {
    }

    private static void put(List<BuildPlan.PlaceEntry> e, int x, int y, int z, BlockState st) {
        e.add(new BuildPlan.PlaceEntry(new BlockPos(x, y, z), st));
    }

    /** 安全取 Create 方块：Loaded 用真实方块，缺失回退原版。 */
    private static Block cb(com.tterrag.registrate.util.entry.BlockEntry<? extends Block> entry, Block fallback) {
        try {
            Block b = entry.get();
            return b != null ? b : fallback;
        } catch (Throwable t) {
            return fallback;
        }
    }

    /** 按注册名取航空学方块（可选依赖，缺失回退原版）。 */
    private static Block byId(String ns, String path, Block fallback) {
        try {
            Block b = BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath(ns, path));
            return (b == null || b == Blocks.AIR) ? fallback : b;
        } catch (Throwable t) {
            return fallback;
        }
    }

    // ===================== 机械动力火车站 =====================

    /** 火车站：安山岩站台 + Create 车站方块/轨道 + 蒸汽机车，全机械动力方块。 */
    public static BuildPlan station() {
        List<BuildPlan.PlaceEntry> e = new ArrayList<>();

        Block casing = cb(AllBlocks.ANDESITE_CASING, Blocks.ANDESITE);
        Block alloy = cb(AllBlocks.ANDESITE_ALLOY_BLOCK, Blocks.POLISHED_ANDESITE);
        Block track = cb(AllBlocks.TRACK, Blocks.RAIL);
        Block stationBlock = cb(AllBlocks.TRACK_STATION, Blocks.STONE_BRICKS);
        Block cog = cb(AllBlocks.COGWHEEL, Blocks.SMOOTH_STONE);
        Block shaft = cb(AllBlocks.ANDESITE_ENCASED_SHAFT, Blocks.OAK_LOG);
        Block gearbox = cb(AllBlocks.GEARBOX, Blocks.ANDESITE);
        Block engine = cb(AllBlocks.STEAM_ENGINE, Blocks.FURNACE);
        Block whistle = cb(AllBlocks.STEAM_WHISTLE, Blocks.LANTERN);
        Block beam = Blocks.DARK_OAK_LOG.defaultBlockState().getBlock();

        BlockState platform = alloy.defaultBlockState();
        BlockState edge = casing.defaultBlockState();
        BlockState wall = casing.defaultBlockState();
        BlockState roof = Blocks.DARK_OAK_SLAB.defaultBlockState();
        BlockState ridge = Blocks.DEEPSLATE_TILES.defaultBlockState();
        BlockState glass = Blocks.GLASS_PANE.defaultBlockState();

        for (int x = -4; x <= 4; x++) {
            for (int z = -3; z <= 3; z++) {
                boolean rim = Math.abs(x) == 4 || Math.abs(z) == 3;
                put(e, x, 0, z, rim ? edge : platform);
            }
        }
        for (int x = -3; x <= 3; x++) {
            for (int z = -2; z <= 2; z++) {
                boolean side = x == -3 || x == 3;
                boolean back = z == -2;
                if (side || back) {
                    put(e, x, 1, z, wall);
                    if (Math.abs(x) % 2 == 0 && z > -2) {
                        put(e, x, 2, z, glass);
                    }
                }
            }
        }
        for (int x : new int[]{-3, 3}) {
            for (int z : new int[]{-2, 2}) {
                put(e, x, 1, z, beam.defaultBlockState());
                put(e, x, 2, z, beam.defaultBlockState());
                put(e, x, 3, z, beam.defaultBlockState());
            }
        }
        for (int x = -4; x <= 4; x++) {
            for (int z = -3; z <= 3; z++) {
                put(e, x, 4, z, roof);
            }
        }
        for (int x = -4; x <= 4; x++) {
            put(e, x, 5, 0, ridge);
        }

        put(e, -4, 3, 2, cog.defaultBlockState());
        put(e, 4, 3, 2, cog.defaultBlockState());
        put(e, -4, 3, -2, gearbox.defaultBlockState());
        put(e, 4, 3, -2, gearbox.defaultBlockState());
        for (int y = 1; y <= 3; y++) {
            put(e, -4, y, 0, shaft.defaultBlockState());
            put(e, 4, y, 0, shaft.defaultBlockState());
        }

        put(e, 0, 1, 0, stationBlock.defaultBlockState());
        put(e, 0, 1, 2, BlockRegistry.MECHANIC_STATION.get().defaultBlockState());

        for (int z = 4; z <= 22; z++) {
            put(e, 0, 0, z, casing.defaultBlockState());
            put(e, 0, 1, z, track.defaultBlockState());
        }

        put(e, 0, 2, 9, engine.defaultBlockState());
        put(e, 0, 3, 9, whistle.defaultBlockState());
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                put(e, dx, 2, 9 + dz, casing.defaultBlockState());
            }
        }
        put(e, -2, 2, 8, cog.defaultBlockState());
        put(e, 2, 2, 8, cog.defaultBlockState());
        put(e, -2, 2, 10, cog.defaultBlockState());
        put(e, 2, 2, 10, cog.defaultBlockState());
        for (int cz : new int[]{12, 14, 16}) {
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    put(e, dx, 2, cz + dz, casing.defaultBlockState());
                }
            }
            put(e, -1, 3, cz, Blocks.GLASS.defaultBlockState());
            put(e, 1, 3, cz, Blocks.GLASS.defaultBlockState());
            put(e, -2, 2, cz, cog.defaultBlockState());
            put(e, 2, 2, cz, cog.defaultBlockState());
        }

        return new BuildPlan(e, e.size());
    }

    // ===================== 机械动力飞艇（蒙皮 / 木结构 / 燃烧室 / 拉杆 / 螺旋桨）=====================

    /**
     * 二创飞艇：上部白色气球蒙皮（envelope），下部深色木结构吊舱，
     * 吊舱正上方一台热空气燃烧室（adjustable_burner）+ 旁边红石拉杆（lever），
     * 吊舱与气囊之间 Create 传动轴/齿轮箱，尾部航空学螺旋桨 + 轴承 + 尾翼。
     * y=0 为吊舱甲板层，气囊悬于 y=6..16。
     */
    public static BuildPlan airship() {
        List<BuildPlan.PlaceEntry> e = new ArrayList<>();

        // 真实航空学方块（可选依赖，缺失回退原版）
        Block envelope = byId("aeronautics", "white_envelope", Blocks.WHITE_WOOL);
        Block envelopeAccent = byId("aeronautics", "light_blue_envelope", Blocks.LIGHT_BLUE_WOOL);
        Block envelopeStripe = byId("aeronautics", "cyan_envelope", Blocks.CYAN_WOOL);
        Block burner = byId("aeronautics", "adjustable_burner", Blocks.FURNACE);
        Block propeller = byId("aeronautics", "wooden_propeller", Blocks.OAK_FENCE);
        Block bearing = byId("aeronautics", "propeller_bearing", Blocks.PISTON);

        // 机械动力传动
        Block shaft = cb(AllBlocks.ANDESITE_ENCASED_SHAFT, Blocks.OAK_LOG);
        Block gearbox = cb(AllBlocks.GEARBOX, Blocks.ANDESITE);
        Block cog = cb(AllBlocks.COGWHEEL, Blocks.SMOOTH_STONE);
        Block engine = cb(AllBlocks.STEAM_ENGINE, Blocks.FURNACE);

        // 木结构吊舱
        BlockState deck = Blocks.DARK_OAK_PLANKS.defaultBlockState();
        BlockState frame = Blocks.DARK_OAK_LOG.defaultBlockState();
        BlockState glass = Blocks.GLASS_PANE.defaultBlockState();
        BlockState lamp = Blocks.LANTERN.defaultBlockState();

        // 1) 下部木结构吊舱：橡木甲板 + 深色木框架 + 玻璃舷窗
        for (int x = -4; x <= 4; x++) {
            for (int z = -2; z <= 2; z++) {
                boolean rim = Math.abs(x) == 4 || Math.abs(z) == 2;
                put(e, x, 0, z, rim ? frame : deck);
            }
        }
        for (int x = -4; x <= 4; x++) {
            for (int z = -2; z <= 2; z++) {
                if (Math.abs(x) == 4 || Math.abs(z) == 2) {
                    put(e, x, 1, z, frame);
                    if ((x + z) % 2 == 0) {
                        put(e, x, 2, z, glass);
                    }
                }
            }
        }
        // 甲板横梁
        for (int x = -4; x <= 4; x++) {
            put(e, x, 2, -2, frame);
            put(e, x, 2, 2, frame);
        }
        put(e, 0, 1, 0, lamp);

        // 2) 顶部热空气燃烧室 + 旁边红石拉杆（控制燃烧室充能）
        put(e, 0, 3, 0, burner.defaultBlockState());
        put(e, 1, 3, 0, Blocks.LEVER.defaultBlockState());
        // 燃烧室上方一小段供气传动轴/齿轮箱
        put(e, 0, 4, 0, shaft.defaultBlockState());
        put(e, 0, 5, 0, gearbox.defaultBlockState());

        // 3) 吊舱到气囊的 4 根支撑柱（深色木）
        for (int x : new int[]{-3, 3}) {
            for (int z : new int[]{-2, 2}) {
                for (int y = 3; y <= 6; y++) {
                    put(e, x, y, z, frame);
                }
            }
        }

        // 4) 上部气球蒙皮：椭球空心壳（白 + 淡蓝条纹 + 青色束带），中心 (0,11,0)
        double cx = 0, cy = 11, cz = 0;
        double rx = 8, ry = 5, rz = 5;
        for (int x = -8; x <= 8; x++) {
            for (int y = 6; y <= 16; y++) {
                for (int z = -5; z <= 5; z++) {
                    double d = ((x - cx) * (x - cx)) / (rx * rx)
                            + ((y - cy) * (y - cy)) / (ry * ry)
                            + ((z - cz) * (z - cz)) / (rz * rz);
                    if (d > 1.0 || d < 0.56) {
                        continue; // 只保留外壳层
                    }
                    BlockState st;
                    if (Math.abs(x) >= 7) {
                        st = envelopeStripe.defaultBlockState(); // 头尾束带
                    } else {
                        int band = (x + 8) / 3;
                        st = (band % 2 == 0 ? envelope : envelopeAccent).defaultBlockState();
                    }
                    put(e, x, y, z, st);
                }
            }
        }

        // 5) 尾部推进：轴承 + 木螺旋桨（-x 端），Create 传动轴连到气囊内齿轮箱
        put(e, -8, 11, 0, bearing.defaultBlockState());
        put(e, -9, 11, 0, propeller.defaultBlockState());
        for (int x = -7; x <= -1; x++) {
            put(e, x, 8, 0, shaft.defaultBlockState());
        }
        put(e, -3, 8, 0, gearbox.defaultBlockState());
        put(e, -5, 8, 0, cog.defaultBlockState());
        // 尾翼（十字）
        for (int y = 9; y <= 16; y++) {
            put(e, -8, y, 0, envelopeStripe.defaultBlockState());
        }
        for (int z = -3; z <= 3; z++) {
            put(e, -8, 11, z, envelopeStripe.defaultBlockState());
        }

        // 6) 船首蒸汽引擎（+x 端，配齿轮装饰）
        put(e, 8, 8, 0, engine.defaultBlockState());
        put(e, 7, 8, 0, gearbox.defaultBlockState());

        return new BuildPlan(e, e.size());
    }

    // ===================== 机械动力铁路：连接两个村庄 =====================

    /** 简易小屋：石基 + 橡木墙 + 玻璃窗 + 深色屋顶，地面 y=0。 */

    private static void hut(List<BuildPlan.PlaceEntry> e, int x, int z) {
        BlockState wall = Blocks.OAK_PLANKS.defaultBlockState();
        BlockState base = Blocks.COBBLESTONE.defaultBlockState();
        BlockState roof = Blocks.DARK_OAK_PLANKS.defaultBlockState();
        BlockState glass = Blocks.GLASS.defaultBlockState();
        BlockState door = Blocks.OAK_DOOR.defaultBlockState();
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                put(e, x + dx, 0, z + dz, base);
                if (Math.abs(dx) == 2 || Math.abs(dz) == 2) {
                    put(e, x + dx, 1, z + dz, wall);
                }
                put(e, x + dx, 3, z + dz, roof);
            }
        }
        put(e, x, 1, z + 2, door);
        put(e, x - 1, 2, z, glass);
        put(e, x + 1, 2, z, glass);
    }

    /**
     * 机械动力铁路：起点村（+Z）→ 终点村（-Z）。
     * <p>
     * 全部用机械动力方块：create:track 铁轨 + create:track_station 车站 +
     * Create 齿轮/传动做信号；道砟碎石 + 枕木 + 两侧路灯；两端各有村庄广场、钟与小屋。
     * 村民在 SettlementScaleDemo 里沿铁轨逐格铺设，铁轨一格格向远方村庄延伸。
     */
    public static BuildPlan railway() {
        List<BuildPlan.PlaceEntry> e = new ArrayList<>();

        // 真实机械动力方块（缺失时回退原版）
        Block track = cb(AllBlocks.TRACK, Blocks.RAIL);
        Block station = cb(AllBlocks.TRACK_STATION, Blocks.STONE_BRICKS);
        Block cog = cb(AllBlocks.COGWHEEL, Blocks.SMOOTH_STONE);

        BlockState ballast = Blocks.GRAVEL.defaultBlockState();
        BlockState sleeper = Blocks.DARK_OAK_PLANKS.defaultBlockState(); // 深棕枕木，衬出铁轨
        BlockState lamp = Blocks.LANTERN.defaultBlockState();
        BlockState post = Blocks.OAK_FENCE.defaultBlockState();
        BlockState bell = Blocks.BELL.defaultBlockState();
        BlockState plaza = Blocks.POLISHED_ANDESITE.defaultBlockState();

        // 1) 起点村广场（z=2..9）
        for (int x = -7; x <= 7; x++) {
            for (int z = 2; z <= 9; z++) {
                put(e, x, 0, z, plaza);
            }
        }
        put(e, 0, 1, 4, station.defaultBlockState()); // 起点车站
        put(e, 4, 1, 6, bell);                        // 起点钟
        hut(e, -6, 7);
        hut(e, 6, 7);

        // 2) 铁轨走廊：z=0..-64，沿 -Z 向终点村延伸
        for (int z = 0; z >= -64; z--) {
            put(e, 0, 0, z, ballast);                 // 道砟
            put(e, -1, 0, z, sleeper);                // 枕木
            put(e, 1, 0, z, sleeper);
            put(e, 0, 1, z, track.defaultBlockState()); // create:track 机械动力铁轨
            if (z % 12 == 0 && z < 0) {
                put(e, -3, 1, z, post);
                put(e, -3, 2, z, lamp);
                put(e, 3, 1, z, post);
                put(e, 3, 2, z, lamp);
            }
        }
        // 中途信号站（机械动力齿轮 + 传动轴装饰）
        put(e, 2, 1, -32, station.defaultBlockState());
        put(e, 3, 2, -32, cog.defaultBlockState());

        // 3) 终点村广场（z=-66..-73）：另一个村庄
        for (int x = -7; x <= 7; x++) {
            for (int z = -73; z <= -66; z++) {
                put(e, x, 0, z, plaza);
            }
        }
        put(e, 0, 1, -66, station.defaultBlockState());
        put(e, -5, 1, -70, bell);
        hut(e, -6, -70);
        hut(e, 6, -70);

        return new BuildPlan(e, e.size());
    }
}
