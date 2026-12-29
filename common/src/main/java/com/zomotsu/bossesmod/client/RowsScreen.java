package com.zomotsu.bossesmod.client;

import com.electronwill.nightconfig.core.UnmodifiableConfig;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.client.gui.ConfigurationScreen.ConfigurationSectionScreen;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.ModConfigSpec.Range;
import net.neoforged.neoforge.common.TranslatableEnum;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/**
 * NeoForge's config screen in the look of {@link SettingsList}: headings, icons, and under each name what its present
 * value does. Only the look: values, undo and reset are NeoForge's, and the files do not depend on it. Client only.
 */
abstract class RowsScreen extends ConfigurationSectionScreen {
    /** The sections of this page, in their order. */
    private final Map<String, Supplier<RowsScreen>> sections = new LinkedHashMap<>();
    private SidePanel panel;
    private EditBox search;
    private String query = "";
    /** The page, this one or one under it, on which an option was changed last. */
    private RowsScreen lastChanged;

    RowsScreen(Screen parent, ModConfig.Type type, ModConfig config, Component title) {
        super(parent, type, config, title);
    }

    RowsScreen(Context parentContext, Screen parent, Map<String, Object> valueSpecs, String key,
               Set<? extends UnmodifiableConfig.Entry> entries, Component title) {
        super(parentContext, parent, valueSpecs, key, entries, title);
    }

    /** The item drawn before the option; null for a plain one. */
    protected abstract String icon(String path);

    /** The translation key of the heading above the option, or null. */
    protected abstract String heading(String path);

    /** The screen of a section, in the same look. */
    protected abstract RowsScreen section(Map<String, Object> valueSpecs, String key, Set<? extends UnmodifiableConfig.Entry> entries, Component title);

    /** Why the option does nothing now, or null. */
    protected Component blocked(String path) {
        return null;
    }

    /** The line under the name; {@code value} is null for a section. */
    protected Component hint(String path, String key, Object value) {
        return hint(key, value);
    }

    protected final String path(String key) {
        return context.keylist().isEmpty() ? key : String.join(".", context.keylist()) + "." + key;
    }

    protected final String text(String key) {
        return context.modId() + ".configuration." + key;
    }

    @Override
    protected void addContents() {
        list = layout.addToContents(new SettingsList(minecraft, width, this));
        addOptions();
        if (undoButton == null && !sections.isEmpty()) {
            // The search brings options of the sections onto a page that has none of its own.
            createUndoButton();
        }
    }

    @Override
    protected void init() {
        super.init();
        if (!sections.isEmpty() || context.entries().size() > 8) {
            search = addRenderableWidget(SidePanel.search(font, Component.translatable(text("search")), typed -> {
                if (!typed.equals(query)) {
                    query = typed;
                    rebuild();
                    list.setScrollAmount(0);
                }
            }));
        }
        panel = addRenderableWidget(panel());
        repositionElements();
    }

    /** The panel beside the rows. */
    protected SidePanel panel() {
        return new SidePanel(title, Component.translatable(text("panel")));
    }

    /** Puts something of the screen's own above the panel. Returns the height it took. */
    protected int above(boolean visible, int x, int y, int width, int room) {
        return 0;
    }

    @Override
    protected void repositionElements() {
        super.repositionElements();
        if (panel == null) {
            return;
        }
        panel.arrange(this, layout, (SettingsList) list, search, this::above);
    }

    @Override
    protected ConfigurationSectionScreen rebuild() {
        super.rebuild();
        // One row for each option, in the order of the spec; anything else is not ours to rearrange.
        if (!(list instanceof SettingsList rows) || rows.children().size() != context.entries().size()) {
            return this;
        }
        List<AbstractWidget> widgets = rows.takeWidgets();
        List<Found> own = new ArrayList<>();
        int i = 0;
        for (UnmodifiableConfig.Entry entry : context.entries()) {
            own.add(row(entry, widgets.get(i++)));
        }
        if (plain(query).isEmpty()) {
            for (Found found : own) {
                String heading = heading(found.label.path);
                if (heading != null) {
                    rows.heading(Component.translatable(heading));
                }
                rows.row(found.label, found.widget);
            }
            return this;
        }
        List<Page> pages = new ArrayList<>();
        pages.add(new Page(null, own));
        collect(pages, null);
        show(rows, pages, query, Component.translatable(text("nothing")));
        return this;
    }

    /** Fills the list with what was found: by the name and the line under it; only when that finds nothing, by the whole text. */
    static void show(SettingsList rows, List<Page> pages, String query, Component nothing) {
        String wanted = plain(query);
        if (!found(rows, pages, wanted, false) && !found(rows, pages, wanted, true)) {
            rows.heading(nothing);
        }
    }

    /** The rows of this page as they are now, also when it has not been opened yet. */
    private List<Found> fresh() {
        if (list == null) {
            init(minecraft == null ? net.minecraft.client.Minecraft.getInstance() : minecraft, width, height);
        }
        query = "";
        rebuild();
        List<Found> rows = new ArrayList<>();
        ((SettingsList) list).each((label, widget) -> rows.add(new Found(label, widget)));
        return rows;
    }

    /** One option of a page. */
    record Found(SettingsList.Label label, AbstractWidget widget) {
    }

    /** The options of a section, for the search. */
    record Page(Component name, List<Found> rows) {
    }

    private Found row(UnmodifiableConfig.Entry entry, AbstractWidget widget) {
        String key = entry.getKey();
        String path = path(key);
        Component blocked = blocked(path);
        MutableComponent name = Component.translatable(getTranslationKey(key));
        SettingsList.Label label = new SettingsList.Label(font, item(icon(path)), blocked == null ? name : name.withStyle(ChatFormatting.GRAY));
        label.path = path;
        label.about = getTooltipComponent(key, null);
        if (entry.getRawValue() instanceof ModConfigSpec.ConfigValue<?> value) {
            label.value = value::getRaw;
            label.hint = () -> blocked != null ? blocked : hint(path, getTranslationKey(key), value.getRaw());
            label.changed = () -> isNonDefault(value);
            label.reset = () -> reset(key, value);
        } else {
            label.hint = () -> {
                int changed = entry.getRawValue() instanceof UnmodifiableConfig section ? changes(section) : 0;
                return blocked != null ? blocked : changed == 0 ? hint(path, getTranslationKey(key), null)
                        : Component.translatable(text("changed"), changed).withStyle(ChatFormatting.GOLD);
            };
        }
        // Without its mod the option does nothing, so it cannot be switched either.
        widget.active &= blocked == null;
        return new Found(label, widget);
    }

    private <T> void reset(String key, ModConfigSpec.ConfigValue<T> value) {
        Consumer<T> apply = to -> {
            value.set(to);
            onChanged(key);
        };
        undoManager.add(apply, value.getDefault(), apply, value.getRaw());
        rows().rebuild();
    }

    /** How many options of a section are not at their default. */
    private int changes(UnmodifiableConfig section) {
        int count = 0;
        for (UnmodifiableConfig.Entry entry : section.entrySet()) {
            Object raw = entry.getRawValue();
            count += raw instanceof ModConfigSpec.ConfigValue<?> value ? isNonDefault(value) ? 1 : 0
                    : raw instanceof UnmodifiableConfig inner ? changes(inner) : 0;
        }
        return count;
    }

    /** The screen whose list shows the rows of this one now: itself, or the page that searches in it. */
    private RowsScreen rows() {
        return minecraft.screen instanceof RowsScreen shown ? shown : this;
    }

    private void collect(List<Page> pages, Component above) {
        for (Map.Entry<String, Supplier<RowsScreen>> section : sections.entrySet()) {
            RowsScreen screen = section.getValue().get();
            Component name = Component.translatable(getTranslationKey(section.getKey()));
            if (above != null) {
                name = Component.empty().append(above).append(" > ").append(name);
            }
            screen.width = width;
            screen.height = height;
            List<Found> rows = screen.fresh();
            pages.add(new Page(name, rows));
            screen.collect(pages, name);
        }
    }

    private static boolean found(SettingsList rows, List<Page> pages, String wanted, boolean everywhere) {
        boolean any = false;
        for (Page page : pages) {
            boolean all = page.name != null && plain(page.name.getString()).contains(wanted);
            boolean first = page.name != null;
            for (Found row : page.rows) {
                String text = plain(row.label.getMessage().getString() + "\n" + row.label.hint.get().getString()
                        + (everywhere ? "\n" + row.label.about.getString() : ""));
                if (all || text.contains(wanted)) {
                    if (first) {
                        rows.heading(page.name);
                        first = false;
                    }
                    rows.row(row.label, row.widget);
                    any = true;
                }
            }
        }
        return any;
    }

    private static String plain(String text) {
        return text.toLowerCase(Locale.ROOT).replace('\u0451', '\u0435').strip();
    }

    /** The search field first: letters typed anywhere on the page go there. */
    @Override
    public boolean charTyped(char letter, int modifiers) {
        if (super.charTyped(letter, modifiers)) {
            return true;
        }
        if (search != null && search.visible && !search.isFocused() && Character.isLetter(letter)) {
            setFocused(search);
            return search.charTyped(letter, modifiers);
        }
        return false;
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if (key == GLFW.GLFW_KEY_ESCAPE && !query.isEmpty()) {
            search.setValue("");
            return true;
        }
        return super.keyPressed(key, scan, modifiers);
    }

    /** Undoes the last change, also one made on a row that the search brought from a section. */
    @Override
    protected void createUndoButton() {
        super.createUndoButton();
        undoButton = Button.builder(undoButton.getMessage(), pressed -> {
            RowsScreen last = changedLast();
            if (last != null) {
                last.undoManager.undo();
                rebuild();
            }
        }).width(Button.SMALL_WIDTH).build();
        undoButton.active = false;
    }

    private RowsScreen changedLast() {
        if (lastChanged != null && lastChanged.undoManager.canUndo()) {
            return lastChanged;
        }
        if (undoManager.canUndo()) {
            return this;
        }
        for (ConfigurationSectionScreen section : sectionCache.values()) {
            RowsScreen last = section instanceof RowsScreen rows ? rows.changedLast() : null;
            if (last != null) {
                return last;
            }
        }
        return null;
    }

    @Override
    protected void setUndoButtonstate(boolean state) {
        super.setUndoButtonstate(changedLast() != null);
    }

    @Override
    protected void onChanged(String key) {
        super.onChanged(key);
        for (RowsScreen screen = this; screen != null; screen = screen.lastScreen instanceof RowsScreen above ? above : null) {
            screen.lastChanged = this;
        }
    }

    static ItemStack item(String id) {
        ItemStack stack = id == null ? ItemStack.EMPTY : new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(id)));
        return stack.isEmpty() ? new ItemStack(Items.PAPER) : stack;
    }

    /**
     * A text written for the row ({@code .hint}, or one for each value: {@code .hint.on}, {@code .hint.easy}), else the part of the
     * tooltip about the present value ("On: ..."), else the first sentence of the tooltip.
     */
    static Component hint(String key, Object value) {
        Language language = Language.getInstance();
        if (value instanceof Boolean on && language.has(key + ".hint." + (on ? "on" : "off"))) {
            return Component.translatable(key + ".hint." + (on ? "on" : "off"));
        }
        if (value instanceof Enum<?> choice && language.has(key + ".hint." + choice.name().toLowerCase(Locale.ROOT))) {
            return Component.translatable(key + ".hint." + choice.name().toLowerCase(Locale.ROOT));
        }
        if (value instanceof List<?> values) {
            return values.isEmpty() ? Component.translatable(key + ".hint")
                    : Component.literal(values.stream().map(String::valueOf).collect(Collectors.joining(", ")));
        }
        if (language.has(key + ".hint")) {
            return Component.translatable(key + ".hint", String.valueOf(value));
        }
        String text = language.getOrDefault(key + ".tooltip", "").replace("%%", "%");
        String state = switch (value) {
            case Boolean on -> (on ? CommonComponents.OPTION_ON : CommonComponents.OPTION_OFF).getString();
            case TranslatableEnum named -> named.getTranslatedName().getString();
            case null, default -> null;
        };
        if (state != null) {
            String start = state.replace(".", "") + ": ";
            for (String line : text.split("\n")) {
                if (line.regionMatches(true, 0, start, 0, start.length())) {
                    return Component.literal(sentence(line.substring(start.length())));
                }
            }
        }
        return Component.literal(sentence(text.split("\n")[0]));
    }

    private static String sentence(String text) {
        int end = text.indexOf(". ");
        String first = end > 0 ? text.substring(0, end) : text.endsWith(".") ? text.substring(0, text.length() - 1) : text;
        return first.isEmpty() ? first : first.substring(0, 1).toUpperCase(Locale.ROOT) + first.substring(1);
    }

    @Override
    protected Component getTooltipComponent(String key, Range<?> range) {
        MutableComponent text = Component.empty().append(super.getTooltipComponent(key, range));
        ModConfigSpec.ValueSpec spec = getValueSpec(key);
        if (spec == null || "".equals(spec.getDefault()) || List.of().equals(spec.getDefault())) {
            return text;
        }
        return text.append("\n\n").append(Component.translatable(text("default"), shown(spec.getDefault())).withStyle(ChatFormatting.GRAY));
    }

    private static Component shown(Object value) {
        return switch (value) {
            case Boolean on -> on ? CommonComponents.OPTION_ON : CommonComponents.OPTION_OFF;
            case TranslatableEnum named -> named.getTranslatedName();
            default -> Component.literal(String.valueOf(value));
        };
    }

    /** As the parent does it, but the section opens in this look too. */
    @Override
    protected Element createSection(String key, UnmodifiableConfig subconfig, UnmodifiableConfig subsection) {
        Element element = super.createSection(key, subconfig, subsection);
        if (element == null || element.widget() == null) {
            return element;
        }
        Supplier<RowsScreen> screen = () -> (RowsScreen) sectionCache.computeIfAbsent(key, k -> section(subconfig.valueMap(), key,
                subsection.entrySet(), Component.translatable(getTranslationKey(key))));
        sections.put(key, screen);
        Button button = Button.builder(Component.translatable(text("open")), pressed -> {
                    RowsScreen section = screen.get();
                    if (section.list != null) {
                        // The search may have borrowed its rows and changed them.
                        section.rebuild();
                    }
                    minecraft.setScreen(section);
                })
                .tooltip(Tooltip.create(getTooltipComponent(key, null))).width(Button.DEFAULT_WIDTH).build();
        return new Element(element.name(), element.tooltip(), button, false);
    }

    /** What was changed on rows that the search brought from a section belongs to that section's screen. */
    private void absorb() {
        for (ConfigurationSectionScreen section : sectionCache.values()) {
            if (section instanceof RowsScreen rows) {
                rows.absorb();
                changed |= rows.changed;
                needsRestart = needsRestart.with(rows.needsRestart);
            }
        }
    }

    @Override
    public void onClose() {
        absorb();
        super.onClose();
    }
}
