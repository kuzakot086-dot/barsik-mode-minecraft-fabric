package dev.barsik.client;

import java.util.List;
import net.minecraft.item.ItemStack;

/**
 * Описание колеса. Entry.action: >=0 отправить серверу; -1 открыть подменю (sub); -2 назад.
 */
public record WheelMenu(String title, List<Entry> entries) {
    public record Entry(String name, ItemStack icon, int action, WheelMenu sub) {
    }
}
