package dev.barsik.entity;

import net.minecraft.block.BlockState;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;

/**
 * Уровни инструмента Барсика: 0 рука, 1 дерево, 2 камень, 3 железо, 4 алмаз.
 * Время ломания считается по формуле игрока: твёрдость * 30 / скорость
 * (если инструмент не подходит для добычи блока, то * 100 вместо * 30).
 */
public final class BarsikTools {
    public static final int MAX_TIER = 4;

    private static final String[] NAMES = {"Рука", "Деревянный", "Каменный", "Железный", "Алмазный"};
    private static final String[] SHORT = {"Рука", "Дерево", "Камень", "Железо", "Алмаз"};
    private static final float[] SPEED = {1.0f, 2.0f, 4.0f, 6.0f, 8.0f};

    private BarsikTools() {
    }

    private static int clamp(int tier) {
        return Math.max(0, Math.min(MAX_TIER, tier));
    }

    public static String name(int tier) {
        return NAMES[clamp(tier)];
    }

    public static String shortName(int tier) {
        return SHORT[clamp(tier)];
    }

    /** Минимальный уровень инструмента, чтобы блок давал добычу. */
    public static int requiredTier(BlockState state) {
        if (!state.isToolRequired()) return 0;
        if (state.isIn(BlockTags.NEEDS_DIAMOND_TOOL)) return 4;
        if (state.isIn(BlockTags.NEEDS_IRON_TOOL)) return 3;
        if (state.isIn(BlockTags.NEEDS_STONE_TOOL)) return 2;
        return 1;
    }

    /** Сколько тиков Барсик ломает блок инструментом данного уровня. */
    public static int breakTicks(ServerWorld world, BlockPos pos, BlockState state, int tier) {
        float hardness = state.getHardness(world, pos);
        if (hardness <= 0.0f) return 3;
        int t = clamp(tier);
        boolean canHarvest = t >= requiredTier(state);
        float progressPerTick = SPEED[t] / hardness / (canHarvest ? 30.0f : 100.0f);
        return Math.max(3, (int) Math.ceil(1.0f / progressPerTick));
    }
}
