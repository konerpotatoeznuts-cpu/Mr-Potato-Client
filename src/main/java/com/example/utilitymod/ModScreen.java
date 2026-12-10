package com.example.utilitymod;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

public class ModScreen extends Screen {

    // ---- Palette (ARGB) ----
    private static final int SHADOW       = 0x55000000;
    private static final int PANEL        = 0xFF141416;
    private static final int BORDER       = 0xFF2C2C32;
    private static final int ROW          = 0xFF1D1D21;
    private static final int ROW_HOVER    = 0xFF27272C;
    private static final int TEXT         = 0xFFF2F2F4;
    private static final int TEXT_OFF     = 0xFFC4C4CA;
    private static final int TEXT_DIM     = 0xFF8B8B94;
    private static final int TRACK_OFF    = 0xFF3A3A41;
    private static final int KNOB_OFF     = 0xFF9A9AA3;
    private static final int WHITE        = 0xFFFFFFFF;

    // ---- Layout (two columns of toggles, slider underneath) ----
    private static final int PAD          = 10;
    private static final int COL_W        = 170;
    private static final int COL_GAP      = 6;
    private static final int ROWS_PER_COL = 5;
    private static final int PANEL_W      = PAD * 2 + COL_W * 2 + COL_GAP;
    private static final int HEADER_H     = 34;
    private static final int ROW_H        = 22;
    private static final int SLIDER_H     = 30;
    private static final int GAP          = 4;
    private static final int FOOTER_H     = 46;

    private static final String DEFAULT_HINT = "Right Shift to open  |  Esc to close";

    private record Toggle(String name, String desc, BooleanSupplier get, Consumer<Boolean> set) { }

    /** Invisible slider that handles dragging. The drawing happens in extractRenderState. */
    private static class AngleSlider extends AbstractSliderButton {
        AngleSlider(int x, int y, int w, int h) {
            super(x, y, w, h, Component.empty(), (UtilityMod.displaceAngle + 180.0) / 360.0);
        }

        @Override
        protected void updateMessage() {
            this.setMessage(Component.literal("Angle: " + UtilityMod.displaceAngle));
        }

        @Override
        protected void applyValue() {
            double raw = this.value * 360.0 - 180.0;
            int snapped = (int) (Math.round(raw / 5.0) * 5);
            UtilityMod.displaceAngle = Math.max(-180, Math.min(180, snapped));
        }
    }

    private final List<Toggle> toggles = new ArrayList<>();
    private final List<Button> hitboxes = new ArrayList<>();
    private AngleSlider slider;
    private Button modeButton;
    private Button closeButton;
    private Button cosmeticsButton;
    private int panelX;
    private int panelY;
    private int panelH;

    public ModScreen() {
        super(Component.literal("Utility Mod"));
        toggles.add(new Toggle("Killaura", "Auto-attack nearby targets",
                () -> UtilityMod.killaura, v -> UtilityMod.killaura = v));
        toggles.add(new Toggle("Reach", "Extend your hit range to 5 blocks",
                () -> UtilityMod.reach, v -> UtilityMod.reach = v));
        toggles.add(new Toggle("Aimbot", "Aim at targets while attacking",
                () -> UtilityMod.aimbot, v -> UtilityMod.aimbot = v));
        toggles.add(new Toggle("Crits", "Killaura only hits while falling",
                () -> UtilityMod.crits, v -> UtilityMod.crits = v));
        toggles.add(new Toggle("Shield Breaker", "Killaura swaps to an axe vs shields",
                () -> UtilityMod.shieldBreaker, v -> UtilityMod.shieldBreaker = v));
        toggles.add(new Toggle("Auto Mace", "Mace smash after a long fall",
                () -> UtilityMod.autoMace, v -> UtilityMod.autoMace = v));
        toggles.add(new Toggle("Auto Stunslam", "Axe the shield, then mace slam",
                () -> UtilityMod.stunSlam, v -> UtilityMod.stunSlam = v));
        toggles.add(new Toggle("Knockback Displacement", "Redirect knockback on every hit",
                () -> UtilityMod.displacement, v -> UtilityMod.displacement = v));
        toggles.add(new Toggle("Clutch", "Saves you from fall damage and the void",
                () -> UtilityMod.clutch, v -> UtilityMod.clutch = v));
        // The "Clutch mode" button takes the last slot (index 9), right under Clutch.
    }

    private int colX(int i) {
        return panelX + PAD + (i / ROWS_PER_COL) * (COL_W + COL_GAP);
    }

    private int rowY(int i) {
        return panelY + HEADER_H + (i % ROWS_PER_COL) * (ROW_H + GAP);
    }

    private int sliderY() {
        return panelY + HEADER_H + ROWS_PER_COL * (ROW_H + GAP);
    }

    private int closeY() {
        return sliderY() + SLIDER_H + GAP + 4;
    }

    @Override
    protected void init() {
        hitboxes.clear();
        int fullW = PANEL_W - PAD * 2;
        panelH = HEADER_H + ROWS_PER_COL * (ROW_H + GAP) + SLIDER_H + GAP + FOOTER_H;
        panelX = (this.width - PANEL_W) / 2;
        panelY = (this.height - panelH) / 2;

        // Invisible click targets. The pretty drawing happens in extractRenderState.
        for (int i = 0; i < toggles.size(); i++) {
            Toggle t = toggles.get(i);
            Button b = Button.builder(Component.literal(t.name()),
                    btn -> t.set().accept(!t.get().getAsBoolean()))
                    .bounds(colX(i), rowY(i), COL_W, ROW_H).build();
            hitboxes.add(b);
            this.addRenderableWidget(b);
        }

        int mi = toggles.size();
        modeButton = Button.builder(Component.literal("Clutch mode"),
                btn -> Clutch.mode = (Clutch.mode + 1) % Clutch.MODE_NAMES.length)
                .bounds(colX(mi), rowY(mi), COL_W, ROW_H).build();
        this.addRenderableWidget(modeButton);

        slider = new AngleSlider(panelX + PAD, sliderY(), fullW, SLIDER_H);
        this.addRenderableWidget(slider);

        int halfW = (fullW - 6) / 2;
        closeButton = Button.builder(Component.literal("Close"), btn -> this.onClose())
                .bounds(panelX + PAD, closeY(), halfW, 20).build();
        this.addRenderableWidget(closeButton);
        cosmeticsButton = Button.builder(Component.literal("Cosmetics"),
                btn -> this.minecraft.gui.setScreen(new CosmeticsScreen(this)))
                .bounds(panelX + PAD + halfW + 6, closeY(), halfW, 20).build();
        this.addRenderableWidget(cosmeticsButton);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        super.extractRenderState(g, mouseX, mouseY, delta);

        int fullW = PANEL_W - PAD * 2;

        // Panel: shadow, body, border, top accent bar
        rounded(g, panelX - 3, panelY - 2, panelX + PANEL_W + 3, panelY + panelH + 4, SHADOW);
        g.fill(panelX, panelY, panelX + PANEL_W, panelY + panelH, PANEL);
        g.outline(panelX, panelY, PANEL_W, panelH, BORDER);
        g.fill(panelX, panelY, panelX + PANEL_W, panelY + 2, Cosmetics.accent());

        // Header
        g.text(this.font, "UTILITY MOD", panelX + PAD, panelY + 11, Cosmetics.accent(), true);
        int active = 0;
        for (Toggle t : toggles) {
            if (t.get().getAsBoolean()) {
                active++;
            }
        }
        String count = active + "/" + toggles.size() + " active";
        g.text(this.font, count, panelX + PANEL_W - PAD - this.font.width(count), panelY + 11, TEXT_DIM, false);
        g.fill(panelX + PAD, panelY + HEADER_H - 8, panelX + PANEL_W - PAD, panelY + HEADER_H - 7, BORDER);

        // Toggle rows
        String hint = DEFAULT_HINT;
        for (int i = 0; i < toggles.size(); i++) {
            Toggle t = toggles.get(i);
            boolean on = t.get().getAsBoolean();
            boolean hovered = hitboxes.get(i).isHovered();
            int x = colX(i);
            int y = rowY(i);

            g.fill(x, y, x + COL_W, y + ROW_H, hovered ? ROW_HOVER : ROW);
            if (hovered) {
                g.outline(x, y, COL_W, ROW_H, Cosmetics.accentDark());
                hint = t.name() + ": " + t.desc();
            }
            if (on) {
                g.fill(x, y, x + 3, y + ROW_H, Cosmetics.accent());
            }

            g.text(this.font, t.name(), x + 11, y + 7, on ? TEXT : TEXT_OFF, false);

            // Toggle switch
            int pillW = 22;
            int pillH = 10;
            int px = x + COL_W - pillW - 7;
            int py = y + (ROW_H - pillH) / 2;
            rounded(g, px, py, px + pillW, py + pillH, on ? Cosmetics.accent() : TRACK_OFF);
            int kx = on ? px + pillW - 9 : px + 2;
            g.fill(kx, py + 2, kx + 7, py + pillH - 2, on ? WHITE : KNOB_OFF);
        }

        // Clutch mode selector (click to cycle)
        {
            int mi = toggles.size();
            int x = colX(mi);
            int y = rowY(mi);
            boolean hovered = modeButton.isHovered();
            boolean on = UtilityMod.clutch;
            g.fill(x, y, x + COL_W, y + ROW_H, hovered ? ROW_HOVER : ROW);
            if (hovered) {
                g.outline(x, y, COL_W, ROW_H, Cosmetics.accentDark());
                hint = "Click to change clutch type. Auto uses whatever you are carrying.";
            }
            if (on) {
                g.fill(x, y, x + 3, y + ROW_H, Cosmetics.accent());
            }
            g.text(this.font, "Clutch mode", x + 11, y + 7, on ? TEXT : TEXT_OFF, false);
            String value = Clutch.MODE_NAMES[Clutch.mode];
            g.text(this.font, value, x + COL_W - 9 - this.font.width(value), y + 7, Cosmetics.accentLight(), false);
        }

        drawSlider(g, fullW);
        if (slider.isHovered()) {
            hint = "Knockback direction: 180 pulls enemies to you, 90 sends them right, -90 left";
        }

        // Footer buttons: Close (filled) and Cosmetics (outlined)
        int cy = closeY();
        int cx = panelX + PAD;
        int halfW = (fullW - 6) / 2;
        boolean closeHover = closeButton.isHovered();
        rounded(g, cx, cy, cx + halfW, cy + 20, closeHover ? Cosmetics.accentLight() : Cosmetics.accent());
        centered(g, "Close", cx + halfW / 2, cy + 6, Cosmetics.onAccent());

        int ox = cx + halfW + 6;
        boolean cosHover = cosmeticsButton.isHovered();
        g.fill(ox, cy, ox + halfW, cy + 20, cosHover ? ROW_HOVER : ROW);
        g.outline(ox, cy, halfW, 20, cosHover ? Cosmetics.accentLight() : Cosmetics.accent());
        centered(g, "Cosmetics", ox + halfW / 2, cy + 6, TEXT);
        if (cosHover) {
            hint = "Trail, hit effects, hat, wings and GUI colors";
        }

        // Hint line (shows what the hovered module does)
        centered(g, hint, panelX + PANEL_W / 2, cy + 28, TEXT_DIM);
    }

    private void drawSlider(GuiGraphicsExtractor g, int fullW) {
        boolean on = UtilityMod.displacement;
        boolean hovered = slider.isHovered();
        int angle = UtilityMod.displaceAngle;
        int x = panelX + PAD;
        int y = sliderY();

        g.fill(x, y, x + fullW, y + SLIDER_H, hovered ? ROW_HOVER : ROW);
        if (hovered) {
            g.outline(x, y, fullW, SLIDER_H, Cosmetics.accentDark());
        }
        if (on) {
            g.fill(x, y, x + 3, y + SLIDER_H, Cosmetics.accent());
        }

        g.text(this.font, "Knockback direction", x + 11, y + 5, on ? TEXT : TEXT_OFF, false);
        String value = angle + "\u00B0  " + angleHint(angle);
        g.text(this.font, value, x + fullW - 9 - this.font.width(value), y + 5, on ? Cosmetics.accentLight() : TEXT_DIM, false);

        // Track lines up with how the slider maps the mouse (4px inset each side)
        int tx1 = x + 4;
        int tx2 = x + fullW - 4;
        int ty = y + 20;
        int mid = (tx1 + tx2) / 2;
        int kx = tx1 + (int) Math.round((angle + 180) / 360.0 * (tx2 - tx1));

        g.fill(tx1, ty, tx2, ty + 3, TRACK_OFF);
        g.fill(Math.min(mid, kx), ty, Math.max(mid, kx), ty + 3, on ? Cosmetics.accent() : KNOB_OFF);
        g.fill(mid, ty - 2, mid + 1, ty + 5, TEXT_DIM);
        g.fill(kx - 2, ty - 3, kx + 3, ty + 6, on ? WHITE : KNOB_OFF);
    }

    private static String angleHint(int angle) {
        if (angle == 0) {
            return "normal";
        }
        if (Math.abs(angle) == 180) {
            return "toward you";
        }
        if (angle == 90) {
            return "to your right";
        }
        if (angle == -90) {
            return "to your left";
        }
        return angle > 0 ? "right-ish" : "left-ish";
    }

    private void centered(GuiGraphicsExtractor g, String s, int cx, int y, int color) {
        g.text(this.font, s, cx - this.font.width(s) / 2, y, color, false);
    }

    /** Rectangle with 1px chamfered corners. */
    private static void rounded(GuiGraphicsExtractor g, int x1, int y1, int x2, int y2, int color) {
        g.fill(x1 + 1, y1, x2 - 1, y2, color);
        g.fill(x1, y1 + 1, x2, y2 - 1, color);
    }
}
