package dev.barsik.client;

import dev.barsik.client.WheelMenu.Entry;
import java.util.List;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;

public final class BarsikMenus {
    private BarsikMenus() {
    }

    public static final WheelMenu REQUESTS = new WheelMenu("Просьбы", List.of(
            new Entry("Рубка дерева", new ItemStack(Items.IRON_AXE), 10, null),
            new Entry("Урожай", new ItemStack(Items.WHEAT), 11, null),
            new Entry("Назад", new ItemStack(Items.ARROW), -2, null)
    ));

    public static final WheelMenu SKILLS = new WheelMenu("Навыки", List.of(
            new Entry("Улучшить инструмент", new ItemStack(Items.ANVIL), 20, null),
            new Entry("Назад", new ItemStack(Items.ARROW), -2, null)
    ));

    public static final WheelMenu MAIN = new WheelMenu("Барсик", List.of(
            new Entry("Просьбы", new ItemStack(Items.WRITABLE_BOOK), -1, REQUESTS),
            new Entry("Охота", new ItemStack(Items.DIAMOND_SWORD), 1, null),
            new Entry("За мной", new ItemStack(Items.COMPASS), 2, null),
            new Entry("Гуляй", new ItemStack(Items.GRASS_BLOCK), 3, null),
            new Entry("Шахта", new ItemStack(Items.IRON_PICKAXE), 4, null),
            new Entry("Навыки", new ItemStack(Items.EXPERIENCE_BOTTLE), -1, SKILLS)
    ));
}
