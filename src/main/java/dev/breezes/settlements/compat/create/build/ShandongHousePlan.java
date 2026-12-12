package dev.breezes.settlements.compat.create.build;

import dev.breezes.settlements.bootstrap.registry.blocks.BlockRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nonnull;
import java.util.ArrayList;
import java.util.List;

/**
 * 山东农村「三合院」建造计划：一个院落，从南面院门进入后，
 * 正前方是<b>正房</b>、左手是<b>西厢房</b>、右手是<b>东厢房</b>（前 / 左 / 右 三栋），
 * 中间围合出庭院，南面院墙留门楼。
 * <p>
 * 每栋房都有：条石台基与木地板、青灰砖墙、木圈梁、玻璃窗、实木门、
 * <b>平整天花板</b>、木挑檐与青瓦两坡顶、青色屋脊；院内铺石板甬道，
 * 檐下摆折叠桌 / X 形折叠凳 / 茶具 / 扇子 / 扑克牌（真实模型方块）。
 * <p>
 * 全部以相对建造原点的偏移表达，y=0 为贴地地板层，由调度器逐格落地。
 * 布局分三类，差异体现在正房层数与院落陈设。
 */
public final class ShandongHousePlan {

    public enum Layout {
        COURTYARD,
        TWO_STORY,
        WORKSHOP
    }

    // ===== 真实材质：青灰砖墙 / 木梁 / 青瓦 / 石砌院墙 =====
    private static final BlockState WALL = Blocks.STONE_BRICKS.defaultBlockState();
    private static final BlockState WALL_TRIM = Blocks.MUD_BRICKS.defaultBlockState();
    private static final BlockState BEAM = Blocks.DARK_OAK_PLANKS.defaultBlockState();
    private static final BlockState FLOOR = Blocks.OAK_PLANKS.defaultBlockState();
    private static final BlockState CEILING = Blocks.SPRUCE_PLANKS.defaultBlockState();
    private static final BlockState TILE = Blocks.DEEPSLATE_TILES.defaultBlockState();
    private static final BlockState RIDGE = Blocks.CYAN_TERRACOTTA.defaultBlockState();
    private static final BlockState WINDOW = Blocks.GLASS_PANE.defaultBlockState();
    private static final BlockState DOOR = Blocks.SPRUCE_DOOR.defaultBlockState();
    private static final BlockState YARD_WALL = Blocks.STONE_BRICK_WALL.defaultBlockState();
    private static final BlockState YARD_CAP = Blocks.STONE_BRICK_SLAB.defaultBlockState();
    private static final BlockState YARD_FLOOR = Blocks.COBBLESTONE.defaultBlockState();
    private static final BlockState PATH = Blocks.POLISHED_ANDESITE.defaultBlockState();
    private static final BlockState STEP = Blocks.STONE_BRICK_SLAB.defaultBlockState();
    private static final BlockState LANTERN = Blocks.LANTERN.defaultBlockState();
    private static final BlockState CHIMNEY = Blocks.BRICKS.defaultBlockState();
    private static final BlockState GATE_POST = Blocks.BRICKS.defaultBlockState();

    /** 院子跨度：坐标 0..14，共 15×15。 */
    private static final int SPAN = 14;

    private ShandongHousePlan() {
    }

    @Nonnull
    public static BuildPlan of(@Nonnull Layout layout) {
        return courtyard(layout);
    }

    /**
     * 生成三合院：院墙 + 门楼 + 正房(前) + 西厢(左) + 东厢(右) + 甬道 + 家具。
     */
    @Nonnull
    private static BuildPlan courtyard(@Nonnull Layout layout) {
        List<BuildPlan.PlaceEntry> e = new ArrayList<>();
        int mainHeight = layout == Layout.TWO_STORY ? 5 : 3;

        // 1. 院落地面：石板/圆石铺装，甬道用亮色石砖
        for (int x = 0; x <= SPAN; x++) {
            for (int z = 0; z <= SPAN; z++) {
                boolean onPath = x >= 6 && x <= 8 && z >= 5 && z <= SPAN;
                e.add(new BuildPlan.PlaceEntry(new BlockPos(x, 0, z),
                        onPath ? PATH : YARD_FLOOR));
            }
        }

        // 2. 院墙（青灰石砖墙 + 瓦顶压顶），南面中段留院门
        for (int x = 0; x <= SPAN; x++) {
            for (int z = 0; z <= SPAN; z++) {
                boolean edge = x == 0 || z == 0 || x == SPAN || z == SPAN;
                if (!edge) {
                    continue;
                }
                if (z == SPAN && x >= 6 && x <= 8) {
                    continue; // 南面院门留口
                }
                e.add(new BuildPlan.PlaceEntry(new BlockPos(x, 1, z), YARD_WALL));
                e.add(new BuildPlan.PlaceEntry(new BlockPos(x, 2, z), YARD_WALL));
                e.add(new BuildPlan.PlaceEntry(new BlockPos(x, 3, z), YARD_CAP));
            }
        }

        // 3. 院门门楼：两侧砖柱 + 门楣 + 小瓦顶 + 灯笼
        for (int x : new int[]{5, 9}) {
            for (int y = 1; y <= 3; y++) {
                e.add(new BuildPlan.PlaceEntry(new BlockPos(x, y, SPAN), GATE_POST));
            }
            e.add(new BuildPlan.PlaceEntry(new BlockPos(x, 4, SPAN), BEAM));
        }
        for (int x = 5; x <= 9; x++) {
            e.add(new BuildPlan.PlaceEntry(new BlockPos(x, 5, SPAN), TILE));
        }
        e.add(new BuildPlan.PlaceEntry(new BlockPos(7, 4, SPAN), LANTERN));
        for (int x = 6; x <= 8; x++) {
            e.add(new BuildPlan.PlaceEntry(new BlockPos(x, 0, SPAN), STEP));
        }

        // 4. 正房（前，坐北朝南）——进门正对
        addHouse(e, 3, 11, 1, 5, 7, 5, mainHeight, layout != Layout.WORKSHOP, true);
        // 5. 西厢房（左）——门朝东
        addHouse(e, 1, 4, 7, 12, 4, 9, 3, false, false);
        // 6. 东厢房（右）——门朝西
        addHouse(e, 10, 13, 7, 12, 10, 9, 3, false, false);

        // 7. 院内家具：真实模型方块（站在铺装层之上 y=1）
        furniture(e, 5, 6, BlockRegistry.FOLDING_CHAIR.get().defaultBlockState());
        furniture(e, 9, 6, BlockRegistry.FOLDING_CHAIR.get().defaultBlockState());
        furniture(e, 7, 6, BlockRegistry.FOLDING_TABLE.get().defaultBlockState());
        furniture(e, 5, 9, BlockRegistry.TEA_SET.get().defaultBlockState());
        furniture(e, 9, 9, BlockRegistry.FAN.get().defaultBlockState());
        furniture(e, 6, 11, BlockRegistry.PLAYING_CARDS.get().defaultBlockState());
        furniture(e, 6, 8, LANTERN);
        furniture(e, 8, 8, LANTERN);

        return new BuildPlan(e, e.size());
    }

    private static void furniture(List<BuildPlan.PlaceEntry> e, int x, int z, BlockState state) {
        e.add(new BuildPlan.PlaceEntry(new BlockPos(x, 1, z), state));
    }

    /**
     * 一栋房：台基地板、四壁（门/窗）、木圈梁、<b>平整天花板</b>、木挑檐、青瓦两坡顶、屋脊。
     *
     * @param doorX,doorZ 门所在的那一格（必须在某条边上）
     * @param height      墙高（天花板位于 y=height）
     * @param twoStory    是否加一层木楼板（两层正房）
     * @param chimney     是否加烟囱
     */
    private static void addHouse(List<BuildPlan.PlaceEntry> e,
                                 int x0, int x1, int z0, int z1,
                                 int doorX, int doorZ, int height,
                                 boolean twoStory, boolean chimney) {
        for (int x = x0; x <= x1; x++) {
            for (int z = z0; z <= z1; z++) {
                e.add(new BuildPlan.PlaceEntry(new BlockPos(x, 0, z), FLOOR));
            }
        }

        for (int x = x0; x <= x1; x++) {
            for (int z = z0; z <= z1; z++) {
                boolean edge = x == x0 || x == x1 || z == z0 || z == z1;
                boolean corner = (x == x0 || x == x1) && (z == z0 || z == z1);
                if (edge) {
                    for (int y = 1; y <= height; y++) {
                        boolean isDoor = x == doorX && z == doorZ && y <= 2;
                        if (isDoor) {
                            if (y == 1) {
                                e.add(new BuildPlan.PlaceEntry(new BlockPos(x, y, z), DOOR));
                            }
                            continue;
                        }
                        boolean isWindow = y == 2 && !corner && (x + z) % 2 == 0;
                        if (isWindow) {
                            e.add(new BuildPlan.PlaceEntry(new BlockPos(x, y, z), WINDOW));
                        } else if (y == height) {
                            e.add(new BuildPlan.PlaceEntry(new BlockPos(x, y, z), BEAM));
                        } else if (y == 1) {
                            e.add(new BuildPlan.PlaceEntry(new BlockPos(x, y, z), WALL_TRIM));
                        } else {
                            e.add(new BuildPlan.PlaceEntry(new BlockPos(x, y, z), WALL));
                        }
                    }
                } else {
                    // ===== 天花板：室内整片平整顶棚 =====
                    e.add(new BuildPlan.PlaceEntry(new BlockPos(x, height, z), CEILING));
                }
            }
        }

        if (twoStory && height >= 5) {
            int mid = 3;
            for (int x = x0 + 1; x < x1; x++) {
                for (int z = z0 + 1; z < z1; z++) {
                    if (x == x0 + 1 && z == z1 - 1) {
                        continue; // 梯井
                    }
                    e.add(new BuildPlan.PlaceEntry(new BlockPos(x, mid, z), BEAM));
                }
            }
        }

        // 木挑檐：屋顶外扩一圈
        for (int x = x0 - 1; x <= x1 + 1; x++) {
            for (int z = z0 - 1; z <= z1 + 1; z++) {
                boolean rim = x == x0 - 1 || x == x1 + 1 || z == z0 - 1 || z == z1 + 1;
                e.add(new BuildPlan.PlaceEntry(new BlockPos(x, height + 1, z),
                        rim ? BEAM : TILE));
            }
        }

        // 青瓦两坡顶：沿 z 逐层收拢，形成有屋脊的坡面
        for (int layer = 1; layer <= 3; layer++) {
            int zA = z0 + layer;
            int zB = z1 - layer;
            if (zA > zB) {
                break;
            }
            for (int x = x0; x <= x1; x++) {
                for (int z = zA; z <= zB; z++) {
                    boolean cap = z == zA || z == zB;
                    e.add(new BuildPlan.PlaceEntry(new BlockPos(x, height + 1 + layer, z),
                            cap && layer == 3 ? RIDGE : TILE));
                }
            }
        }

        int ridgeZ = (z0 + z1) / 2;
        for (int x = x0; x <= x1; x++) {
            e.add(new BuildPlan.PlaceEntry(new BlockPos(x, height + 4, ridgeZ), RIDGE));
        }

        if (chimney) {
            for (int y = height + 2; y <= height + 4; y++) {
                e.add(new BuildPlan.PlaceEntry(new BlockPos(x0 + 1, y, z0 + 1), CHIMNEY));
            }
        }
    }
}
