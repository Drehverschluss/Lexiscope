package com.drehverschluss.lexiscope.server;

import com.drehverschluss.lexiscope.Constants;
import com.drehverschluss.lexiscope.Names;
import com.google.gson.Gson;
import com.google.gson.JsonObject;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.entity.EntityType;

/** Texts of the server: everybody reads them in the own language, the console and players without Lexiscope in English (a dedicated server does not load language files of mods). */
final class ServerTexts {
    private static final String PREFIX = "commands.lexiscope.";
    private static final JsonObject ENGLISH = read();

    private ServerTexts() {}

    static MutableComponent of(String key, Object... args) {
        return Component.translatableWithFallback(PREFIX + key, english(key), args);
    }

    static String english(String key) {
        String full = PREFIX + key;
        return ENGLISH.has(full) ? ENGLISH.get(full).getAsString() : full;
    }

    /** The name of a mob, readable from its id where the language file is missing. */
    static MutableComponent name(EntityType<?> type) {
        return Component.translatableWithFallback(type.getDescriptionId(), Names.readable(EntityType.getKey(type).getPath()));
    }

    private static JsonObject read() {
        try (InputStream file = ServerTexts.class.getResourceAsStream("/assets/" + Constants.MOD_ID + "/lang/en_us.json")) {
            return new Gson().fromJson(new InputStreamReader(file, StandardCharsets.UTF_8), JsonObject.class);
        } catch (Exception e) {
            Constants.LOG.warn("Lexiscope: no English texts for the server", e);
            return new JsonObject();
        }
    }
}
