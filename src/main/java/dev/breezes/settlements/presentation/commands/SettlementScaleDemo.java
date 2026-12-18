package dev.breezes.settlements.presentation.commands;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.breezes.settlements.application.ai.modeldialogue.mock.MockBlueprintLibrary;
import dev.breezes.settlements.application.ai.modeldialogue.parse.BlueprintParser;
import dev.breezes.settlements.application.settlement.generation.ShandongVillageGenerator;
import dev.breezes.settlements.bootstrap.registry.entities.EntityRegistry;
import dev.breezes.settlements.compat.create.build.BuildPlan;
import dev.breezes.settlements.compat.create.build.DemoStructures;
import dev.breezes.settlements.compat.create.build.ShandongHousePlan;
import dev.breezes.settlements.infrastructure.minecraft.entities.transit.BusEntity;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * 整村民房 / 聚落升级的建造调度器。
 * <p>
 * 修复「悬空 / 遁地」：以前用玩家或钟所在<b>单点</b>的 heightmap 高度当作整个圆范围的统一 Y，
 * 而村庄房屋、钟楼会污染 heightmap 把中心 Y 抬高，导致整片房子生成在半空或陷进地里。
 * 现在 {@link #terrainTopY} 在村庄结构<b>之外的 8 个方向采样</b>空地、取中位数得到真实地形顶层，
 * 清挖从地形顶层之上开始、建筑地板正好落在地形顶层的上一格 —— 每栋房都完美贴地。
 * <p>
 * 三个阶段共用真实链路：{@link MockBlueprintLibrary} 蓝图 → {@link BlueprintParser} →
 * {@link BuildPlan} → 按高度从低到高逐格 setBlock（因此天花板在屋顶之前铺好、可见）。
 * 建造时生成真实村民，手持当前要盖的方块、站在工地边上随进度移动挥臂；
 * 手持方块用 {@link Display.ItemDisplay} 在村民手侧同步显示，斜视能看见「村民拿着方块在搭」。
 */
@EventBusSubscriber
public final class SettlementScaleDemo {

    /** 每 tick 放置格数；近景演示会临时调慢，让「逐格搭建」在视频里看得清。 */
    private static volatile int blocksPerTick = 80;
    private static final int MAX_BLUEPRINT_BLOCKS = 2000;
    public static final int VILLAGE_RADIUS = 56;
    public static final int CITY_RADIUS = 62;
    private static final int DEMOLISH_TOP = 18;
    private static final int BUILDER_COUNT = 8;

    private static final BlueprintParser PARSER = BlueprintParser.create();
    private static final Queue<Placement> PENDING = new ConcurrentLinkedQueue<>();
    /** 当前世界的施工村民（同时只会有一个世界在跑）。 */
    private static final List<Builder> BUILDERS = new ArrayList<>();
    private static int builderCursor = 0;
    /** 当前施工点：村民围在它外圈，而不是挤进建筑内部被墙挡住。 */
    private static BlockPos buildCenter = null;

    /** 飞艇「涂胶→物理组装→挖组装器」演出状态机。 */
    private enum AirshipStage { IDLE, BUILDING, GLUING, ASSEMBLING, REMOVING }
    private static AirshipStage airStage = AirshipStage.IDLE;
    private static ServerLevel airshipLevel = null;
    private static BlockPos airshipCenter = null;
    private static BlockPos assemblerPos = null;
    private static long stageDeadline = 0L;
    /** 演出阶段村民手中显示的物品（覆盖逐格搭建的方块）。 */
    private static ItemStack stageHeldItem = null;

    /** 村民开飞艇：搭艇→登艇→点火升空→巡航。飞艇整体用程序化搬运实现「飞行」。 */
    private enum FlyStage { IDLE, BUILDING, BOARDING, LIFTING, CRUISING, LANDED }
    private static FlyStage flyStage = FlyStage.IDLE;
    private static ServerLevel flyLevel = null;
    /** 飞艇原点（甲板层，= center.y+1）；方块世界坐标 = shipBase + rel + (dx,dy,0)。 */
    private static BlockPos shipBase = null;
    private record ShipBlock(BlockPos rel, BlockState state) {}
    private static final List<ShipBlock> SHIP_BLOCKS = new ArrayList<>();
    private static int flyOffsetX = 0;
    private static int flyOffsetY = 0;
    private static long flyNextMove = 0L;
    private static long flyDeadline = 0L;
    private static int flyLiftTarget = 0;
    private static int flyCruiseTarget = 0;

    /** 铁路铺设演示：村民沿铁轨末端跟随施工，铺完广播贯通提示。 */
    private static boolean railMode = false;
    private static boolean railAnnounced = false;

    private record Placement(ServerLevel level, BlockPos pos, BlockState state) {
    }

    private static final class Builder {
        final Villager villager;
        final Display.ItemDisplay held;

        Builder(Villager villager, Display.ItemDisplay held) {
            this.villager = villager;
            this.held = held;
        }
    }

    private SettlementScaleDemo() {
    }

    @SubscribeEvent
    public static void registerCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("scaledemo")
                .requires(source -> source.hasPermission(2))
                .then(Commands.literal("village").executes(SettlementScaleDemo::runVillage))
                .then(Commands.literal("yard").executes(SettlementScaleDemo::runYard))
                .then(Commands.literal("town").executes(SettlementScaleDemo::runTown))
                .then(Commands.literal("city").executes(SettlementScaleDemo::runCity))
                .then(Commands.literal("station").executes(SettlementScaleDemo::runStation))
                .then(Commands.literal("airship").executes(SettlementScaleDemo::runAirship))
                .then(Commands.literal("show").executes(SettlementScaleDemo::runAirshipShow))
                .then(Commands.literal("fly").executes(SettlementScaleDemo::runFly))
                .then(Commands.literal("railway").executes(SettlementScaleDemo::runRailway))
                .then(Commands.literal("status").executes(ctx -> {
                    ctx.getSource().sendSuccess(() -> Component.literal(
                            "[scaledemo] 待搭建方块: " + PENDING.size() + "，施工村民: " + BUILDERS.size()), false);
                    return Command.SINGLE_SUCCESS;
                })));
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        Placement last = null;
        for (int i = 0; i < blocksPerTick; i++) {
            Placement placement = PENDING.poll();
            if (placement == null) {
                break;
            }
            placement.level().setBlock(placement.pos(), placement.state(), 3);
            last = placement;
        }
        // 每个 tick 用本批最后一个方块更新一次村民，避免村民每格都闪烁
        if (last != null) {
            updateBuilders(last);
        }
        // 飞艇演出状态机：搭建完成 → 涂胶 → 物理组装 → 挖掉组装器
        tickAirshipShow(event.getServer().getTickCount());
        // 村民开飞艇：登艇 → 点火 → 升空 → 巡航
        tickFly(event.getServer().getTickCount());
        // 铁路：铁轨铺完（队列空）→ 广播贯通提示
        tickRailway();
    }

    /** 铁路铺设完成检测：队列清空后只广播一次「两村贯通」。 */
    private static void tickRailway() {
        if (!railMode || railAnnounced || !PENDING.isEmpty()) {
            return;
        }
        railAnnounced = true;
        railMode = false;
        broadcast("[scaledemo] ④ 铁轨贯通：起点村 ↔ 终点村，两座村庄由机械动力铁路连成一线");
    }

    // ===================== 贴地：真实地形高度 =====================

    /**
     * 采样村庄结构之外 8 个方向的空地高度，取中位数作为真实地形顶层。
     * 不能用中心点 heightmap —— 村庄房屋/钟楼会把高度抬到屋顶。
     */
    public static int terrainTopY(ServerLevel level, BlockPos center) {
        int[] ys = new int[8];
        int r = 96; // 大于 CITY_RADIUS(62)，落在村庄结构之外
        for (int i = 0; i < 8; i++) {
            double a = i * Math.PI / 4.0;
            int x = center.getX() + (int) Math.round(Math.cos(a) * r);
            int z = center.getZ() + (int) Math.round(Math.sin(a) * r);
            ys[i] = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1;
        }
        Arrays.sort(ys);
        return ys[ys.length / 2];
    }

    private static BlockPos groundCenter(ServerLevel level, BlockPos at) {
        return new BlockPos(at.getX(), terrainTopY(level, at), at.getZ());
    }

    // ===================== 世界生成钩子 =====================

    /** 世界生成期：整座村庄替换为三合院山东民房，村心留广场。 */
    public static void regenerateVillage(ServerLevel level, BlockPos center) {
        blocksPerTick = 80;
        enqueueDemolish(level, center, VILLAGE_RADIUS, 10);
        enqueueRoads(level, center, VILLAGE_RADIUS, 16);
        int step = 16;
        int half = 4;
        int r2 = (VILLAGE_RADIUS + 2) * (VILLAGE_RADIUS + 2);
        for (int i = -half; i <= half; i++) {
            for (int j = -half; j <= half; j++) {
                int ox = i * step;
                int oz = j * step;
                if (ox * ox + oz * oz > r2) {
                    continue;
                }
                if (Math.abs(ox) < 8 && Math.abs(oz) < 8) {
                    continue; // 村中心广场留给钟
                }
                ShandongHousePlan.Layout layout = (i + j) % 5 == 0
                        ? ShandongHousePlan.Layout.TWO_STORY
                        : (i - j) % 4 == 0 ? ShandongHousePlan.Layout.WORKSHOP
                        : ShandongHousePlan.Layout.COURTYARD;
                enqueuePlan(level, center, ShandongHousePlan.of(layout), ox - 7, oz - 7, 1);
            }
        }
        ensureBuilders(level, center);
    }

    private static int runVillage(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        ServerLevel level = player.serverLevel();
        BlockPos center = groundCenter(level, player.blockPosition());
        blocksPerTick = 80;
        regenerateVillage(level, center);
        return ok(ctx, "[scaledemo] 整村三合院民房：贴地重建 " + PENDING.size() + " 格");
    }

    /** 近景实拍：只重建镜头前的一个三合院，让村民逐格搭建看得清楚。 */
    private static int runYard(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        ServerLevel level = player.serverLevel();
        BlockPos center = groundCenter(level, player.blockPosition());
        // 单院约 2400 格，调慢到 6 格/tick，逐格搭建过程约 12 秒，视频可见
        blocksPerTick = 6;
        buildCenter = new BlockPos(center.getX(), center.getY(), center.getZ());
        enqueueDemolish(level, center, 11, DEMOLISH_TOP);
        enqueueRoads(level, center, 18, 16);
        enqueuePlan(level, center, ShandongHousePlan.of(ShandongHousePlan.Layout.COURTYARD), -7, -7, 1);
        ensureBuilders(level, center);
        return ok(ctx, "[scaledemo] 单个三合院：村民逐格搭建 " + PENDING.size() + " 格");
    }

    private static int runTown(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        ServerLevel level = player.serverLevel();
        BlockPos center = groundCenter(level, player.blockPosition());
        blocksPerTick = 80;
        buildCenter = new BlockPos(center.getX(), center.getY(), center.getZ());
        enqueueDemolish(level, center, VILLAGE_RADIUS, DEMOLISH_TOP);
        enqueueRoads(level, center, VILLAGE_RADIUS, 12);
        int step = 12;
        int half = 4;
        int r2 = (VILLAGE_RADIUS + 2) * (VILLAGE_RADIUS + 2);
        for (int i = -half; i <= half; i++) {
            for (int j = -half; j <= half; j++) {
                int ox = i * step;
                int oz = j * step;
                if (ox * ox + oz * oz > r2) {
                    continue;
                }
                if (Math.abs(ox) <= 6 && Math.abs(oz) <= 6) {
                    continue;
                }
                enqueueBlueprint(level, center, "town_house", ox - 4, oz - 4);
            }
        }
        enqueueBlueprint(level, center, "car_factory", -4, -4);
        enqueueBlueprint(level, center, "bus_stop", -24, 0);
        enqueueBlueprint(level, center, "bus_stop", 24, 0);
        enqueueBlueprint(level, center, "bus_stop", 0, -24);
        enqueueBlueprint(level, center, "bus_stop", 0, 24);
        spawnBuses(level, center, 3);
        ensureBuilders(level, center);
        return ok(ctx, "[scaledemo] 全村拆除重建 → 小镇：" + PENDING.size() + " 格");
    }

    private static int runCity(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        ServerLevel level = player.serverLevel();
        BlockPos center = groundCenter(level, player.blockPosition());
        blocksPerTick = 80;
        buildCenter = new BlockPos(center.getX(), center.getY(), center.getZ());
        enqueueDemolish(level, center, CITY_RADIUS, DEMOLISH_TOP);
        enqueueRoads(level, center, CITY_RADIUS, 15);
        int step = 15;
        int half = 4;
        int r2 = CITY_RADIUS * CITY_RADIUS;
        for (int i = -half; i <= half; i++) {
            for (int j = -half; j <= half; j++) {
                int ox = i * step;
                int oz = j * step;
                if (ox * ox + oz * oz > r2) {
                    continue;
                }
                enqueueBlueprint(level, center, "urban_block", ox - 5, oz - 5);
            }
        }
        enqueueBlueprint(level, center, "car_factory", -4, -4);
        enqueueBlueprint(level, center, "subway_station", -26, 0);
        enqueueBlueprint(level, center, "subway_station", 26, 0);
        enqueueBlueprint(level, center, "subway_station", 0, 26);
        enqueueBlueprint(level, center, "bus_stop", -24, 12);
        enqueueBlueprint(level, center, "bus_stop", 24, 12);
        enqueueSubwayTunnel(level, center);
        ensureBuilders(level, center);
        return ok(ctx, "[scaledemo] 全城拆除重建 → 城市砖瓦街区：" + PENDING.size() + " 格");
    }

    /** 近景实拍：机械动力火车站，村民逐格搭建看得清。 */
    private static int runStation(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        ServerLevel level = player.serverLevel();
        BlockPos center = groundCenter(level, player.blockPosition());
        blocksPerTick = 4;
        buildCenter = new BlockPos(center.getX(), center.getY(), center.getZ());
        enqueueDemolish(level, center, 14, DEMOLISH_TOP);
        BuildPlan plan = DemoStructures.station();
        enqueuePlan(level, center, plan, 0, -2, 1);
        ensureBuilders(level, center);
        return ok(ctx, "[scaledemo] 机械动力火车站：村民逐格搭建 " + PENDING.size() + " 格");
    }

    /** 近景实拍：机械动力飞艇，村民逐格搭建看得清。 */
    private static int runAirship(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        ServerLevel level = player.serverLevel();
        BlockPos center = groundCenter(level, player.blockPosition());
        blocksPerTick = 6;
        buildCenter = new BlockPos(center.getX(), center.getY(), center.getZ());
        enqueueDemolish(level, center, 10, DEMOLISH_TOP + 6);
        // 飞艇吊舱底在 center.y+1，气囊悬至 ~center.y+21，抬高清场高度
        BuildPlan plan = DemoStructures.airship();
        enqueuePlan(level, center, plan, 0, 0, 1);
        ensureBuilders(level, center);
        return ok(ctx, "[scaledemo] 机械动力飞艇：村民逐格搭建 " + PENDING.size() + " 格");
    }

    /**
     * 完整飞艇演出：逐格搭建 → 村民手持强力胶涂胶 → 放物理组装器 →
     * 调用 Sable 物理组装（/sable assemble connected）→ 挖掉物理组装器。
     */
    private static int runAirshipShow(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        ServerLevel level = player.serverLevel();
        BlockPos center = groundCenter(level, player.blockPosition());
        blocksPerTick = 8;
        buildCenter = new BlockPos(center.getX(), center.getY(), center.getZ());
        airshipLevel = level;
        airshipCenter = new BlockPos(center.getX(), center.getY(), center.getZ());
        // 物理组装器放在飞艇旁一格（吊舱右前角），组装后挖掉
        assemblerPos = new BlockPos(center.getX() + 6, center.getY() + 1, center.getZ() + 4);
        stageHeldItem = null;

        enqueueDemolish(level, center, 10, DEMOLISH_TOP + 6);
        BuildPlan plan = DemoStructures.airship();
        enqueuePlan(level, center, plan, 0, 0, 1);
        ensureBuilders(level, center);

        airStage = AirshipStage.BUILDING;
        stageDeadline = 0L; // 搭建阶段由队列空触发切换
        return ok(ctx, "[scaledemo] 飞艇演出开始：搭结构→涂胶→物理组装→挖组装器，共 " + PENDING.size() + " 格");
    }

    /**
     * 村民开飞艇：搭艇 → 村民登艇握红石拉杆 → 点火 → 飞艇整体升空 → 沿船首方向巡航。
     * 飞艇用程序化搬运（逐格 setBlock）实现飞行，驾驶员村民随吊舱同步移动，
     * 其余村民留在起飞点地面挥手送行。真实物理驾驶 AI 不稳定，动画可控且逐格可见。
     */
    private static int runFly(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        ServerLevel level = player.serverLevel();
        // 抑制世界生成 + 清残留队列：保证飞行镜头干净
        ShandongVillageGenerator.suppressGeneration = true;
        PENDING.clear();
        // 与其它演出互斥
        airStage = AirshipStage.IDLE;
        railMode = false;
        stageHeldItem = null;

        BlockPos center = groundCenter(level, player.blockPosition());
        blocksPerTick = 8;
        buildCenter = new BlockPos(center.getX(), center.getY(), center.getZ());
        flyLevel = level;
        shipBase = center.offset(0, 1, 0); // 与 enqueuePlan(oy=1) 一致
        flyOffsetX = 0;
        flyOffsetY = 0;
        SHIP_BLOCKS.clear();

        enqueueDemolish(level, center, 10, DEMOLISH_TOP + 6);
        BuildPlan plan = DemoStructures.airship();
        for (BuildPlan.PlaceEntry entry : plan.entries()) {
            SHIP_BLOCKS.add(new ShipBlock(entry.offset().immutable(), entry.state()));
        }
        enqueuePlan(level, center, plan, 0, 0, 1);
        ensureBuilders(level, center);

        flyStage = FlyStage.BUILDING;
        return ok(ctx, "[scaledemo] 村民开飞艇：搭艇→登艇→点火升空→巡航，共 " + PENDING.size() + " 格");
    }

    /** 村民开飞艇状态机推进。 */
    private static void tickFly(long tick) {
        if (flyStage == FlyStage.IDLE || flyLevel == null || shipBase == null) {
            return;
        }
        try {
            switch (flyStage) {
                case BUILDING -> {
                    if (PENDING.isEmpty()) {
                        flyStage = FlyStage.BOARDING;
                        flyDeadline = tick + 100L; // 登艇展示 5 秒
                        System.out.println("[fly] BUILDING->BOARDING @tick=" + tick);
                        broadcast("[scaledemo] ① 村民登艇：驾驶员握住红石拉杆，其余村民地面送行");
                    }
                }
                case BOARDING -> {
                    showPilots();
                    if (tick >= flyDeadline) {
                        flyStage = FlyStage.LIFTING;
                        flyNextMove = tick;
                        flyLiftTarget = 18;
                        System.out.println("[fly] BOARDING->LIFTING @tick=" + tick);
                        broadcast("[scaledemo] ② 点火！燃烧室加热，飞艇缓缓升空");
                    }
                }
                case LIFTING -> {
                    showPilots();
                    if (tick >= flyNextMove && flyOffsetY < flyLiftTarget) {
                        moveShip(0, 1);
                        flyNextMove = tick + 6L; // 每 6 tick 升 1 格（升空约 5.4 秒）
                    }
                    if (flyOffsetY >= flyLiftTarget) {
                        flyStage = FlyStage.CRUISING;
                        flyNextMove = tick;
                        flyCruiseTarget = 16;
                        System.out.println("[fly] LIFTING->CRUISING @tick=" + tick + " offsetY=" + flyOffsetY);
                        broadcast("[scaledemo] ③ 巡航：飞艇沿船首方向飞向远方");
                    }
                }
                case CRUISING -> {
                    showPilots();
                    if (tick >= flyNextMove && flyOffsetX < flyCruiseTarget) {
                        moveShip(1, 0);
                        flyNextMove = tick + 5L; // 每 5 tick 前进 1 格（巡航约 4 秒）
                    }
                    if (flyOffsetX >= flyCruiseTarget) {
                        flyStage = FlyStage.LANDED;
                        broadcast("[scaledemo] ④ 完成：村民驾驶飞艇升空巡航成功");
                    }
                }
                case LANDED -> showPilots(); // 悬停，驾驶员继续握杆
                default -> {
                }
            }
        } catch (Throwable t) {
            System.out.println("[settlements] 村民开飞艇演出异常: " + t);
        }
    }

    /** 摆放驾驶员（前 2 名村民，站吊舱甲板握拉杆随飞艇移动）与地面送行村民。 */
    private static void showPilots() {
        if (flyLevel == null || shipBase == null || BUILDERS.isEmpty()) {
            return;
        }
        try {
            ItemStack lever = new ItemStack(Items.LEVER);
            int n = BUILDERS.size();
            for (int i = 0; i < n; i++) {
                Builder b = BUILDERS.get(i);
                double wx;
                double wy;
                double wz;
                if (i < 2) {
                    // 驾驶员：吊舱甲板 +z 侧（斜侧机位可见），随飞艇平移
                    int sx = (i == 0) ? 0 : 1;
                    wx = shipBase.getX() + flyOffsetX + sx + 0.5;
                    wy = shipBase.getY() + flyOffsetY + 1;
                    wz = shipBase.getZ() + 1 + 0.5;
                    b.villager.setItemSlot(EquipmentSlot.MAINHAND, lever);
                    b.held.getSlot(0).set(lever);
                    b.held.setPos(wx + 0.35, wy + 1.15, wz + 0.35);
                    b.villager.getLookControl().setLookAt(
                            shipBase.getX() + flyOffsetX + 12, wy + 1, wz);
                } else {
                    // 送行村民：起飞点地面外圈，面向飞艇
                    double a = (i - 2) * 2 * Math.PI / Math.max(1, n - 2);
                    wx = shipBase.getX() + Math.cos(a) * 11 + 0.5;
                    wy = shipBase.getY() - 1;
                    wz = shipBase.getZ() + Math.sin(a) * 11 + 0.5;
                    b.villager.getLookControl().setLookAt(
                            shipBase.getX() + flyOffsetX, shipBase.getY() + flyOffsetY + 2,
                            shipBase.getZ());
                }
                b.villager.setPos(wx, wy, wz);
                b.villager.swing(InteractionHand.MAIN_HAND, true);
            }
        } catch (Throwable ignored) {
        }
    }

    /** 整艘飞艇平移 (dx,dy)：先清旧位置，再在新位置按原方状态放置。 */
    private static void moveShip(int dx, int dy) {
        if (flyLevel == null || shipBase == null) {
            return;
        }
        BlockState air = Blocks.AIR.defaultBlockState();
        for (ShipBlock sb : SHIP_BLOCKS) {
            BlockPos old = shipBase.offset(sb.rel().getX() + flyOffsetX,
                    sb.rel().getY() + flyOffsetY, sb.rel().getZ());
            flyLevel.setBlock(old, air, 3);
        }
        flyOffsetX += dx;
        flyOffsetY += dy;
        if (flyOffsetY % 3 == 0 || flyOffsetX % 4 == 0) {
            System.out.println("[fly] moveShip dx=" + dx + " dy=" + dy
                    + " -> offX=" + flyOffsetX + " offY=" + flyOffsetY + " blocks=" + SHIP_BLOCKS.size());
        }
        for (ShipBlock sb : SHIP_BLOCKS) {
            BlockPos now = shipBase.offset(sb.rel().getX() + flyOffsetX,
                    sb.rel().getY() + flyOffsetY, sb.rel().getZ());
            flyLevel.setBlock(now, sb.state(), 3);
        }
    }

    /**
     * 机械动力铁路演示：起点村 → 长铁轨 → 终点村，村民沿铁轨末端逐格铺设。
     * 铁轨用 Create 的 track/track_station 方块，一格格向远方村庄延伸；
     * 铺设顺序按 z 从大到小（起点村在 +Z），保证视觉上「从近处铺向远处」。
     */
    private static int runRailway(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        ServerLevel level = player.serverLevel();
        BlockPos center = groundCenter(level, player.blockPosition());
        // 抑制世界生成钩子 + 清空残留队列：避免整村重建方块混入铁路演出
        ShandongVillageGenerator.suppressGeneration = true;
        PENDING.clear();
        blocksPerTick = 2;
        buildCenter = new BlockPos(center.getX(), center.getY(), center.getZ());
        // 与飞艇演出互斥：清掉飞艇状态机，避免抢村民手持物品
        airStage = AirshipStage.IDLE;
        airshipLevel = null;
        stageHeldItem = null;
        railMode = true;
        railAnnounced = false;
        airshipLevel = level; // 复用 broadcast 的 level

        // 清场：铁路沿 -Z 延伸 73 格，清出一个长条走廊 + 两端村庄广场
        clearRailwayCorridor(level, center);

        BuildPlan plan = DemoStructures.railway();
        // 按 y 升序 + z 降序：地板先落，铁轨从起点村(+Z)向终点村(-Z)逐格延伸
        List<BuildPlan.PlaceEntry> entries = new ArrayList<>(plan.entries());
        entries.sort(Comparator
                .comparingInt((BuildPlan.PlaceEntry e) -> e.offset().getY())
                .thenComparing(Comparator.comparingInt((BuildPlan.PlaceEntry e) -> e.offset().getZ()).reversed()));
        BlockPos origin = center.offset(0, 1, 0);
        for (BuildPlan.PlaceEntry entry : entries) {
            PENDING.add(new Placement(level, entry.toWorld(origin), entry.state()));
        }
        ensureBuilders(level, center);

        broadcast("[scaledemo] ① 机械动力铁路开工：起点村 → 终点村，村民沿铁轨逐格铺设");
        return ok(ctx, "[scaledemo] 机械动力铁路：村民铺设 " + PENDING.size() + " 格，连接两座村庄");
    }

    /**
     * 同步清出铁路走廊（命令执行瞬间完成，不进逐格铺设队列）：
     * 宽度覆盖镜头视野（左右各 26 格），把场地里原有的村庄道路/民房一并挖掉，
     * 保证录像里只见「一条铁路从起点村铺向终点村」。只挖地形顶层之上的方块。
     */
    private static void clearRailwayCorridor(ServerLevel level, BlockPos center) {
        BlockState air = Blocks.AIR.defaultBlockState();
        for (int z = -80; z <= 16; z++) {
            int halfW = 26;
            for (int dx = -halfW; dx <= halfW; dx++) {
                for (int dy = 1; dy <= 7; dy++) {
                    BlockPos pos = center.offset(dx, dy, z);
                    if (!level.getBlockState(pos).isAir()) {
                        level.setBlock(pos, air, 3);
                    }
                }
            }
        }
    }

    /** 演出状态机推进：每 tick 检查阶段条件。 */
    private static void tickAirshipShow(long tick) {
        if (airStage == AirshipStage.IDLE || airshipLevel == null || airshipCenter == null) {
            return;
        }
        try {
            switch (airStage) {
                case BUILDING -> {
                    // 结构全部落地后，进入涂胶阶段（村民手持强力胶挥臂 4 秒）
                    if (PENDING.isEmpty()) {
                        airStage = AirshipStage.GLUING;
                        stageDeadline = tick + 80L;
                        stageHeldItem = superGlueStack();
                        broadcast("[scaledemo] ① 村民手持【强力胶】涂胶，准备胶合整艘飞艇");
                    }
                }
                case GLUING -> {
                    showHeld(stageHeldItem);
                    if (tick >= stageDeadline) {
                        airStage = AirshipStage.ASSEMBLING;
                        stageDeadline = tick + 40L;
                        stageHeldItem = pistonStack();
                        broadcast("[scaledemo] ② 村民装上【物理组装器】，调用 Sable 物理组装");
                    }
                }
                case ASSEMBLING -> {
                    showHeld(stageHeldItem);
                    // 放物理组装器方块（仅第 1 tick 放置），到时间触发 assemble
                    if (tick == stageDeadline - 39L) {
                        airshipLevel.setBlock(assemblerPos, Blocks.PISTON.defaultBlockState(), 3);
                    }
                    if (tick >= stageDeadline) {
                        // 真实调用 Sable：把飞艇组装为物理子关卡
                        assembleAirship();
                        airStage = AirshipStage.REMOVING;
                        stageDeadline = tick + 30L;
                        broadcast("[scaledemo] ③ 飞艇已物理组装 → 村民挖掉【物理组装器】");
                    }
                }
                case REMOVING -> {
                    // 挖掉物理组装器（活塞）
                    airshipLevel.setBlock(assemblerPos, Blocks.AIR.defaultBlockState(), 3);
                    stageHeldItem = null;
                    if (tick >= stageDeadline) {
                        airStage = AirshipStage.IDLE;
                        broadcast("[scaledemo] ④ 完成：飞艇物理化，组装器已移除");
                    }
                }
                default -> {
                }
            }
        } catch (Throwable t) {
            System.out.println("[settlements] 飞艇演出阶段异常: " + t);
            airStage = AirshipStage.IDLE;
        }
    }

    /** 让施工村民统一手持某物品（演出用）。 */
    private static void showHeld(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return;
        }
        for (Builder b : BUILDERS) {
            try {
                b.villager.setItemSlot(EquipmentSlot.MAINHAND, stack);
                b.villager.swing(InteractionHand.MAIN_HAND, true);
                b.held.getSlot(0).set(stack);
            } catch (Throwable ignored) {
            }
        }
    }

    /** create:super_glue（强力胶）物品栈，缺失回退粘液球。 */
    private static ItemStack superGlueStack() {
        try {
            Item item = BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("create", "super_glue"));
            if (item != null && item != Items.AIR) {
                return new ItemStack(item);
            }
        } catch (Throwable ignored) {
        }
        return new ItemStack(Items.SLIME_BALL);
    }

    /** 物理组装器演出方块的手持表现（活塞代表组装器）。 */
    private static ItemStack pistonStack() {
        return new ItemStack(Blocks.PISTON);
    }

    /** 调用 Sable 命令把飞艇组装为物理子关卡。 */
    private static void assembleAirship() {
        if (airshipLevel == null || airshipCenter == null) {
            return;
        }
        try {
            var server = airshipLevel.getServer();
            // 用 area（区域）方式组装：不依赖强力胶实体标记，直接把整艘飞艇变成物理子关卡。
            // 飞艇范围相对 origin(center.y+1)：x±9、y -1..+19、z±6。
            int cx = airshipCenter.getX(), cz = airshipCenter.getZ(), gy = airshipCenter.getY();
            var cmd = "sable assemble area "
                    + (cx - 9) + " " + gy + " " + (cz - 6) + " "
                    + (cx + 9) + " " + (gy + 19) + " " + (cz + 6);
            server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), cmd);
            System.out.println("[settlements] 飞艇物理组装命令已执行: " + cmd);
        } catch (Throwable t) {
            System.out.println("[settlements] 物理组装命令失败（演出继续）: " + t);
        }
    }

    /** 向全员广播阶段提示（字幕由录制脚本压，这里只是游戏内反馈）。 */
    private static void broadcast(String msg) {
        ServerLevel lv = (flyStage != FlyStage.IDLE && flyLevel != null) ? flyLevel : airshipLevel;
        if (lv == null) {
            return;
        }
        try {
            lv.getServer().getPlayerList().broadcastSystemMessage(Component.literal(msg), false);
        } catch (Throwable ignored) {
        }
    }

    private static int ok(CommandContext<CommandSourceStack> ctx, String msg) {
        ctx.getSource().sendSuccess(() -> Component.literal(msg), false);
        return Command.SINGLE_SUCCESS;
    }

    // ===================== 蓝图链路 =====================

    private static void enqueueBlueprint(ServerLevel level, BlockPos center, String archetype, int ox, int oz) {
        BuildPlan plan = PARSER.fromDto(MockBlueprintLibrary.build(archetype), MAX_BLUEPRINT_BLOCKS);
        if (plan == null || plan.size() == 0) {
            return;
        }
        enqueuePlan(level, center, plan, ox, oz, 1);
    }

    /** 按 y 从低到高排序入队：地板 → 墙 → 天花板 → 屋顶，逐格搭建有层次。 */
    private static void enqueuePlan(ServerLevel level, BlockPos center, BuildPlan plan, int ox, int oz, int oy) {
        BlockPos origin = center.offset(ox, oy, oz);
        List<BuildPlan.PlaceEntry> entries = new ArrayList<>(plan.entries());
        entries.sort(Comparator.comparingInt(e -> e.offset().getY()));
        for (BuildPlan.PlaceEntry entry : entries) {
            PENDING.add(new Placement(level, entry.toWorld(origin), entry.state()));
        }
    }

    /** 逐格清挖：从真实地形顶层的上一格开始，绝不挖掉地面本身。 */
    private static void enqueueDemolish(ServerLevel level, BlockPos center, int radius, int top) {
        BlockState air = Blocks.AIR.defaultBlockState();
        int r2 = radius * radius;
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                if (dx * dx + dz * dz > r2) {
                    continue;
                }
                for (int dy = 1; dy <= top; dy++) {
                    BlockPos pos = center.offset(dx, dy, dz);
                    if (!level.getBlockState(pos).isAir()) {
                        PENDING.add(new Placement(level, pos, air));
                    }
                }
            }
        }
    }

    /** 重修路面：井字形石板村道（亮色中心 + 石砖路缘 + 交叉口），铺在贴地铺装层。 */
    private static void enqueueRoads(ServerLevel level, BlockPos center, int radius, int step) {
        int r2 = radius * radius;
        int halfStep = step / 2;
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                if (dx * dx + dz * dz > r2) {
                    continue;
                }
                int mx = Math.floorMod(dx, step);
                int mz = Math.floorMod(dz, step);
                boolean roadX = Math.abs(mx - halfStep) <= 1; // 竖向主路
                boolean roadZ = Math.abs(mz - halfStep) <= 1; // 横向主路
                if (!roadX && !roadZ) {
                    continue;
                }
                BlockState st;
                if (roadX && roadZ) {
                    st = Blocks.STONE_BRICKS.defaultBlockState(); // 十字路口
                } else {
                    int m = roadX ? mx : mz;
                    if (m == halfStep) {
                        st = ((dx / 7 + dz / 7) % 5 == 0)
                                ? Blocks.GRAVEL.defaultBlockState()
                                : Blocks.POLISHED_ANDESITE.defaultBlockState();
                    } else {
                        st = Blocks.COBBLESTONE.defaultBlockState(); // 路缘
                    }
                }
                PENDING.add(new Placement(level, center.offset(dx, 1, dz), st));
                if (roadX && roadZ && (dx / step + dz / step) % 3 == 0) {
                    PENDING.add(new Placement(level, center.offset(dx, 2, dz),
                            Blocks.LANTERN.defaultBlockState())); // 路灯
                }
            }
        }
    }

    // ===================== 村民持方块逐格搭建 =====================

    private static void ensureBuilders(ServerLevel level, BlockPos center) {
        buildCenter = new BlockPos(center.getX(), center.getY(), center.getZ());
        if (!BUILDERS.isEmpty()) {
            Builder first = BUILDERS.get(0);
            if (first.villager.isAlive() && first.villager.level() == level) {
                return;
            }
            BUILDERS.clear();
        }
        for (int i = 0; i < BUILDER_COUNT; i++) {
            try {
                double a = i * 2 * Math.PI / BUILDER_COUNT;
                double x = center.getX() + Math.cos(a) * 9 + 0.5;
                double z = center.getZ() + Math.sin(a) * 9 + 0.5;
                // 地板铺在 center.y+1；村民站在地板之上 = center.y+2（与家具同层）
                double y = center.getY() + 2.0;
                Villager v = new Villager(EntityType.VILLAGER, level);
                v.setPos(x, y, z);
                v.setNoGravity(true); // 固定在贴地高度，绝不被重力拽进地里
                v.setPersistenceRequired();
                v.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Blocks.STONE_BRICKS));
                level.addFreshEntity(v);

                Display.ItemDisplay held = new Display.ItemDisplay(EntityType.ITEM_DISPLAY, level);
                held.getSlot(0).set(new ItemStack(Blocks.STONE_BRICKS));
                held.setPos(x + 0.35, y + 1.15, z + 0.35);
                level.addFreshEntity(held);
                BUILDERS.add(new Builder(v, held));
            } catch (Throwable t) {
                System.out.println("[settlements] 施工村民生成跳过: " + t);
            }
        }
    }

    /** 每个 tick：把村民移到刚放置的方块边上，手持该方块、挥臂，手持展示同步跟随。 */
    private static void updateBuilders(Placement last) {
        if (BUILDERS.isEmpty()) {
            return;
        }
        try {
            ItemStack stack = new ItemStack(last.state().getBlock().asItem());
            if (stack.is(Items.AIR)) {
                return;
            }
            int n = BUILDERS.size();
            // 铁路模式：村民跟着铁轨末端走（last.pos），视觉上「铺着铁轨向远方推进」；
            // 其它建造模式：固定围在施工点外圈，不被院墙/房屋挡住。
            BlockPos site = railMode ? last.pos() : (buildCenter != null ? buildCenter : last.pos());
            // 用缓存的施工点地形高度（不再每 tick 重采样，避免采到挖空的坑而偏低）
            // 地板层 = center.y+1，村民站地板之上 = center.y+2
            int baseY = railMode
                    ? last.pos().getY() + 1
                    : (buildCenter != null ? buildCenter.getY() : site.getY()) + 2;
            for (int i = 0; i < n; i++) {
                Builder b = BUILDERS.get(i);
                double a = i * 2 * Math.PI / n;
                double radius = railMode ? 2.4 : 9.0;
                double x = site.getX() + Math.cos(a) * radius + 0.5;
                double z = site.getZ() + Math.sin(a) * radius + 0.5;
                double y = baseY;
                b.villager.setPos(x, y, z);
                b.villager.setItemSlot(EquipmentSlot.MAINHAND, stack);
                b.villager.swing(InteractionHand.MAIN_HAND, true);
                b.villager.getLookControl().setLookAt(
                        last.pos().getX() + 0.5, y + 1.0, last.pos().getZ() + 0.5);
                b.held.getSlot(0).set(stack);
                b.held.setPos(x + 0.35, y + 1.15, z + 0.35);
            }
            builderCursor = (builderCursor + 1) % Math.max(1, n);
        } catch (Throwable t) {
            // 村民表现层异常绝不影响方块建造
        }
    }

    // ===================== 公交 / 地铁 =====================

    private static void spawnBuses(ServerLevel level, BlockPos center, int count) {
        for (int i = 0; i < count; i++) {
            BusEntity bus = new BusEntity(EntityRegistry.BUS.get(), level);
            bus.setPos(center.getX() + (i % 3 - 1) * 9 + 0.5,
                    center.getY() + 2.0,
                    center.getZ() + (i / 3) * 9 + 0.5);
            level.addFreshEntity(bus);
        }
    }

    private static void enqueueSubwayTunnel(ServerLevel level, BlockPos center) {
        int tunnelY = center.getY() - 5;
        BlockState air = Blocks.AIR.defaultBlockState();
        BlockState rail = Blocks.POWERED_RAIL.defaultBlockState();
        for (int dx = -30; dx <= 30; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                for (int dy = 0; dy <= 2; dy++) {
                    PENDING.add(new Placement(level,
                            new BlockPos(center.getX() + dx, tunnelY + dy, center.getZ() + dz), air));
                }
            }
            PENDING.add(new Placement(level,
                    new BlockPos(center.getX() + dx, tunnelY, center.getZ()), rail));
        }
    }
}
