package com.zomotsu.bossesmod.client;

import com.electronwill.nightconfig.core.UnmodifiableConfig;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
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

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * NeoForge's config screen in the look of {@link SettingsList}: headings, icons, and under each name what its present
 * value does. Only the look: values, undo and reset are NeoForge's, and the files do not depend on it. Client only.
 */
abstract class RowsScreen extends ConfigurationSectionScreen {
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
    }

    @Override
    protected ConfigurationSectionScreen rebuild() {
        super.rebuild();
        // One row for each option, in the order of the spec; anything else is not ours to rearrange.
        if (!(list instanceof SettingsList rows) || rows.children().size() != context.entries().size()) {
            return this;
        }
        List<AbstractWidget> widgets = rows.takeWidgets();
        int i = 0;
        for (UnmodifiableConfig.Entry entry : context.entries()) {
            String key = entry.getKey();
            String path = path(key);
            String heading = heading(path);
            if (heading != null) {
                rows.heading(Component.translatable(heading));
            }
            Component blocked = blocked(path);
            MutableComponent name = Component.translatable(getTranslationKey(key));
            Object raw = entry.getRawValue();
            rows.row(item(icon(path)), blocked == null ? name : name.withStyle(ChatFormatting.GRAY),
                    () -> blocked != null ? blocked : hint(path, getTranslationKey(key), raw instanceof ModConfigSpec.ConfigValue<?> value ? value.getRaw() : null),
                    getTooltipComponent(key, null), widgets.get(i++));
        }
        return this;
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
        Button button = Button.builder(Component.translatable(text("open")), pressed -> minecraft.setScreen(
                        sectionCache.computeIfAbsent(key, k -> section(subconfig.valueMap(), key, subsection.entrySet(),
                                Component.translatable(getTranslationKey(key))).rebuild())))
                .tooltip(Tooltip.create(getTooltipComponent(key, null))).width(Button.DEFAULT_WIDTH).build();
        return new Element(element.name(), element.tooltip(), button, false);
    }
}
