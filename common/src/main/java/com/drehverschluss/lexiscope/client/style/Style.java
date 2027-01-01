package com.drehverschluss.lexiscope.client.style;

import com.drehverschluss.lexiscope.Constants;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Stream;
import javax.annotation.Nullable;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/**
 * How the screen looks, read from {@code assets/<namespace>/lexiscope/styles/<name>.json}. The technique is the one of Gearscope, and so is the picture:
 * it always fills 480 x 270 GUI pixels, whatever its own size is.
 *
 * @param name a translation key or plain text, and so is the description
 * @param order place in a selection, lower first
 * @param fonts for GUI scale 1, 2, 3 and so on. Larger scales than the last one use a smaller entry with every dot doubled
 * @param linear painted pictures look best with linear filtering, pixel art without
 */
public record Style(ResourceLocation id, Component name, Component description, int order, ResourceLocation background, int width, int height, boolean linear,
        int[] colors, Box[] areas, int pedestalX, int pedestalY, List<Fonts> fonts) {
    private static final Set<String> KEYS = Set.of("name", "description", "order", "background", "areas", "pedestal", "fonts", "colors");

    /** In pixels of the background picture. */
    public record Box(int x, int y, int width, int height) {
        private Box times(double factor) {
            return factor == 1 ? this : new Box(round(x * factor), round(y * factor), round(width * factor), round(height * factor));
        }
    }

    private static int round(double value) {
        return (int) Math.round(value);
    }

    /**
     * A font in one size.
     *
     * @param font a font of the game, {@code assets/<namespace>/font/<name>.json}
     * @param capitals the height of capital letters in pixels of the window
     * @param pixels pixels of the window for one unit of the font. A letter is sharp if its dots are whole pixels then
     */
    public record Letters(ResourceLocation font, int capitals, int pixels) {
        private Letters times(int factor) {
            return factor == 1 ? this : new Letters(font, capitals * factor, pixels * factor);
        }
    }

    public record Fonts(Letters text, Letters heading) {}

    /** The fonts for a GUI scale. */
    public Fonts fonts(int scale) {
        int factor = (scale + fonts.size() - 1) / fonts.size();
        Fonts base = fonts.get(scale / factor - 1);
        return new Fonts(base.text.times(factor), base.heading.times(factor));
    }

    public int color(StyleColor color) {
        return colors[color.ordinal()];
    }

    public Box area(StyleArea area) {
        return areas[area.ordinal()];
    }

    /**
     * Reads a file. Whatever is missing or wrong comes from {@code base}, and what is wrong is reported.
     *
     * @param base null only for the file inside of Lexiscope, which has to be complete
     * @param exists is there such a texture
     */
    static Style read(ResourceLocation id, JsonObject file, @Nullable Style base, Predicate<ResourceLocation> exists) {
        return new Reading(id, base, exists).read(file);
    }

    private record Reading(ResourceLocation id, @Nullable Style base, Predicate<ResourceLocation> exists) {
        Style read(JsonObject file) {
            unknown(file, KEYS, "");
            // Another file for the same style only changes some of it.
            boolean isSame = base != null && base.id.equals(id);
            Component name = value(file, "name", "a text", Reading::words, isSame ? base.name : base == null ? null : Component.literal(id.toString()));
            Component description = value(file, "description", "a text", Reading::words, isSame ? base.description : Component.empty());
            JsonObject picture = object(file, "background");
            unknown(picture, Set.of("texture", "width", "height", "filter"), "background.");
            ResourceLocation texture = value(picture, "texture", "a texture that exists", this::texture, base == null ? null : base.background);
            int width = value(picture, "width", "a whole number from 1", one -> whole(one, 1), base == null ? null : base.width);
            int height = value(picture, "height", "a whole number from 1", one -> whole(one, 1), base == null ? null : base.height);
            boolean linear = value(picture, "filter", "\"linear\" or \"nearest\"", Reading::filter, base == null ? null : base.linear);

            JsonObject places = object(file, "areas"), paint = object(file, "colors");
            unknown(places, Set.copyOf(Stream.of(StyleArea.values()).map(StyleArea::key).toList()), "areas.");
            unknown(paint, Set.copyOf(Stream.of(StyleColor.values()).map(StyleColor::key).toList()), "colors.");
            // Places of the other picture, in the pixels of this one
            double factor = base == null ? 1 : width / (double) base.width;
            Box[] areas = new Box[StyleArea.values().length];
            for (StyleArea area : StyleArea.values()) areas[area.ordinal()] = value(places, area.key(), "[left, top, width, height]", Reading::box, base == null ? null : base.area(area).times(factor));
            int[] colors = new int[StyleColor.values().length];
            for (StyleColor color : StyleColor.values()) colors[color.ordinal()] = value(paint, color.key(), "\"#RRGGBB\" or \"#AARRGGBB\"", Reading::color, base == null ? null : base.color(color));
            int[] pedestal = value(file, "pedestal", "[x, y]", one -> numbers(one, 2), base == null ? null : new int[] {round(base.pedestalX * factor), round(base.pedestalY * factor)});
            int order = value(file, "order", "a whole number", one -> whole(one, Integer.MIN_VALUE), isSame ? base.order : 1000);
            return new Style(id, name, description, order, texture, width, height, linear, colors, areas, pedestal[0], pedestal[1], fonts(object(file, "fonts")));
        }

        /** Every GUI scale on its own, and in there text and heading. A file can also add larger scales. */
        private List<Fonts> fonts(JsonObject file) {
            List<Fonts> fonts = new ArrayList<>();
            for (int scale = 1; file.has(String.valueOf(scale)) || base != null && scale <= base.fonts.size(); scale++) {
                JsonObject one = object(file, String.valueOf(scale));
                unknown(one, Set.of("text", "heading"), "fonts." + scale + ".");
                Fonts other = base != null && scale <= base.fonts.size() ? base.fonts.get(scale - 1) : null;
                fonts.add(new Fonts(letters(one, "text", other == null ? null : other.text), letters(one, "heading", other == null ? null : other.heading)));
            }
            Set<String> known = new HashSet<>();
            for (int scale = 1; scale <= fonts.size(); scale++) known.add(String.valueOf(scale));
            unknown(file, known, "fonts.");
            if (fonts.isEmpty()) throw new IllegalArgumentException("Lexiscope: the style " + id + " has no fonts");
            return List.copyOf(fonts);
        }

        private Letters letters(JsonObject from, String key, @Nullable Letters otherwise) {
            return value(from, key, "{\"font\", \"capitals\", \"pixels\"}", element -> {
                if (!(element instanceof JsonObject one)) return null;
                ResourceLocation font = one.has("font") && one.get("font").isJsonPrimitive() ? ResourceLocation.tryParse(one.get("font").getAsString()) : null;
                Integer capitals = one.has("capitals") ? whole(one.get("capitals"), 1) : null, pixels = one.has("pixels") ? whole(one.get("pixels"), 1) : null;
                return font == null || capitals == null || pixels == null ? null : new Letters(font, capitals, pixels);
            }, otherwise);
        }

        private <T> T value(JsonObject from, String key, String expected, Function<JsonElement, T> reader, @Nullable T otherwise) {
            T value = from.has(key) ? reader.apply(from.get(key)) : null;
            if (value != null) return value;
            if (from.has(key)) warn(key, "expected " + expected);
            if (otherwise == null) throw new IllegalArgumentException("Lexiscope: the style " + id + " has no usable \"" + key + "\"");
            return otherwise;
        }

        private JsonObject object(JsonObject from, String key) {
            if (from.get(key) instanceof JsonObject object) return object;
            if (from.has(key)) warn(key, "expected an object");
            return new JsonObject();
        }

        private void unknown(JsonObject object, Set<String> known, String where) {
            Set<String> others = new HashSet<>(object.keySet());
            others.removeAll(known);
            others.forEach(key -> warn(where + key, "unknown"));
        }

        private void warn(String key, String problem) {
            Constants.LOG.warn("Lexiscope: style {}: {}: {}", id, key, problem);
        }

        @Nullable
        private ResourceLocation texture(JsonElement element) {
            ResourceLocation texture = element.isJsonPrimitive() ? ResourceLocation.tryParse(element.getAsString()) : null;
            return texture != null && exists.test(texture) ? texture : null;
        }

        @Nullable
        private static Component words(JsonElement element) {
            return element.isJsonPrimitive() ? Component.translatableWithFallback(element.getAsString(), element.getAsString()) : null;
        }

        @Nullable
        private static Boolean filter(JsonElement element) {
            return !element.isJsonPrimitive() ? null : Map.of("linear", true, "nearest", false).get(element.getAsString());
        }

        @Nullable
        private static Integer whole(JsonElement element, int least) {
            return element instanceof JsonPrimitive one && one.isNumber() && one.getAsInt() >= least ? one.getAsInt() : null;
        }

        @Nullable
        private static Box box(JsonElement element) {
            int[] four = numbers(element, 4);
            return four == null || four[2] < 1 || four[3] < 1 ? null : new Box(four[0], four[1], four[2], four[3]);
        }

        @Nullable
        private static int[] numbers(JsonElement element, int many) {
            if (!(element instanceof JsonArray array) || array.size() != many) return null;
            List<Integer> all = array.asList().stream().map(one -> whole(one, Integer.MIN_VALUE)).filter(one -> one != null).toList();
            return all.size() == many ? all.stream().mapToInt(one -> one).toArray() : null;
        }

        @Nullable
        private static Integer color(JsonElement element) {
            String text = element.isJsonPrimitive() ? element.getAsString() : "";
            if (!text.matches("#([0-9a-fA-F]{2})?[0-9a-fA-F]{6}")) return null;
            int value = (int) Long.parseLong(text.substring(1), 16);
            return text.length() == 7 ? 0xFF000000 | value : value;
        }
    }
}
