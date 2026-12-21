package dev.barsik.entity;

import net.minecraft.block.BlockState;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;

/**
 * Уровни инструмента Барсика: 0 рука, 1 дерево, 2 камень, 3 железо, 4 алмаз, 5 незерит.
 * Время ломания считается по формуле игрока: твёрдость * 30 / скорость
 * (если инструмент не подходит для добычи блока, то * 100 вместо * 30).
 */
public final class BarsikTools {
    public static final int MAX_TIER = 5;

    private static final String[] NAMES = {"Рука", "Деревянный", "Каменный", "Железный", "Алмазный", "Незеритовый"};
    private static final String[] SHORT = {"Рука", "Дерево", "Камень", "Железо", "Алмаз", "Незерит"};
    private static final float[] SPEED = {1.0f, 2.0f, 4.0f, 6.0f, 8.0f, 9.0f};

    // цена улучшения в очках навыков и минимальный уровень Барсика, индекс = (новый уровень инструмента - 1)
    private static final int[] TOOL_COST = {1, 1, 2, 2, 3};
    private static final int[] TOOL_MIN_LEVEL = {1, 3, 5, 8, 11};

    // навык «Урожай»: радиус сбора по уровням 1..5, цена и мин. уровень Барсика для перехода на следующий
    private static final int[] HARVEST_RADIUS = {5, 8, 11, 14, 18};
    private static final int[] HARVEST_COST = {1, 1, 2, 2};
    private static final int[] HARVEST_MIN_LEVEL = {3, 5, 7, 9};
    public static final int HARVEST_MAX = 5;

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

    /** Цена в очках перехода на уровень инструмента next (1..5). */
    public static int toolCost(int next) {
        return TOOL_COST[Math.max(1, Math.min(MAX_TIER, next)) - 1];
    }

    /** Минимальный уровень Барсика для инструмента next (1..5). */
    public static int toolMinLevel(int next) {
        return TOOL_MIN_LEVEL[Math.max(1, Math.min(MAX_TIER, next)) - 1];
    }

    public static int harvestRadius(int level) {
        return HARVEST_RADIUS[Math.max(1, Math.min(HARVEST_MAX, level)) - 1];
    }

    /** Цена перехода с уровня навыка «Урожай» level на level+1. */
    public static int harvestCost(int level) {
        return HARVEST_COST[Math.max(1, Math.min(HARVEST_MAX - 1, level)) - 1];
    }

    public static int harvestMinLevel(int level) {
        return HARVEST_MIN_LEVEL[Math.max(1, Math.min(HARVEST_MAX - 1, level)) - 1];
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
