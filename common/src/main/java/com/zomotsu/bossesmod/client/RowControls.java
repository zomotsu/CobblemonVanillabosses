package com.zomotsu.bossesmod.client;

import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.resources.ResourceLocation;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * How the controls of the settings look: a switch for on and off, a button with an arrow where another page opens, a
 * button with a dot for every value where there are several. The widgets themselves stay the ones of the game, so
 * clicks, keys and the narrator work as everywhere; the parts are its sprites, so resource packs change them too.
 * Client only.
 */
final class RowControls {
    private static final ResourceLocation BUTTON = ResourceLocation.withDefaultNamespace("widget/button");
    private static final ResourceLocation BUTTON_OVER = ResourceLocation.withDefaultNamespace("widget/button_highlighted");
    private static final ResourceLocation BUTTON_DISABLED = ResourceLocation.withDefaultNamespace("widget/button_disabled");
    /** With more values the dots would be a noisy line. */
    private static final int MOST_DOTS = 8;
    private static final int TRACK = 32;
    private static final int KNOB_WIDTH = 14;
    private static final float SLIDE_MILLIS = 120F;
    private static final int OFF = 0xFF4A4A4A;

    /** When a switch was last seen, and how far its knob was then: 0 is off, 1 is on. */
    private record Slide(long time, float place) {
    }

    private static final Map<AbstractWidget, Slide> SLIDES = new WeakHashMap<>();

    private RowControls() {
    }

    static void render(GuiGraphics g, AbstractWidget widget, int accent, int mouseX, int mouseY, float partialTick) {
        if (widget instanceof CycleButton<?> button && button.getValue() instanceof Boolean on) {
            unseen(g, widget, mouseX, mouseY, partialTick);
            toggle(g, widget, on, accent);
            return;
        }
        if (widget instanceof CycleButton<?> button && button.getValue() instanceof Enum<?> value) {
            Enum<?>[] values = value.getDeclaringClass().getEnumConstants();
            if (values.length > 1 && values.length <= MOST_DOTS) {
                unseen(g, widget, mouseX, mouseY, partialTick);
                choice(g, widget, values, value, accent);
                return;
            }
        }
        widget.render(g, mouseX, mouseY, partialTick);
        if (widget instanceof Button) {
            chevron(g, widget.getRight() - 9, widget.getY() + widget.getHeight() / 2 - 4, widget.active ? accent : 0xFF707070);
        }
    }

    /** Draws the widget out of sight: it still finds out whether it is pointed at and shows its tooltip. */
    private static void unseen(GuiGraphics g, AbstractWidget widget, int mouseX, int mouseY, float partialTick) {
        g.pose().pushPose();
        g.pose().translate(0F, -10000F, 0F);
        widget.render(g, mouseX, mouseY, partialTick);
        g.pose().popPose();
    }

    private static ResourceLocation sprite(AbstractWidget widget) {
        return !widget.active ? BUTTON_DISABLED : widget.isHoveredOrFocused() ? BUTTON_OVER : BUTTON;
    }

    private static void toggle(GuiGraphics g, AbstractWidget widget, boolean on, int accent) {
        long now = Util.getMillis();
        Slide last = SLIDES.get(widget);
        float place = on ? 1F : 0F;
        if (last != null) {
            float step = (now - last.time) / SLIDE_MILLIS;
            place = on ? Math.min(1F, last.place + step) : Math.max(0F, last.place - step);
        }
        SLIDES.put(widget, new Slide(now, place));

        boolean over = widget.active && widget.isHoveredOrFocused();
        int x = widget.getRight() - TRACK;
        int y = widget.getY() + (widget.getHeight() - 12) / 2;
        g.fill(x, y, x + TRACK, y + 12, over ? 0xFFFFFFFF : 0xFF000000);
        int knob = x + Math.round(place * (TRACK - KNOB_WIDTH));
        int full = widget.active ? accent : 0xFF6A6A6A;
        g.fill(x + 1, y + 1, x + TRACK - 1, y + 11, OFF);
        g.fill(x + 1, y + 1, Math.max(x + 1, Math.min(knob + 2, x + TRACK - 1)), y + 11, full);
        // A shadow along the top makes it a groove.
        g.fill(x + 1, y + 1, x + TRACK - 1, y + 3, 0x50000000);
        g.blitSprite(sprite(widget), knob, y - 2, KNOB_WIDTH, 16);

        Font font = Minecraft.getInstance().font;
        g.drawString(font, widget.getMessage(), x - 6 - font.width(widget.getMessage()), y + 2,
                !widget.active ? 0xFF808080 : on ? 0xFFFFFFFF : 0xFFA0A0A0);
    }

    /** 4 by 7, to the right. */
    private static void chevron(GuiGraphics g, int x, int y, int color) {
        for (int shadow = 1; shadow >= 0; shadow--) {
            for (int row = 0; row < 7; row++) {
                int from = x + 3 - Math.abs(row - 3) + shadow;
                g.fill(from, y + row + shadow, from + 2, y + row + 1 + shadow, shadow == 1 ? 0xFF202020 : color);
            }
        }
    }

    /** A button with one dot for every value under the text, the present one in colour. */
    private static void choice(GuiGraphics g, AbstractWidget widget, Enum<?>[] values, Enum<?> value, int accent) {
        int x = widget.getX();
        int y = widget.getY();
        g.blitSprite(sprite(widget), x, y, widget.getWidth(), widget.getHeight());

        Font font = Minecraft.getInstance().font;
        int length = font.width(widget.getMessage());
        // A long word gets smaller letters rather than a cut.
        float scale = Math.min(1F, (widget.getWidth() - 6F) / Math.max(1, length));
        g.pose().pushPose();
        g.pose().translate(x + (widget.getWidth() - Math.round(length * scale)) / 2, y + 4F + 4F * (1F - scale), 0F);
        g.pose().scale(scale, scale, 1F);
        g.drawString(font, widget.getMessage(), 0, 0, widget.active ? 0xFFFFFFFF : 0xFFA0A0A0);
        g.pose().popPose();

        x += (widget.getWidth() - (values.length * 5 - 2)) / 2;
        y = widget.getBottom() - 6;
        for (Enum<?> each : values) {
            boolean present = each == value;
            g.fill(x, y, x + 3, y + 2, present && widget.active ? accent : present ? 0xFFA0A0A0 : 0xFF383838);
            x += 5;
        }
    }
}
