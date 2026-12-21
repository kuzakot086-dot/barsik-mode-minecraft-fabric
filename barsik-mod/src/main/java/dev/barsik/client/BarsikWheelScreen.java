package dev.barsik.client;

import dev.barsik.client.WheelMenu.Entry;
import dev.barsik.entity.BarsikEntity;
import dev.barsik.entity.BarsikTools;
import dev.barsik.net.BarsikActionC2S;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

/**
 * Колесо с N секторами (N = число пунктов меню). Выбор мышкой или цифрами 1..N.
 * Границы секторов начинаются сверху: первый сектор слева от вертикали, дальше по часовой.
 */
public class BarsikWheelScreen extends Screen {
    private static final int OUTER = 115;
    private static final int INNER = 46;

    private static final int COLOR_SECTOR = 0xFF4A4642;
    private static final int COLOR_HOVER = 0xFFC9A044;
    private static final int COLOR_GAP = 0xFF1E1C19;
    private static final int COLOR_BORDER = 0xFF8A7A5A;
    private static final int COLOR_CENTER = 0xFF35322E;
    private static final int COLOR_CENTER_HOVER = 0xFF4A453F;

    private final BarsikEntity barsik;
    private final WheelMenu menu;
    @Nullable
    private final WheelMenu parent;
    private final int n;
    private final double w; // угол одного сектора в градусах

    public BarsikWheelScreen(BarsikEntity barsik, WheelMenu menu, @Nullable WheelMenu parent) {
        super(Text.literal("Барсик"));
        this.barsik = barsik;
        this.menu = menu;
        this.parent = parent;
        this.n = menu.entries().size();
        this.w = 360.0 / n;
    }

    @Override
    public boolean shouldPause() {
        return false;
    }

    @Override
    public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) {
        context.fill(0, 0, this.width, this.height, 0x66000000);
    }

    private double angleOf(double dx, double dy) {
        double a = Math.toDegrees(Math.atan2(dx, -dy));
        if (a < 0) a += 360;
        return a;
    }

    private int sectorOf(double dx, double dy) {
        double shifted = (angleOf(dx, dy) + w) % 360;
        return Math.min(n - 1, (int) (shifted / w));
    }

    private int hoveredSector(double mx, double my) {
        double dx = mx - this.width / 2.0;
        double dy = my - this.height / 2.0;
        double d = Math.sqrt(dx * dx + dy * dy);
        if (d < INNER || d > OUTER) return -1;
        return sectorOf(dx, dy);
    }

    private boolean inCenter(double mx, double my) {
        double dx = mx - this.width / 2.0;
        double dy = my - this.height / 2.0;
        return Math.sqrt(dx * dx + dy * dy) < INNER;
    }

    private int colorAt(int x, int y, int hover, boolean centerHover) {
        double d = Math.sqrt((double) x * x + (double) y * y);
        if (d > OUTER) return 0;
        if (d > OUTER - 3 || (d > INNER - 2 && d < INNER + 2)) return COLOR_BORDER;
        if (d < INNER) return centerHover ? COLOR_CENTER_HOVER : COLOR_CENTER;

        double shifted = (angleOf(x, y) + w) % 360;
        double mod = shifted % w;
        double edgeDeg = Math.min(mod, w - mod);
        if (Math.toRadians(edgeDeg) * d < 2.0) return COLOR_GAP;

        int sector = Math.min(n - 1, (int) (shifted / w));
        return sector == hover ? COLOR_HOVER : COLOR_SECTOR;
    }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        this.renderBackground(ctx, mouseX, mouseY, delta);

        int cx = this.width / 2;
        int cy = this.height / 2;
        int hover = hoveredSector(mouseX, mouseY);
        boolean centerHover = inCenter(mouseX, mouseY);

        for (int y = -OUTER; y <= OUTER; y += 2) {
            int half = (int) Math.sqrt((double) OUTER * OUTER - (double) y * y);
            int runStart = -half;
            int runColor = colorAt(runStart, y, hover, centerHover);
            for (int x = -half + 2; x <= half; x += 2) {
                int c = colorAt(x, y, hover, centerHover);
                if (c != runColor) {
                    if (runColor != 0) ctx.fill(cx + runStart, cy + y, cx + x, cy + y + 2, runColor);
                    runStart = x;
                    runColor = c;
                }
            }
            if (runColor != 0) ctx.fill(cx + runStart, cy + y, cx + half + 1, cy + y + 2, runColor);
        }

        // иконки и подписи
        for (int k = 0; k < n; k++) {
            Entry e = menu.entries().get(k);
            double ang = Math.toRadians((k - 0.5) * w);
            int ix = cx + (int) (Math.sin(ang) * 80);
            int iy = cy - (int) (Math.cos(ang) * 80);
            ctx.drawItem(e.icon(), ix - 8, iy - 18);
            ctx.drawCenteredTextWithShadow(this.textRenderer, Text.literal((k + 1) + " " + e.name()), ix, iy + 4, 0xFFFFFF);
        }

        // заголовок меню над колесом
        ctx.drawCenteredTextWithShadow(this.textRenderer,
                Text.literal(menu.title()).formatted(Formatting.GOLD, Formatting.BOLD), cx, cy - OUTER - 14, 0xFFFFFF);

        // центр: имя и состояние
        ctx.drawCenteredTextWithShadow(this.textRenderer,
                Text.literal("БАРСИК").formatted(Formatting.GOLD, Formatting.BOLD), cx, cy - 26, 0xFFFFFF);
        ctx.drawCenteredTextWithShadow(this.textRenderer,
                Text.literal("HP " + (int) barsik.getHealth() + "/" + (int) barsik.getMaxHealth()), cx, cy - 15, 0xFF6B6B);
        ctx.drawCenteredTextWithShadow(this.textRenderer,
                Text.literal("Сыт " + (int) barsik.getFood() + "/" + (int) BarsikEntity.FOOD_MAX), cx, cy - 4, 0xE8C27A);
        ctx.drawCenteredTextWithShadow(this.textRenderer,
                Text.literal("Ур. " + barsik.getLevel() + " | " + BarsikTools.shortName(barsik.getToolTier())), cx, cy + 7, 0x9FD3FF);
        ctx.drawCenteredTextWithShadow(this.textRenderer,
                Text.literal("[клик: сумка]").formatted(Formatting.GRAY), cx, cy + 19, 0xAAAAAA);
    }

    private void send(int action) {
        ClientPlayNetworking.send(new BarsikActionC2S(barsik.getId(), action));
    }

    private void choose(int sector) {
        if (sector < 0 || sector >= n) return;
        Entry e = menu.entries().get(sector);
        if (e.sub() != null) {
            this.client.setScreen(new BarsikWheelScreen(barsik, e.sub(), menu));
        } else if (e.action() == -3) {
            this.client.setScreen(new BarsikSkillsScreen(barsik));
        } else if (e.action() == -2) {
            if (parent != null) {
                this.client.setScreen(new BarsikWheelScreen(barsik, parent, null));
            } else {
                this.close();
            }
        } else {
            send(e.action());
            this.close();
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0) {
            int s = hoveredSector(mouseX, mouseY);
            if (s >= 0) {
                choose(s);
                return true;
            }
            if (inCenter(mouseX, mouseY)) {
                send(99); // открыть инвентарь Барсика
                this.close();
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode >= GLFW.GLFW_KEY_1 && keyCode < GLFW.GLFW_KEY_1 + n) {
            choose(keyCode - GLFW.GLFW_KEY_1);
            return true;
        }
        if (keyCode >= GLFW.GLFW_KEY_KP_1 && keyCode < GLFW.GLFW_KEY_KP_1 + n) {
            choose(keyCode - GLFW.GLFW_KEY_KP_1);
            return true;
        }
        if (BarsikClient.MENU_KEY != null && BarsikClient.MENU_KEY.matchesKey(keyCode, scanCode)) {
            this.close();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }
}
