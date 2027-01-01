package com.drehverschluss.lexiscope.client.style;

import com.drehverschluss.lexiscope.Constants;
import com.drehverschluss.lexiscope.platform.ClientServices;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;

/** All style files of all resource packs, and which one is used. */
public final class Styles {
    public static final ResourceLocation ORIGINAL = ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "original");
    private static final FileToIdConverter FILES = FileToIdConverter.json(Constants.MOD_ID + "/styles");
    /** The file inside of Lexiscope. Every other file only says what is different, and a broken resource pack changes nothing. */
    private static final Style BUILT_IN = builtIn(ORIGINAL);

    /** By the id as a text, like in the config. */
    private static Map<String, Style> styles = Map.of(ORIGINAL.toString(), BUILT_IN);
    private static boolean isLoaded;
    /** What the log has already named as missing. */
    private static String missing = "";
    /** Another mod that says which style to use. */
    private static Supplier<ResourceLocation> leader = () -> null;

    private Styles() {}

    /** A style as it is inside of Lexiscope, without any resource pack. */
    public static Style builtIn(ResourceLocation id) {
        String path = "/assets/" + id.getNamespace() + "/" + FILES.idToFile(id).getPath();
        try (InputStream file = Styles.class.getResourceAsStream(path)) {
            return Style.read(id, JsonParser.parseReader(new InputStreamReader(file, StandardCharsets.UTF_8)).getAsJsonObject(), id.equals(ORIGINAL) ? null : BUILT_IN, texture -> true);
        } catch (IOException e) {
            throw new IllegalStateException("Lexiscope: can't read " + path, e);
        }
    }

    public static void load(ResourceManager resources) {
        Map<String, Style> found = new HashMap<>(Map.of(ORIGINAL.toString(), BUILT_IN));
        // The pack at the bottom comes first, so a pack only has to say what it changes about a style.
        FILES.listMatchingResourceStacks(resources).forEach((file, stack) -> {
            ResourceLocation id = FILES.fileToId(file);
            Style style = null;
            for (Resource resource : stack) {
                try (Reader reader = resource.openAsReader()) {
                    if (!(JsonParser.parseReader(reader) instanceof JsonObject object)) throw new JsonParseException("not an object");
                    style = Style.read(id, object, style == null ? BUILT_IN : style, texture -> resources.getResource(texture).isPresent());
                } catch (IOException | RuntimeException e) {
                    Constants.LOG.warn("Lexiscope: leaving out the style {} of {}: {}", id, resource.sourcePackId(), e.toString());
                }
            }
            if (style != null) found.put(id.toString(), style);
        });
        styles = Map.copyOf(found);
        missing = "";
        isLoaded = true;
    }

    /** For a selection. */
    public static List<Style> all() {
        return styles.values().stream().sorted(Comparator.comparingInt(Style::order).thenComparing(style -> style.name().getString()).thenComparing(Style::id)).toList();
    }

    /** The style with this id. If there is none, for example because its resource pack is off, the original one and a line in the log. */
    public static Style find(String id) {
        Style style = styles.get(id);
        if (style != null) return style;
        if (isLoaded && !missing.equals(id)) {
            missing = id;
            Constants.LOG.warn("Lexiscope: there is no style {}, using {} instead. Known: {}", id, ORIGINAL, all().stream().map(one -> one.id().toString()).toList());
        }
        return styles.get(ORIGINAL.toString());
    }

    /** The style to draw with. */
    public static Style active() {
        ResourceLocation led = led();
        return find(led == null ? ClientServices.CLIENT.style() : led.toString());
    }

    // ------------------------------------------------------------ choosing

    /**
     * For a mod whose screens belong together with this one. As long as it names a style, players can't choose one here. Their own choice stays in the config and
     * is valid again without the other mod.
     *
     * @param other asked for every picture, so it has to be quick. Null if it has nothing to say
     */
    public static void follow(Supplier<ResourceLocation> other) {
        leader = other;
    }

    public static boolean canChoose() {
        return led() == null;
    }

    /** An error of the other mod only takes away its own say. */
    @Nullable
    private static ResourceLocation led() {
        try {
            return leader.get();
        } catch (RuntimeException | LinkageError e) {
            leader = () -> null;
            Constants.LOG.error("Lexiscope: the style is not given by another mod any more until the next start, it throws an error", e);
            return null;
        }
    }

    public static void choose(Style style) {
        ClientServices.CLIENT.setStyle(style.id().toString());
    }

    /** The one after the active one, and after the last one the first. */
    public static void chooseNext() {
        List<Style> all = all();
        choose(all.get((all.indexOf(active()) + 1) % all.size()));
    }
}
