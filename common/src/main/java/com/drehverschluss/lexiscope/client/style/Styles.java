package com.drehverschluss.lexiscope.client.style;

import com.drehverschluss.lexiscope.Constants;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;

/** All style files of all resource packs. */
public final class Styles {
    public static final ResourceLocation ORIGINAL = ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "original");
    private static final FileToIdConverter FILES = FileToIdConverter.json(Constants.MOD_ID + "/styles");
    /** The file inside of Lexiscope. Every other file only says what is different, and a broken resource pack changes nothing. */
    private static final Style BUILT_IN = builtIn();

    private static Map<ResourceLocation, Style> styles = Map.of();

    private Styles() {}

    private static Style builtIn() {
        String path = "/assets/" + Constants.MOD_ID + "/" + FILES.idToFile(ORIGINAL).getPath();
        try (InputStream file = Styles.class.getResourceAsStream(path)) {
            return Style.read(ORIGINAL, JsonParser.parseReader(new InputStreamReader(file, StandardCharsets.UTF_8)).getAsJsonObject(), null, texture -> true);
        } catch (IOException e) {
            throw new IllegalStateException("Lexiscope: can't read " + path, e);
        }
    }

    public static void load(ResourceManager resources) {
        Map<ResourceLocation, Style> found = new HashMap<>();
        FILES.listMatchingResources(resources).forEach((file, resource) -> {
            ResourceLocation id = FILES.fileToId(file);
            try (Reader reader = resource.openAsReader()) {
                if (!(JsonParser.parseReader(reader) instanceof JsonObject object)) throw new JsonParseException("not an object");
                found.put(id, Style.read(id, object, BUILT_IN, texture -> resources.getResource(texture).isPresent()));
            } catch (IOException | RuntimeException e) {
                Constants.LOG.warn("Lexiscope: leaving out the style {} of {}: {}", id, resource.sourcePackId(), e.toString());
            }
        });
        styles = Map.copyOf(found);
    }

    /** The style to draw with. */
    public static Style active() {
        return styles.getOrDefault(ORIGINAL, BUILT_IN);
    }
}
