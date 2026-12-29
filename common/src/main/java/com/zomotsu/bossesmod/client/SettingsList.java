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
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.ItemStack;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * The rows of the settings screens: an icon, the name of the option with a line about its present value under it, an
 * arrow back to the default when the value is another, and the button or field on the right. Client only.
 */
final class SettingsList extends OptionsList {
    private static final int ROW_WIDTH = 400;
    private static final int WIDGET_WIDTH = 110;
    /** In a narrow list the names need the room more than the buttons do. */
    private static final int NARROW_WIDGET_WIDTH = 90;
    private static final int ARROW = 14;
    /** The width at which a row has all its room. */
    static final int FULL_WIDTH = ROW_WIDTH + 24;

    /** The panel that tells about the row under the pointer; null when the window has no room for it. */
    SidePanel panel;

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

    /** Every option in the list, without the headings. */
    void each(java.util.function.BiConsumer<Label, AbstractWidget> use) {
        for (var row : children()) {
            if (row.children().size() > 1) {
                use.accept((Label) row.children().getFirst(), (AbstractWidget) row.children().getLast());
            }
        }
    }

    void heading(Component text) {
        addSmall(new Label(minecraft.font, null, text), null);
    }

    void row(Label label, AbstractWidget widget) {
        label.setTooltipDelay(Duration.ofMillis(400));
        addSmall(label, widget);
    }

    void row(ItemStack icon, Component name, Supplier<Component> hint, Component tooltip, AbstractWidget widget) {
        Label label = new Label(minecraft.font, icon, name);
        label.hint = hint;
        label.about = tooltip;
        row(label, widget);
    }

    @Override
    public int getRowWidth() {
        return Math.min(ROW_WIDTH, width - 24);
    }

    @Override
    protected int getScrollbarPosition() {
        return getRowRight() + 4;
    }

    private Label label(Entry row) {
        return row != null && row.children().size() > 1 ? (Label) row.children().getFirst() : null;
    }

    @Override
    public void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.renderWidget(g, mouseX, mouseY, partialTick);
        if (panel != null) {
            // With the keyboard the focused row is the one that matters.
            Label over = label(getHovered());
            panel.show(over != null || minecraft.getLastInputType().isMouse() ? over : label(getFocused()));
        }
    }

    @Override
    protected void renderItem(GuiGraphics g, int mouseX, int mouseY, float partialTick, int index, int left, int top, int width, int height) {
        var row = getEntry(index);
        List<? extends GuiEventListener> parts = row.children();
        Label label = (Label) parts.getFirst();
        int room = width - 4;
        if (parts.size() > 1) {
            boolean over = row == getHovered();
            if (over) {
                g.fill(left - 2, top - 2, left + width - 2, top + height + 2, 0x20FFFFFF);
            }
            AbstractWidget widget = (AbstractWidget) parts.get(1);
            widget.setWidth(width < 340 ? NARROW_WIDGET_WIDTH : WIDGET_WIDTH);
            room -= widget.getWidth() + 6;
            widget.setPosition(left + width - 6 - widget.getWidth(), top + (height - widget.getHeight()) / 2);
            Tooltip tooltip = panel != null && panel.fits() || label.about == null ? null : label.tooltip();
            label.setTooltip(tooltip);
            widget.setTooltip(tooltip);
            RowControls.render(g, widget, SidePanel.ACCENT, mouseX, mouseY, partialTick);
            if (label.reset != null) {
                room -= ARROW;
                if (label.changed()) {
                    boolean pointed = over && onArrow(mouseX, widget);
                    arrow(g, widget.getX() - ARROW + 1, top + (height - 9) / 2, pointed ? 0xFFFFFFFF : SidePanel.ACCENT);
                }
            }
        }
        label.setRectangle(room, height, left, top);
        label.render(g, mouseX, mouseY, partialTick);
    }

    private static boolean onArrow(double x, AbstractWidget widget) {
        return x >= widget.getX() - ARROW - 1 && x < widget.getX() - 1;
    }

    /** A curved arrow, 9 by 9: back to the default. */
    private static void arrow(GuiGraphics g, int x, int y, int color) {
        String[] shape = {"..#......", ".##......", "#######..", ".##....#.", "..#.....#", "........#", ".......##", "..#####.."};
        for (int row = 0; row < shape.length; row++) {
            for (int from = 0; from < shape[row].length(); from++) {
                int to = from;
                while (to < shape[row].length() && shape[row].charAt(to) == '#') {
                    to++;
                }
                if (to > from) {
                    g.fill(x + from + 1, y + row + 1, x + to + 1, y + row + 2, 0xA0000000);
                    g.fill(x + from, y + row, x + to, y + row + 1, color);
                    from = to;
                }
            }
        }
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        Entry row = button == 0 && isMouseOver(x, y) ? getEntryAtPosition(x, y) : null;
        Label label = label(row);
        if (label != null && label.reset != null && label.changed() && onArrow(x, (AbstractWidget) row.children().getLast())) {
            minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
            label.reset.run();
            return true;
        }
        return super.mouseClicked(x, y, button);
    }

    /** The left part of a row; without an icon, a heading. It cannot be clicked. */
    static final class Label extends AbstractWidget {
        private final Font font;
        final ItemStack icon;
        /** The option, from the root of the file; empty for a row that is none. */
        String path = "";
        /** The present value, or null for a section. */
        Supplier<Object> value = () -> null;
        Supplier<Component> hint = Component::empty;
        /** Everything about the option: the text of the panel or of the tooltip. */
        Component about;
        Runnable reset;
        java.util.function.BooleanSupplier changed = () -> false;
        private Tooltip tooltip;

        Label(Font font, ItemStack icon, Component name) {
            super(0, 0, 0, 0, name);
            this.font = font;
            this.icon = icon;
            active = false;
        }

        boolean changed() {
            return changed.getAsBoolean();
        }

        private Tooltip tooltip() {
            if (tooltip == null) {
                tooltip = Tooltip.create(about);
            }
            return tooltip;
        }

        @Override
        protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            int x = getX();
            int y = getY();
            if (icon == null) {
                y += height - 10;
                g.drawString(font, getMessage(), x, y, SidePanel.ACCENT);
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
