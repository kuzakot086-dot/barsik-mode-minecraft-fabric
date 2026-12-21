package dev.barsik.client;

import dev.barsik.entity.BarsikEntity;
import dev.barsik.entity.BarsikTools;
import dev.barsik.net.BarsikActionC2S;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import org.lwjgl.glfw.GLFW;

/**
 * Меню «Навыки и улучшения». Очки навыков Барсик получает сам: запоминает то, что вы делаете рядом.
 * Строка 1 «Инструменты» и строка 4 «Урожай» работают; Крафт, Рыбалка и Шахта пока закрыты.
 */
public class BarsikSkillsScreen extends Screen {
    private static final int BG = 0xFF3B3631;
    private static final int BORDER = 0xFFB89B5E;
    private static final int ROW_BG = 0xFF4A443D;
    private static final int GOLD = 0xFFE8C27A;

    private static final String[] TOOL_NAMES = {"Дерево", "Камень", "Железо", "Алмаз", "Незерит"};
    private final ItemStack[] toolIcons = {
            new ItemStack(Items.WOODEN_PICKAXE), new ItemStack(Items.STONE_PICKAXE),
            new ItemStack(Items.IRON_PICKAXE), new ItemStack(Items.DIAMOND_PICKAXE),
            new ItemStack(Items.NETHERITE_PICKAXE)
    };
    private final ItemStack[] rowIcons = {
            new ItemStack(Items.IRON_PICKAXE), new ItemStack(Items.CRAFTING_TABLE),
            new ItemStack(Items.FISHING_ROD), new ItemStack(Items.WHEAT), new ItemStack(Items.TORCH)
    };
    private static final String[] ROW_NAMES = {"1. ИНСТРУМЕНТЫ", "2. КРАФТ", "3. РЫБАЛКА", "4. УРОЖАЙ", "5. ШАХТА"};
    private static final String[] ROW_DESC = {"Лучшие инструменты", "Сам крафтит вещи", "Рыбачит удочкой", "Собирает и сажает", "Ночное зрение, руда"};

    private final BarsikEntity barsik;

    public BarsikSkillsScreen(BarsikEntity barsik) {
        super(Text.literal("Навыки"));
        this.barsik = barsik;
    }

    @Override
    public boolean shouldPause() {
        return false;
    }

    @Override
    public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) {
        context.fill(0, 0, this.width, this.height, 0x88000000);
    }

    // ---------- раскладка ----------

    private int pw() {
        return Math.min(this.width - 16, 400);
    }

    private int ph() {
        return Math.min(this.height - 16, 270);
    }

    private int px() {
        return (this.width - pw()) / 2;
    }

    private int py() {
        return (this.height - ph()) / 2;
    }

    private int rowH() {
        return (ph() - 54 - 34) / 5;
    }

    private int rowY(int i) {
        return py() + 50 + i * rowH();
    }

    /** Прямоугольник слота инструмента i (0..4): {x, y, w, h}. */
    private int[] toolSlot(int i) {
        int zoneX = px() + 10 + 150;
        int zoneW = pw() - 20 - 150 - 6;
        int slotW = (zoneW - 4 * 4) / 5;
        int x = zoneX + i * (slotW + 4);
        return new int[]{x, rowY(0) + 3, slotW, rowH() - 8};
    }

    private int[] harvestButton() {
        int w = 84;
        return new int[]{px() + pw() - 10 - 6 - w, rowY(3) + (rowH() - 4 - 18) / 2 + 1, w, 18};
    }

    private int[] closeButton() {
        return new int[]{px() + pw() / 2 + 6, py() + ph() - 28, 96, 20};
    }

    private static boolean inside(int[] r, double mx, double my) {
        return mx >= r[0] && mx < r[0] + r[2] && my >= r[1] && my < r[1] + r[3];
    }

    private void box(DrawContext ctx, int x, int y, int w, int h, int fill, int border) {
        ctx.fill(x, y, x + w, y + h, border);
        ctx.fill(x + 1, y + 1, x + w - 1, y + h - 1, fill);
    }

    // ---------- состояние улучшений ----------

    /** null = можно улучшить, иначе причина, почему нельзя. */
    private String toolBlockReason() {
        int next = barsik.getToolTier() + 1;
        if (next > BarsikTools.MAX_TIER) return "Максимум";
        if (barsik.getLevel() < BarsikTools.toolMinLevel(next)) return "Нужен ур. " + BarsikTools.toolMinLevel(next);
        if (barsik.getPoints() < BarsikTools.toolCost(next)) return "Нужно " + BarsikTools.toolCost(next) + " ★";
        return null;
    }

    private String harvestBlockReason() {
        int lvl = barsik.getHarvestLevel();
        if (lvl >= BarsikTools.HARVEST_MAX) return "Максимум";
        if (barsik.getLevel() < BarsikTools.harvestMinLevel(lvl)) return "Нужен ур. " + BarsikTools.harvestMinLevel(lvl);
        if (barsik.getPoints() < BarsikTools.harvestCost(lvl)) return "Нужно " + BarsikTools.harvestCost(lvl) + " ★";
        return null;
    }

    // ---------- отрисовка ----------

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        this.renderBackground(ctx, mouseX, mouseY, delta);

        int px = px(), py = py(), pw = pw(), ph = ph();
        box(ctx, px, py, pw, ph, BG, BORDER);

        // заголовок
        ctx.drawCenteredTextWithShadow(this.textRenderer,
                Text.literal("НАВЫКИ И УЛУЧШЕНИЯ").formatted(Formatting.GOLD, Formatting.BOLD), px + pw / 2, py + 8, 0xFFFFFF);
        ctx.drawCenteredTextWithShadow(this.textRenderer,
                Text.literal("Помощник Барсик • Уровень " + barsik.getLevel() + " из " + BarsikEntity.MAX_LEVEL),
                px + pw / 2, py + 21, 0xDDDDDD);

        // полоса опыта
        int barX = px + 30, barW = pw - 60, barY = py + 35;
        ctx.fill(barX, barY, barX + barW, barY + 7, 0xFF1E1C19);
        boolean maxLevel = barsik.getLevel() >= BarsikEntity.MAX_LEVEL;
        float frac = maxLevel ? 1.0f : Math.min(1.0f, barsik.getXp() / (float) BarsikEntity.xpNeeded(barsik.getLevel()));
        ctx.fill(barX + 1, barY + 1, barX + 1 + (int) ((barW - 2) * frac), barY + 6, GOLD);
        String xpText = maxLevel ? "Максимальный уровень" : "Опыт: " + barsik.getXp() + " / " + BarsikEntity.xpNeeded(barsik.getLevel());
        ctx.drawCenteredTextWithShadow(this.textRenderer, Text.literal(xpText), px + pw / 2, barY + 9, 0xBBBBBB);

        // строки навыков
        for (int i = 0; i < 5; i++) {
            int ry = rowY(i);
            box(ctx, px + 10, ry, pw - 20, rowH() - 4, ROW_BG, 0xFF2A2622);
            ctx.drawItem(rowIcons[i], px + 16, ry + (rowH() - 4 - 16) / 2);
            ctx.drawText(this.textRenderer, Text.literal(ROW_NAMES[i]).formatted(Formatting.GOLD, Formatting.BOLD),
                    px + 38, ry + 6, 0xFFFFFF, true);
            ctx.drawText(this.textRenderer, Text.literal(ROW_DESC[i]), px + 38, ry + 17, 0xAAAAAA, false);
        }

        renderToolRow(ctx, mouseX, mouseY);
        renderHarvestRow(ctx, mouseX, mouseY);
        for (int i : new int[]{1, 2, 4}) {
            int ry = rowY(i);
            ctx.drawText(this.textRenderer, Text.literal("Закрыто • скоро"), px + 10 + 150, ry + (rowH() - 4 - 8) / 2, 0x888888, false);
        }

        // низ: очки навыков и «Закрыть»
        int by = py + ph - 28;
        box(ctx, px + pw / 2 - 6 - 130, by, 130, 20, 0xFF2A2622, BORDER);
        ctx.drawCenteredTextWithShadow(this.textRenderer,
                Text.literal("Очки навыков: " + barsik.getPoints() + " ★"), px + pw / 2 - 6 - 65, by + 6, GOLD);
        int[] close = closeButton();
        box(ctx, close[0], close[1], close[2], close[3], inside(close, mouseX, mouseY) ? 0xFF7A6232 : 0xFF5A4A28, BORDER);
        ctx.drawCenteredTextWithShadow(this.textRenderer, Text.literal("Закрыть"), close[0] + close[2] / 2, close[1] + 6, 0xFFFFFF);
    }

    private void renderToolRow(DrawContext ctx, int mouseX, int mouseY) {
        int tier = barsik.getToolTier();
        for (int i = 0; i < 5; i++) {
            int[] s = toolSlot(i);
            boolean bought = tier >= i + 1;
            boolean next = tier == i;
            String reason = next ? toolBlockReason() : null;

            int border = bought ? 0xFF4F9A4F : next ? (reason == null ? 0xFFE8C27A : 0xFF8A7A5A) : 0xFF2A2622;
            int fill = bought ? 0xFF2E4A2E : next ? 0xFF4A4030 : 0xFF2A2622;
            if (next && reason == null && inside(s, mouseX, mouseY)) fill = 0xFF665434;
            box(ctx, s[0], s[1], s[2], s[3], fill, border);

            ctx.drawItem(toolIcons[i], s[0] + (s[2] - 16) / 2, s[1] + 2);

            String label;
            int color;
            if (bought) {
                label = "готово";
                color = 0x66DD66;
            } else if (next) {
                label = reason == null ? "Улучшить" : reason;
                color = reason == null ? 0xFFE08A : 0xCC7777;
            } else {
                label = TOOL_NAMES[i];
                color = 0x777777;
            }
            // подпись должна влезть в слот: уменьшаем при необходимости
            Text text = Text.literal(label);
            int tw = this.textRenderer.getWidth(text);
            ctx.drawText(this.textRenderer, text, s[0] + Math.max(1, (s[2] - tw) / 2), s[1] + s[3] - 10, color, false);
        }
    }

    private void renderHarvestRow(DrawContext ctx, int mouseX, int mouseY) {
        int lvl = barsik.getHarvestLevel();
        int ry = rowY(3);
        int zoneX = px() + 10 + 150;
        ctx.drawText(this.textRenderer,
                Text.literal("[Ур. " + lvl + "/" + BarsikTools.HARVEST_MAX + "] Радиус: " + BarsikTools.harvestRadius(lvl) + " бл."),
                zoneX, ry + 5, GOLD, false);

        int barW = harvestButton()[0] - zoneX - 8;
        ctx.fill(zoneX, ry + 18, zoneX + barW, ry + 24, 0xFF1E1C19);
        ctx.fill(zoneX + 1, ry + 19, zoneX + 1 + (int) ((barW - 2) * lvl / (float) BarsikTools.HARVEST_MAX), ry + 23, GOLD);

        int[] b = harvestButton();
        String reason = harvestBlockReason();
        boolean ok = reason == null;
        box(ctx, b[0], b[1], b[2], b[3], ok ? (inside(b, mouseX, mouseY) ? 0xFF7A6232 : 0xFF5A4A28) : 0xFF3A3632, ok ? BORDER : 0xFF5A5248);
        ctx.drawCenteredTextWithShadow(this.textRenderer,
                Text.literal(ok ? "Улучшить" : reason), b[0] + b[2] / 2, b[1] + 5, ok ? 0xFFFFFF : 0xAA9988);
    }

    // ---------- управление ----------

    private void send(int action) {
        ClientPlayNetworking.send(new BarsikActionC2S(barsik.getId(), action));
    }

    private void tryUpgradeTool() {
        send(30);
    }

    private void tryUpgradeHarvest() {
        send(31);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0) {
            if (inside(closeButton(), mouseX, mouseY)) {
                this.close();
                return true;
            }
            int tier = barsik.getToolTier();
            if (tier < BarsikTools.MAX_TIER && inside(toolSlot(tier), mouseX, mouseY)) {
                tryUpgradeTool();
                return true;
            }
            if (inside(harvestButton(), mouseX, mouseY)) {
                tryUpgradeHarvest();
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_1 || keyCode == GLFW.GLFW_KEY_KP_1) {
            tryUpgradeTool();
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_4 || keyCode == GLFW.GLFW_KEY_KP_4) {
            tryUpgradeHarvest();
            return true;
        }
        if (BarsikClient.MENU_KEY != null && BarsikClient.MENU_KEY.matchesKey(keyCode, scanCode)) {
            this.close();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }
}
