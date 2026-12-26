package com.zomotsu.bossesmod.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.OptionsList;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.options.OptionsSubScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * The rows of the settings screens: an icon, the name of the option with a line about its present value under it, and
 * the button or field on the right. Client only.
 */
final class SettingsList extends OptionsList {
    private static final int ROW_WIDTH = 400;
    private static final int WIDGET_WIDTH = 110;

    SettingsList(Minecraft minecraft, int width, OptionsSubScreen screen) {
        super(minecraft, width, screen);
    }

    /** Empties the list and returns what stood on the right of each row. */
    List<AbstractWidget> takeWidgets() {
        List<AbstractWidget> widgets = new ArrayList<>();
        for (var row : children()) {
            widgets.add((AbstractWidget) row.children().getLast());
        }
        children().clear();
        return widgets;
    }

    void heading(Component text) {
        addSmall(new Label(minecraft.font, null, text, Component::empty), null);
    }

    void row(ItemStack icon, Component name, Supplier<Component> hint, Component tooltip, AbstractWidget widget) {
        Label label = new Label(minecraft.font, icon, name, hint);
        if (tooltip != null) {
            label.setTooltip(Tooltip.create(tooltip));
            label.setTooltipDelay(Duration.ofMillis(400));
        }
        widget.setWidth(WIDGET_WIDTH);
        addSmall(label, widget);
    }

    @Override
    public int getRowWidth() {
        return Math.min(ROW_WIDTH, width - 24);
    }

    @Override
    protected int getScrollbarPosition() {
        return getRowRight() + 4;
    }

    @Override
    protected void renderItem(GuiGraphics g, int mouseX, int mouseY, float partialTick, int index, int left, int top, int width, int height) {
        var row = getEntry(index);
        List<? extends GuiEventListener> parts = row.children();
        AbstractWidget label = (AbstractWidget) parts.getFirst();
        int room = width - 4;
        if (parts.size() > 1) {
            if (row == getHovered()) {
                g.fill(left - 2, top - 2, left + width - 2, top + height + 2, 0x20FFFFFF);
            }
            AbstractWidget widget = (AbstractWidget) parts.get(1);
            room -= widget.getWidth() + 6;
            widget.setPosition(left + width - 6 - widget.getWidth(), top + (height - widget.getHeight()) / 2);
            widget.render(g, mouseX, mouseY, partialTick);
        }
        label.setRectangle(room, height, left, top);
        label.render(g, mouseX, mouseY, partialTick);
    }

    /** The left part of a row; without an icon, a heading. It cannot be clicked. */
    private static final class Label extends AbstractWidget {
        private final Font font;
        private final ItemStack icon;
        private final Supplier<Component> hint;

        Label(Font font, ItemStack icon, Component name, Supplier<Component> hint) {
            super(0, 0, 0, 0, name);
            this.font = font;
            this.icon = icon;
            this.hint = hint;
            active = false;
        }

        @Override
        protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            int x = getX();
            int y = getY();
            if (icon == null) {
                y += height - 10;
                g.drawString(font, getMessage(), x, y, 0xFFFFD966);
                g.fill(x + font.width(getMessage()) + 6, y + 4, getRight(), y + 5, 0x50FFFFFF);
                return;
            }
            g.renderItem(icon, x + 2, y + (height - 16) / 2);
            Component line = hint.get();
            if (line.getString().isEmpty()) {
                line(g, getMessage(), y + (height - 8) / 2, 0xFFFFFFFF);
            } else {
                line(g, getMessage(), y, 0xFFFFFFFF);
                line(g, line, y + 11, 0xFFA8A8A8);
            }
        }

        private void line(GuiGraphics g, Component text, int y, int color) {
            int room = width - 24;
            if (font.width(text) <= room) {
                g.drawString(font, text, getX() + 24, y, color);
            } else {
                String cut = font.plainSubstrByWidth(text.getString(), room - font.width("..."));
                g.drawString(font, Component.literal(cut.stripTrailing() + "...").withStyle(text.getStyle()), getX() + 24, y, color);
            }
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            output.add(NarratedElementType.TITLE, getMessage());
        }
    }
}
