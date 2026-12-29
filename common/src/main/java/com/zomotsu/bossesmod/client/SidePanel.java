package com.zomotsu.bossesmod.client;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.layouts.HeaderAndFooterLayout;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;

import java.util.List;

/**
 * The panel beside the rows: a picture of the row under the pointer and everything there is to know about it. It takes
 * the place of the tooltips, which would cover the rows. Client only.
 */
class SidePanel extends AbstractWidget {
    static final int MIN_WIDTH = 150;
    static final int MAX_WIDTH = 260;
    private static final int ROWS_MIN = 300;
    private static final int LINE = 10;
    /** The colour of this mod: headings, the frame of the panel, the arrows. */
    static final int ACCENT = 0xFFFF8878;

    private final Component nothing;
    private SettingsList.Label row;
    private boolean fits = true;
    /** The height a picture may have so that the whole text still fits under it. */
    private int spare;

    /** @param nothing said before the pointer has been on any row */
    SidePanel(Component title, Component nothing) {
        super(0, 0, 0, 0, title);
        this.nothing = nothing;
        active = false;
    }

    /** Puts something of the screen's own above the panel. Returns the height it took. */
    @FunctionalInterface
    interface Above {
        int place(boolean visible, int x, int y, int width, int room);
    }

    static EditBox search(Font font, Component hint, java.util.function.Consumer<String> typed) {
        EditBox search = new EditBox(font, 0, 0, 100, 16, hint);
        search.setHint(hint.copy().withStyle(ChatFormatting.DARK_GRAY));
        search.setMaxLength(40);
        search.setResponder(typed);
        return search;
    }

    /** Divides the page: the search, something of the screen's own and this panel on the left, the rows on the right. */
    void arrange(Screen screen, HeaderAndFooterLayout layout, SettingsList list, EditBox search, Above above) {
        // On the left: the buttons are on the right, and a tooltip that is still needed opens beside them.
        int width = screen.width;
        int room = Math.clamp(width - SettingsList.FULL_WIDTH - 12, MIN_WIDTH, MAX_WIDTH);
        // In a very small window the rows need all of it.
        boolean beside = width - room - 12 >= ROWS_MIN;
        visible = beside;
        int y = layout.getHeaderHeight() + 6;
        int bottom = y + layout.getContentHeight() - 12;
        if (search != null) {
            search.visible = beside || width / 2 + Minecraft.getInstance().font.width(screen.getTitle()) / 2 < width - 108;
            search.setRectangle(beside ? room : 94, 16, beside ? 8 : width - 100, beside ? y : 9);
            y += 22;
        }
        y += above.place(beside, 8, y, room, bottom - y);
        if (beside) {
            list.updateSizeAndPosition(width - room - 12, layout.getContentHeight(), layout.getHeaderHeight());
            list.setX(room + 12);
            setRectangle(room, Math.max(0, bottom - y), 8, y);
            visible = bottom - y >= 64;
        }
        list.panel = visible ? this : null;
        list.setScrollAmount(list.getScrollAmount());
    }

    /** Keeps the last row when the pointer leaves the list. */
    void show(SettingsList.Label row) {
        if (row != null) {
            this.row = row;
        }
    }

    /** Whether all of the text about the shown row is on the panel; if not, the row keeps its tooltip. */
    boolean fits() {
        return fits;
    }

    /** Draws the picture of a row at the top of the panel, and returns the height it took. */
    protected int picture(GuiGraphics g, SettingsList.Label row, int x, int y, int width, int room) {
        int height = pictureHeight(room);
        if (height > 0) {
            backdrop(g, x, y, width, height);
            item(g, row.icon, x + width / 2F, y + height / 2F, Math.min(3F, height / 20F));
        }
        return height;
    }

    /** A picture is left out where the text would have no room. */
    protected int pictureHeight(int room) {
        return room < 110 ? 0 : beside(Math.min(76, room / 3));
    }

    /** A long text makes the picture smaller, down to a size where it can still be made out. */
    protected final int beside(int height) {
        return Math.min(height, Math.max(44, spare));
    }

    static void backdrop(GuiGraphics g, int x, int y, int width, int height) {
        g.fillGradient(x, y, x + width, y + height, ACCENT & 0xFFFFFF | 0x38000000, 0x60101018);
    }

    /** An item by its centre. */
    static void item(GuiGraphics g, ItemStack stack, float x, float y, float scale) {
        g.pose().pushPose();
        g.pose().translate(x, y, 0F);
        g.pose().scale(scale, scale, scale);
        g.renderItem(stack, -8, -8);
        g.pose().popPose();
    }

    /** An empty line between paragraphs is half a line here. */
    private static int step(Font font, FormattedCharSequence line) {
        return font.width(line) == 0 ? LINE / 2 : LINE;
    }

    @Override
    protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        Font font = Minecraft.getInstance().font;
        int x = getX();
        int y = getY();
        g.fill(x, y, x + width, y + height, 0x70000000);
        g.renderOutline(x, y, width, height, ACCENT & 0xFFFFFF | 0x80000000);
        g.enableScissor(x + 1, y + 1, x + width - 1, y + height - 1);
        List<FormattedCharSequence> lines = font.split(row == null ? Component.empty().append(getMessage().copy().withStyle(
                ChatFormatting.BOLD)).append("\n\n").append(nothing) : row.about, width - 14);
        int bottom = y + height - 3;
        int needed = 0;
        for (FormattedCharSequence line : lines) {
            needed += step(font, line);
        }
        int top = y + 1;
        spare = bottom - needed - 6 - top;
        if (row != null) {
            top += picture(g, row, x + 1, top, width - 2, height - 2);
        }
        top += 6;
        fits = top + needed <= bottom;
        for (FormattedCharSequence line : lines) {
            if (!fits && top + 2 * LINE > bottom) {
                g.drawString(font, "...", x + 7, top, 0xFFA8A8A8);
                break;
            }
            g.drawString(font, line, x + 7, top, 0xFFFFFFFF);
            top += step(font, line);
        }
        g.disableScissor();
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        return false;
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        // The rows tell the same themselves.
    }
}
