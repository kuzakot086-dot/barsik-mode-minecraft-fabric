package dev.barsik.client;

import dev.barsik.entity.BarsikEntity;
import dev.barsik.entity.BarsikSkills;
import dev.barsik.entity.BarsikTools;
import dev.barsik.net.BarsikActionC2S;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import org.lwjgl.glfw.GLFW;

/**
 * Меню «Навыки и улучшения» на трёх страницах: Работа, Барсик, Скоро.
 * Очки навыков Барсик получает сам: запоминает то, что вы делаете рядом.
 */
public class BarsikSkillsScreen extends Screen {
    private static final int BG = 0xFF3B3631;
    private static final int BORDER = 0xFFB89B5E;
    private static final int ROW_BG = 0xFF4A443D;
    private static final int GOLD = 0xFFE8C27A;

    private static final String[] TOOL_NAMES = {"Дерево", "Камень", "Железо", "Алмаз", "Незерит"};
    private static final String[] PAGE_NAMES = {"Работа", "Барсик", "Скоро"};

    private static final int KIND_TOOLS = 0;
    private static final int KIND_SKILL = 1;
    private static final int KIND_LOCKED = 2;

    private record Row(int kind, BarsikSkills skill, String title, String desc, ItemStack icon) {
    }

    private final ItemStack[] toolIcons = {
            new ItemStack(Items.WOODEN_PICKAXE), new ItemStack(Items.STONE_PICKAXE),
            new ItemStack(Items.IRON_PICKAXE), new ItemStack(Items.DIAMOND_PICKAXE),
            new ItemStack(Items.NETHERITE_PICKAXE)
    };

    private final BarsikEntity barsik;
    private final Row[][] pages;
    private int page = 0;

    public BarsikSkillsScreen(BarsikEntity barsik) {
        super(Text.literal("Навыки"));
        this.barsik = barsik;
        this.pages = new Row[][]{
                {
                        new Row(KIND_TOOLS, null, "Инструменты", "Лучшие инструменты", new ItemStack(Items.IRON_PICKAXE)),
                        skillRow(BarsikSkills.CHOP),
                        skillRow(BarsikSkills.HARVEST),
                        skillRow(BarsikSkills.HUNT)
                },
                {
                        skillRow(BarsikSkills.BAG),
                        skillRow(BarsikSkills.HEALTH),
                        skillRow(BarsikSkills.SATIETY),
                        skillRow(BarsikSkills.SPEED)
                },
                {
                        locked("Крафт", "Сам крафтит вещи", Items.CRAFTING_TABLE),
                        locked("Рыбалка", "Рыбачит удочкой", Items.FISHING_ROD),
                        locked("Шахта", "Ночное зрение, руда", Items.TORCH)
                }
        };
    }

    private static Row skillRow(BarsikSkills s) {
        return new Row(KIND_SKILL, s, s.title, s.desc, new ItemStack(s.icon));
    }

    private static Row locked(String title, String desc, Item icon) {
        return new Row(KIND_LOCKED, null, title, desc, new ItemStack(icon));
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
        return Math.min(this.height - 16, 260);
    }

    private int px() {
        return (this.width - pw()) / 2;
    }

    private int py() {
        return (this.height - ph()) / 2;
    }

    private int rowH() {
        return (ph() - 54 - 34) / 4;
    }

    private int rowY(int i) {
        return py() + 50 + i * rowH();
    }

    private int zoneX() {
        return px() + 150;
    }

    /** Слот инструмента i (0..4) в строке инструментов: {x, y, w, h}. */
    private int[] toolSlot(int row, int i) {
        int zoneW = pw() - 20 - 150 - 6;
        int slotW = (zoneW - 4 * 4) / 5;
        return new int[]{zoneX() + i * (slotW + 4), rowY(row) + 3, slotW, rowH() - 10};
    }

    private int[] skillButton(int row) {
        int w = 84;
        return new int[]{px() + pw() - 16 - w, rowY(row) + (rowH() - 4 - 18) / 2, w, 18};
    }

    private int[] pointsBox() {
        return new int[]{px() + 10, py() + ph() - 28, 120, 20};
    }

    private int[] pager() {
        return new int[]{px() + 136, py() + ph() - 28, 120, 20};
    }

    private int[] closeButton() {
        return new int[]{px() + pw() - 10 - 90, py() + ph() - 28, 90, 20};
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

    private String skillBlockReason(BarsikSkills s) {
        int lvl = barsik.getSkill(s);
        if (lvl >= s.maxLevel()) return "Максимум";
        if (barsik.getLevel() < s.minLevel(lvl)) return "Нужен ур. " + s.minLevel(lvl);
        if (barsik.getPoints() < s.cost(lvl)) return "Нужно " + s.cost(lvl) + " ★";
        return null;
    }

    // ---------- отрисовка ----------

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        this.renderBackground(ctx, mouseX, mouseY, delta);

        int px = px(), py = py(), pw = pw(), ph = ph();
        box(ctx, px, py, pw, ph, BG, BORDER);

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
        String xpText = maxLevel ? "Максимальный уровень"
                : "Опыт: " + barsik.getXp() + " / " + BarsikEntity.xpNeeded(barsik.getLevel());
        ctx.drawCenteredTextWithShadow(this.textRenderer, Text.literal(xpText), px + pw / 2, barY + 9, 0xBBBBBB);

        // строки текущей страницы
        Row[] rows = pages[page];
        for (int i = 0; i < rows.length; i++) {
            Row row = rows[i];
            int ry = rowY(i);
            box(ctx, px + 10, ry, pw - 20, rowH() - 4, ROW_BG, 0xFF2A2622);
            ctx.drawItem(row.icon(), px + 16, ry + (rowH() - 4 - 16) / 2);
            ctx.drawText(this.textRenderer,
                    Text.literal((i + 1) + ". " + row.title().toUpperCase()).formatted(Formatting.GOLD, Formatting.BOLD),
                    px + 38, ry + 8, 0xFFFFFF, true);
            ctx.drawText(this.textRenderer, Text.literal(row.desc()), px + 38, ry + 20, 0xAAAAAA, false);

            switch (row.kind()) {
                case KIND_TOOLS -> renderTools(ctx, i, mouseX, mouseY);
                case KIND_SKILL -> renderSkill(ctx, i, row.skill(), mouseX, mouseY);
                default -> ctx.drawText(this.textRenderer, Text.literal("Закрыто • скоро"),
                        zoneX(), ry + (rowH() - 4 - 8) / 2, 0x888888, false);
            }
        }

        // низ: очки навыков, переключатель страниц, «Закрыть»
        int[] pts = pointsBox();
        box(ctx, pts[0], pts[1], pts[2], pts[3], 0xFF2A2622, BORDER);
        ctx.drawCenteredTextWithShadow(this.textRenderer,
                Text.literal("Очки: " + barsik.getPoints() + " ★"), pts[0] + pts[2] / 2, pts[1] + 6, GOLD);

        int[] pg = pager();
        box(ctx, pg[0], pg[1], pg[2], pg[3], 0xFF2A2622, BORDER);
        ctx.drawCenteredTextWithShadow(this.textRenderer,
                Text.literal("< " + PAGE_NAMES[page] + " " + (page + 1) + "/" + pages.length + " >"),
                pg[0] + pg[2] / 2, pg[1] + 6, 0xFFFFFF);

        int[] close = closeButton();
        box(ctx, close[0], close[1], close[2], close[3], inside(close, mouseX, mouseY) ? 0xFF7A6232 : 0xFF5A4A28, BORDER);
        ctx.drawCenteredTextWithShadow(this.textRenderer, Text.literal("Закрыть"), close[0] + close[2] / 2, close[1] + 6, 0xFFFFFF);
    }

    private void renderTools(DrawContext ctx, int row, int mouseX, int mouseY) {
        int tier = barsik.getToolTier();
        for (int i = 0; i < 5; i++) {
            int[] s = toolSlot(row, i);
            boolean bought = tier >= i + 1;
            boolean next = tier == i;
            String reason = next ? toolBlockReason() : null;

            int border = bought ? 0xFF4F9A4F : next ? (reason == null ? 0xFFE8C27A : 0xFF8A7A5A) : 0xFF2A2622;
            int fill = bought ? 0xFF2E4A2E : next ? 0xFF4A4030 : 0xFF2A2622;
            if (next && reason == null && inside(s, mouseX, mouseY)) fill = 0xFF665434;
            box(ctx, s[0], s[1], s[2], s[3], fill, border);

            ctx.drawItem(toolIcons[i], s[0] + (s[2] - 16) / 2, s[1] + 3);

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
            Text text = Text.literal(label);
            int tw = this.textRenderer.getWidth(text);
            ctx.drawText(this.textRenderer, text, s[0] + Math.max(1, (s[2] - tw) / 2), s[1] + s[3] - 11, color, false);
        }
    }

    private void renderSkill(DrawContext ctx, int row, BarsikSkills skill, int mouseX, int mouseY) {
        int lvl = barsik.getSkill(skill);
        int ry = rowY(row);
        int zx = zoneX();

        ctx.drawText(this.textRenderer, Text.literal("Ур. " + lvl + "/" + skill.maxLevel()), zx, ry + 5, GOLD, false);
        ctx.drawText(this.textRenderer, Text.literal(skill.valueText(lvl)), zx, ry + 16, 0xDDDDDD, false);

        int barW = skillButton(row)[0] - zx - 8;
        ctx.fill(zx, ry + 28, zx + barW, ry + 33, 0xFF1E1C19);
        ctx.fill(zx + 1, ry + 29, zx + 1 + (int) ((barW - 2) * lvl / (float) skill.maxLevel()), ry + 32, GOLD);

        int[] b = skillButton(row);
        String reason = skillBlockReason(skill);
        boolean ok = reason == null;
        box(ctx, b[0], b[1], b[2], b[3],
                ok ? (inside(b, mouseX, mouseY) ? 0xFF7A6232 : 0xFF5A4A28) : 0xFF3A3632, ok ? BORDER : 0xFF5A5248);
        String label = ok ? "Улучшить " + skill.cost(lvl) + " ★" : reason;
        ctx.drawCenteredTextWithShadow(this.textRenderer, Text.literal(label),
                b[0] + b[2] / 2, b[1] + 5, ok ? 0xFFFFFF : 0xAA9988);
    }

    // ---------- управление ----------

    private void send(int action) {
        ClientPlayNetworking.send(new BarsikActionC2S(barsik.getId(), action));
    }

    private void activateRow(int i) {
        if (i < 0 || i >= pages[page].length) return;
        Row row = pages[page][i];
        if (row.kind() == KIND_TOOLS) send(30);
        else if (row.kind() == KIND_SKILL) send(row.skill().action);
    }

    private void changePage(int delta) {
        page = (page + delta + pages.length) % pages.length;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0) {
            if (inside(closeButton(), mouseX, mouseY)) {
                this.close();
                return true;
            }
            int[] pg = pager();
            if (inside(pg, mouseX, mouseY)) {
                changePage(mouseX < pg[0] + pg[2] / 2.0 ? -1 : 1);
                return true;
            }
            Row[] rows = pages[page];
            for (int i = 0; i < rows.length; i++) {
                Row row = rows[i];
                if (row.kind() == KIND_TOOLS) {
                    int tier = barsik.getToolTier();
                    if (tier < BarsikTools.MAX_TIER && inside(toolSlot(i, tier), mouseX, mouseY)) {
                        send(30);
                        return true;
                    }
                } else if (row.kind() == KIND_SKILL && inside(skillButton(i), mouseX, mouseY)) {
                    send(row.skill().action);
                    return true;
                }
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode >= GLFW.GLFW_KEY_1 && keyCode <= GLFW.GLFW_KEY_4) {
            activateRow(keyCode - GLFW.GLFW_KEY_1);
            return true;
        }
        if (keyCode >= GLFW.GLFW_KEY_KP_1 && keyCode <= GLFW.GLFW_KEY_KP_4) {
            activateRow(keyCode - GLFW.GLFW_KEY_KP_1);
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_LEFT) {
            changePage(-1);
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_RIGHT) {
            changePage(1);
            return true;
        }
        if (BarsikClient.MENU_KEY != null && BarsikClient.MENU_KEY.matchesKey(keyCode, scanCode)) {
            this.close();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }
}
