package dev.barsik.entity;

import net.minecraft.item.Item;
import net.minecraft.item.Items;

/**
 * Навыки, которые прокачиваются за очки. Инструменты устроены отдельно (см. BarsikTools).
 * cost[i] и minLevel[i] относятся к переходу с уровня навыка i+1 на i+2.
 */
public enum BarsikSkills {
    HARVEST(0, 31, "Урожай", "Собирает и сажает", Items.WHEAT, new int[]{1, 1, 2, 2}, new int[]{3, 7, 12, 17}),
    CHOP(1, 32, "Дровосек", "Рубит больше", Items.IRON_AXE, new int[]{1, 1, 2}, new int[]{2, 6, 11}),
    HUNT(2, 33, "Охота", "Сильнее и дальше", Items.IRON_SWORD, new int[]{1, 2, 2}, new int[]{4, 9, 14}),
    BAG(3, 34, "Сумка", "Больше слотов", Items.CHEST, new int[]{1, 1, 2}, new int[]{3, 8, 13}),
    HEALTH(4, 35, "Здоровье", "Больше сердец", Items.GOLDEN_APPLE, new int[]{1, 2, 2}, new int[]{5, 11, 18}),
    SATIETY(5, 36, "Сытость", "Реже голодает", Items.BREAD, new int[]{1, 1, 2}, new int[]{4, 10, 16}),
    SPEED(6, 37, "Скорость", "Бегает быстрее", Items.SUGAR, new int[]{1, 1, 2}, new int[]{2, 7, 12});

    public final int slot;
    public final int action;
    public final String title;
    public final String desc;
    public final Item icon;
    private final int[] cost;
    private final int[] minLevel;

    BarsikSkills(int slot, int action, String title, String desc, Item icon, int[] cost, int[] minLevel) {
        this.slot = slot;
        this.action = action;
        this.title = title;
        this.desc = desc;
        this.icon = icon;
        this.cost = cost;
        this.minLevel = minLevel;
    }

    public int maxLevel() {
        return cost.length + 1;
    }

    /** Цена перехода с уровня навыка level на level+1. */
    public int cost(int level) {
        return cost[idx(level, cost.length)];
    }

    /** Минимальный уровень Барсика для перехода с level на level+1. */
    public int minLevel(int level) {
        return minLevel[idx(level, minLevel.length)];
    }

    public String valueText(int level) {
        return switch (this) {
            case HARVEST -> "Радиус сбора: " + harvestRadius(level) + " бл.";
            case CHOP -> "До " + chopTarget(level) + " брёвен за раз";
            case HUNT -> "Урон +" + (int) huntDamageBonus(level) + ", поиск " + huntRadius(level) + " бл.";
            case BAG -> "Слотов: " + bagRows(level) * 9;
            case HEALTH -> "Сердец: " + (int) (maxHealth(level) / 2);
            case SATIETY -> "Голод: " + (int) Math.round(hungerFactor(level) * 100) + "% от обычного";
            case SPEED -> "Скорость: +" + (int) Math.round((speed(level) / 0.30 - 1.0) * 100) + "%";
        };
    }

    public static BarsikSkills byAction(int action) {
        for (BarsikSkills s : values()) {
            if (s.action == action) return s;
        }
        return null;
    }

    private static int idx(int level, int len) {
        return Math.max(1, Math.min(len, level)) - 1;
    }

    // ---------- значения по уровням ----------

    public static int harvestRadius(int level) {
        int[] a = {5, 8, 11, 14, 18};
        return a[idx(level, a.length)];
    }

    public static int chopTarget(int level) {
        int[] a = {32, 48, 64, 96};
        return a[idx(level, a.length)];
    }

    public static int huntRadius(int level) {
        int[] a = {24, 28, 32, 40};
        return a[idx(level, a.length)];
    }

    public static double huntDamageBonus(int level) {
        double[] a = {0, 1, 2, 3};
        return a[idx(level, a.length)];
    }

    public static int bagRows(int level) {
        int[] a = {3, 4, 5, 6};
        return a[idx(level, a.length)];
    }

    public static double maxHealth(int level) {
        double[] a = {20, 24, 28, 32};
        return a[idx(level, a.length)];
    }

    public static double hungerFactor(int level) {
        double[] a = {1.0, 0.8, 0.65, 0.5};
        return a[idx(level, a.length)];
    }

    public static double speed(int level) {
        double[] a = {0.30, 0.33, 0.36, 0.40};
        return a[idx(level, a.length)];
    }
}
