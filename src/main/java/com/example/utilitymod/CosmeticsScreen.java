package com.example.utilitymod;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Cosmetics settings: particles, hat, wings and colors. Opened from the main menu. */
public class CosmeticsScreen extends Screen {

    // ---- Palette (ARGB). The accent color comes from Cosmetics. ----
    private static final int SHADOW    = 0x55000000;
    private static final int PANEL     = 0xFF141416;
    private static final int BORDER    = 0xFF2C2C32;
    private static final int ROW       = 0xFF1D1D21;
    private static final int ROW_HOVER = 0xFF27272C;
    private static final int TEXT      = 0xFFF2F2F4;
    private static final int TEXT_OFF  = 0xFFC4C4CA;
    private static final int TEXT_DIM  = 0xFF8B8B94;
    private static final int TRACK_OFF = 0xFF3A3A41;
    private static final int KNOB_OFF  = 0xFF9A9AA3;
    private static final int WHITE     = 0xFFFFFFFF;

    // ---- Layout ----
    private static final int PAD      = 10;
    private static final int COL_W    = 170;
    private static final int COL_GAP  = 6;
    private static final int PANEL_W  = PAD * 2 + COL_W * 2 + COL_GAP;
    private static final int HEADER_H = 34;
    private static final int ROW_H    = 20;
    private static final int GAP      = 3;
    private static final int FOOTER_H = 46;
    private static final int MAX_ROWS = 10;

    private static final String DEFAULT_HINT = "Cosmetics are client-side: only you can see them";

    private static final int KIND_TOGGLE = 0;
    private static final int KIND_CYCLE = 1;
    private static final int KIND_SLIDER = 2;

    private static final class Row {
        final int kind;
        final String name;
        final String hint;
        // toggle
        BooleanSupplier on;
        Consumer<Boolean> setOn;
        // cycle
        Supplier<String> value;
        Runnable next;
        IntSupplier swatch;
        // slider
        int min;
        int max;
        int tint;
        IntSupplier get;
        IntConsumer set;

        AbstractWidget widget;

        Row(int kind, String name, String hint) {
            this.kind = kind;
            this.name = name;
            this.hint = hint;
        }
    }

    private static Row toggle(String name, String hint, BooleanSupplier on, Consumer<Boolean> setOn) {
        Row r = new Row(KIND_TOGGLE, name, hint);
        r.on = on;
        r.setOn = setOn;
        return r;
    }

    private static Row cycle(String name, String hint, Supplier<String> value, Runnable next, IntSupplier swatch) {
        Row r = new Row(KIND_CYCLE, name, hint);
        r.value = value;
        r.next = next;
        r.swatch = swatch;
        return r;
    }

    private static Row slider(String name, String hint, int min, int max, int tint, IntSupplier get, IntConsumer set) {
        Row r = new Row(KIND_SLIDER, name, hint);
        r.min = min;
        r.max = max;
        r.tint = tint;
        r.get = get;
        r.set = set;
        return r;
    }

    /** Invisible slider that handles dragging. The drawing happens in extractRenderState. */
    private static final class ValueSlider extends AbstractSliderButton {
        private final int min;
        private final int max;
        private final IntConsumer set;

        ValueSlider(int x, int y, int w, int h, int min, int max, int current, IntConsumer set) {
            super(x, y, w, h, Component.empty(), (current - min) / (double) (max - min));
            this.min = min;
            this.max = max;
            this.set = set;
        }

        @Override
        protected void updateMessage() {
            // Nothing to do: we draw our own text.
        }

        @Override
        protected void applyValue() {
            set.accept(min + (int) Math.round(this.value * (max - min)));
        }
    }

    private final Screen parent;
    private final List<Row> left = new ArrayList<>();
    private final List<Row> right = new ArrayList<>();
    private Button backButton;
    private int panelX;
    private int panelY;
    private int panelH;

    public CosmeticsScreen(Screen parent) {
        super(Component.literal("Cosmetics"));
        this.parent = parent;

        left.add(toggle("Particle Trail", "Particles behind you as you move",
                () -> Cosmetics.trailOn, v -> Cosmetics.trailOn = v));
        left.add(cycle("Trail style", "Click to change the trail particles",
                () -> Cosmetics.TRAIL_NAMES[Cosmetics.trailType],
                () -> Cosmetics.trailType = (Cosmetics.trailType + 1) % Cosmetics.TRAIL_NAMES.length, null));
        left.add(toggle("Hit Effects", "Particles every time you hit something",
                () -> Cosmetics.hitOn, v -> Cosmetics.hitOn = v));
        left.add(cycle("Hit style", "Click to change the hit particles",
                () -> Cosmetics.HIT_NAMES[Cosmetics.hitType],
                () -> Cosmetics.hitType = (Cosmetics.hitType + 1) % Cosmetics.HIT_NAMES.length, null));
        left.add(slider("Hit amount", "How many particles per hit", 1, 30, 0,
                () -> Cosmetics.hitAmount, v -> Cosmetics.hitAmount = v));
        left.add(toggle("Hat", "3D hat above your head (third person)",
                () -> Cosmetics.hatOn, v -> Cosmetics.hatOn = v));
        left.add(cycle("Hat style", "Click to change the hat",
                () -> Cosmetics.HAT_NAMES[Cosmetics.hatStyle],
                () -> Cosmetics.hatStyle = (Cosmetics.hatStyle + 1) % Cosmetics.HAT_NAMES.length, null));
        left.add(toggle("Wings", "3D wings on your back (third person)",
                () -> Cosmetics.wingsOn, v -> Cosmetics.wingsOn = v));
        left.add(cycle("Wing style", "Click to change the wings",
                () -> Cosmetics.WING_NAMES[Cosmetics.wingStyle],
                () -> Cosmetics.wingStyle = (Cosmetics.wingStyle + 1) % Cosmetics.WING_NAMES.length, null));

        right.add(cycle("Effect color", "Color of particles, hat and wings",
                () -> Cosmetics.presetName(Cosmetics.effectRgb),
                () -> Cosmetics.effectRgb = Cosmetics.nextPreset(Cosmetics.effectRgb),
                () -> Cosmetics.effectRgb));
        right.add(slider("Effect red", "Red part of the effect color", 0, 255, 0xFFE5383B,
                () -> (Cosmetics.effectRgb >> 16) & 255,
                v -> Cosmetics.effectRgb = (Cosmetics.effectRgb & 0x00FFFF) | (v << 16)));
        right.add(slider("Effect green", "Green part of the effect color", 0, 255, 0xFF3DDC84,
                () -> (Cosmetics.effectRgb >> 8) & 255,
                v -> Cosmetics.effectRgb = (Cosmetics.effectRgb & 0xFF00FF) | (v << 8)));
        right.add(slider("Effect blue", "Blue part of the effect color", 0, 255, 0xFF3A86FF,
                () -> Cosmetics.effectRgb & 255,
                v -> Cosmetics.effectRgb = (Cosmetics.effectRgb & 0xFFFF00) | v));

        right.add(cycle("GUI accent", "Click to cycle accent color presets",
                () -> Cosmetics.presetName(Cosmetics.accentRgb),
                () -> Cosmetics.accentRgb = Cosmetics.nextPreset(Cosmetics.accentRgb),
                () -> Cosmetics.accentRgb));
        right.add(slider("Accent red", "Red part of the GUI color", 0, 255, 0xFFE5383B,
                () -> (Cosmetics.accentRgb >> 16) & 255,
                v -> Cosmetics.accentRgb = (Cosmetics.accentRgb & 0x00FFFF) | (v << 16)));
        right.add(slider("Accent green", "Green part of the GUI color", 0, 255, 0xFF3DDC84,
                () -> (Cosmetics.accentRgb >> 8) & 255,
                v -> Cosmetics.accentRgb = (Cosmetics.accentRgb & 0xFF00FF) | (v << 8)));
        right.add(slider("Accent blue", "Blue part of the GUI color", 0, 255, 0xFF3A86FF,
                () -> Cosmetics.accentRgb & 255,
                v -> Cosmetics.accentRgb = (Cosmetics.accentRgb & 0xFFFF00) | v));

        right.add(toggle("Model glow", "Hat and wings glow with a soft halo",
                () -> Cosmetics.glowOn, v -> Cosmetics.glowOn = v));
        right.add(slider("Glow strength", "How strong the glow halo is", 0, 100, 0,
                () -> Cosmetics.glowStrength, v -> Cosmetics.glowStrength = v));
    }

    private int rowX(int col) {
        return panelX + PAD + col * (COL_W + COL_GAP);
    }

    private int rowY(int index) {
        return panelY + HEADER_H + index * (ROW_H + GAP);
    }

    private int backY() {
        return panelY + HEADER_H + MAX_ROWS * (ROW_H + GAP) + 4;
    }

    @Override
    public void onClose() {
        this.minecraft.gui.setScreen(parent);
    }

    @Override
    protected void init() {
        panelH = HEADER_H + MAX_ROWS * (ROW_H + GAP) + FOOTER_H;
        panelX = (this.width - PANEL_W) / 2;
        panelY = (this.height - panelH) / 2;

        addColumn(left, 0);
        addColumn(right, 1);

        backButton = Button.builder(Component.literal("Back"), b -> this.onClose())
                .bounds(panelX + PAD, backY(), PANEL_W - PAD * 2, 20).build();
        this.addRenderableWidget(backButton);
    }

    private void addColumn(List<Row> rows, int col) {
        for (int i = 0; i < rows.size(); i++) {
            Row r = rows.get(i);
            int x = rowX(col);
            int y = rowY(i);
            if (r.kind == KIND_TOGGLE) {
                r.widget = Button.builder(Component.literal(r.name),
                        b -> r.setOn.accept(!r.on.getAsBoolean()))
                        .bounds(x, y, COL_W, ROW_H).build();
            } else if (r.kind == KIND_CYCLE) {
                r.widget = Button.builder(Component.literal(r.name), b -> r.next.run())
                        .bounds(x, y, COL_W, ROW_H).build();
            } else {
                r.widget = new ValueSlider(x, y, COL_W, ROW_H, r.min, r.max, r.get.getAsInt(), r.set);
            }
            this.addRenderableWidget(r.widget);
        }
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        super.extractRenderState(g, mouseX, mouseY, delta);

        int accent = Cosmetics.accent();

        // Panel
        rounded(g, panelX - 3, panelY - 2, panelX + PANEL_W + 3, panelY + panelH + 4, SHADOW);
        g.fill(panelX, panelY, panelX + PANEL_W, panelY + panelH, PANEL);
        g.outline(panelX, panelY, PANEL_W, panelH, BORDER);
        g.fill(panelX, panelY, panelX + PANEL_W, panelY + 2, accent);

        // Header
        g.text(this.font, "COSMETICS", panelX + PAD, panelY + 11, accent, true);
        String note = "only visible to you";
        g.text(this.font, note, panelX + PANEL_W - PAD - this.font.width(note), panelY + 11, TEXT_DIM, false);
        g.fill(panelX + PAD, panelY + HEADER_H - 8, panelX + PANEL_W - PAD, panelY + HEADER_H - 7, BORDER);

        String hint = DEFAULT_HINT;
        for (int i = 0; i < left.size(); i++) {
            String h = drawRow(g, left.get(i), rowX(0), rowY(i));
            if (h != null) {
                hint = h;
            }
        }
        for (int i = 0; i < right.size(); i++) {
            String h = drawRow(g, right.get(i), rowX(1), rowY(i));
            if (h != null) {
                hint = h;
            }
        }

        // Back button
        int by = backY();
        int bx = panelX + PAD;
        int bw = PANEL_W - PAD * 2;
        boolean backHover = backButton.isHovered();
        rounded(g, bx, by, bx + bw, by + 20, backHover ? Cosmetics.accentLight() : accent);
        g.text(this.font, "Back", bx + bw / 2 - this.font.width("Back") / 2, by + 6, Cosmetics.onAccent(), false);

        // Hint line
        g.text(this.font, hint, panelX + PANEL_W / 2 - this.font.width(hint) / 2, by + 28, TEXT_DIM, false);
    }

    /** Draws a row. Returns its hint if the mouse is over it, else null. */
    private String drawRow(GuiGraphicsExtractor g, Row r, int x, int y) {
        int accent = Cosmetics.accent();
        boolean hovered = r.widget.isHovered();

        g.fill(x, y, x + COL_W, y + ROW_H, hovered ? ROW_HOVER : ROW);
        if (hovered) {
            g.outline(x, y, COL_W, ROW_H, Cosmetics.accentDark());
        }

        if (r.kind == KIND_TOGGLE) {
            boolean on = r.on.getAsBoolean();
            if (on) {
                g.fill(x, y, x + 3, y + ROW_H, accent);
            }
            g.text(this.font, r.name, x + 11, y + 6, on ? TEXT : TEXT_OFF, false);
            int pillW = 22;
            int pillH = 10;
            int px = x + COL_W - pillW - 7;
            int py = y + (ROW_H - pillH) / 2;
            rounded(g, px, py, px + pillW, py + pillH, on ? accent : TRACK_OFF);
            int kx = on ? px + pillW - 9 : px + 2;
            g.fill(kx, py + 2, kx + 7, py + pillH - 2, on ? WHITE : KNOB_OFF);
        } else if (r.kind == KIND_CYCLE) {
            g.text(this.font, r.name, x + 11, y + 6, TEXT_OFF, false);
            String value = r.value.get();
            int valueX = x + COL_W - 9 - this.font.width(value);
            g.text(this.font, value, valueX, y + 6, Cosmetics.accentLight(), false);
            if (r.swatch != null) {
                int sx = valueX - 14;
                g.fill(sx - 1, y + 5, sx + 9, y + ROW_H - 5, BORDER);
                g.fill(sx, y + 6, sx + 8, y + ROW_H - 6, 0xFF000000 | r.swatch.getAsInt());
            }
        } else {
            int v = r.get.getAsInt();
            int fillColor = r.tint != 0 ? r.tint : accent;
            g.text(this.font, r.name, x + 11, y + 2, TEXT_OFF, false);
            String value = String.valueOf(v);
            g.text(this.font, value, x + COL_W - 9 - this.font.width(value), y + 2, Cosmetics.accentLight(), false);

            // Track lines up with how the slider maps the mouse (4px inset each side)
            int tx1 = x + 4;
            int tx2 = x + COL_W - 4;
            int ty = y + 13;
            int kx = tx1 + (int) Math.round((v - r.min) / (double) (r.max - r.min) * (tx2 - tx1));
            g.fill(tx1, ty, tx2, ty + 3, TRACK_OFF);
            g.fill(tx1, ty, kx, ty + 3, fillColor);
            g.fill(kx - 2, ty - 2, kx + 3, ty + 5, WHITE);
        }
        return hovered ? r.hint : null;
    }

    /** Rectangle with 1px chamfered corners. */
    private static void rounded(GuiGraphicsExtractor g, int x1, int y1, int x2, int y2, int color) {
        g.fill(x1 + 1, y1, x2 - 1, y2, color);
        g.fill(x1, y1 + 1, x2, y2 - 1, color);
    }
}
