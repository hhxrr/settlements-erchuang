package dev.breezes.settlements.compat.create.build;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nonnull;
import java.util.List;

/**
 * 一份建造计划：一组相对原点的待放置方块。
 * <p>
 * 建筑师/机械师/工厂工人拿到计划后，从选址原点 + 偏移量得到世界坐标并逐格放置。
 * 计划可由两种方式产生：
 * <ul>
 *   <li>{@link HandHousePlan}：手搓村庄房屋（绿宝石按方块数计价）</li>
 *   <li>{@link SchematicPlan}：从机械动力蓝图（.nbt schematic）导入</li>
 * </ul>
 */
public record BuildPlan(@Nonnull List<PlaceEntry> entries, int costInBlocks) {

    /**
     * 计划中的单一方块条目。
     *
     * @param offset   相对建造原点的偏移（可为负）
     * @param state    要放置的方块状态
     * @param required 是否必须放置（蓝图里的"标记/装饰"可设为 false，作为软建议）
     */
    public record PlaceEntry(@Nonnull BlockPos offset, @Nonnull BlockState state, boolean required) {
        public PlaceEntry(@Nonnull BlockPos offset, @Nonnull BlockState state) {
            this(offset, state, true);
        }

        /** 把相对偏移换算成世界坐标。 */
        @Nonnull
        public BlockPos toWorld(@Nonnull BlockPos origin) {
            return origin.offset(this.offset);
        }
    }

    public int size() {
        return this.entries.size();
    }
}
