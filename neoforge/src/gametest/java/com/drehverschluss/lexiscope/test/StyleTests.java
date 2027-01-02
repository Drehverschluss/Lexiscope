package com.drehverschluss.lexiscope.test;

import com.drehverschluss.lexiscope.Constants;
import com.drehverschluss.lexiscope.client.Partner;
import com.drehverschluss.lexiscope.client.style.Style;
import com.drehverschluss.lexiscope.client.style.StyleArea;
import com.drehverschluss.lexiscope.client.style.StyleColor;
import com.drehverschluss.lexiscope.client.style.Styles;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import javax.imageio.ImageIO;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.PathPackResources;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.server.packs.resources.MultiPackResourceManager;
import static com.drehverschluss.lexiscope.client.style.StyleColor.*;
import static com.drehverschluss.lexiscope.test.Check.equal;
import static com.drehverschluss.lexiscope.test.Check.that;
import static com.drehverschluss.lexiscope.test.TestList.id;

/** The four built-in styles: complete, the same layout, easy to read. And what resource packs can do. */
final class StyleTests {
    private static final List<String> NAMES = List.of("original", "hudscope", "vanilla", "ashen");
    /** Normal text, and what is only a dot, a check mark or meant to look pale. */
    private static final double TEXT = 4.5, PALE = 3;
    /** About as large as a letter: text has to be readable even at the worst spot of the picture behind it. */
    private static final int SPOT = 12;

    private StyleTests() {}

    static void register() {
        TestList.add("style_files_are_complete_and_have_the_same_layout", helper -> layout());
        TestList.add("style_texts_are_easy_to_read", helper -> contrast());
        TestList.add("style_resource_packs", helper -> packs());
    }

    private static Partner.Window partner(Supplier<ResourceLocation> style) {
        return new Partner.Window() {
            @Override
            public ResourceLocation style() {
                return style.get();
            }

            @Override
            public boolean autoScale() {
                return false;
            }
        };
    }

    private static Style style(String name) {
        return Styles.builtIn(ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, name));
    }

    private static InputStream file(String path) {
        InputStream file = Styles.class.getResourceAsStream(path);
        that(file != null, "file " + path);
        return file;
    }

    private static String text(String path) {
        try (InputStream file = file(path)) {
            return new String(file.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String path(String name) {
        return "/assets/lexiscope/lexiscope/styles/" + name + ".json";
    }

    private static BufferedImage picture(Style style) {
        try (InputStream file = file("/assets/" + style.background().getNamespace() + "/" + style.background().getPath())) {
            return ImageIO.read(file);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void layout() {
        Style original = style("original");
        for (String name : NAMES) {
            Style style = style(name);
            JsonObject file = JsonParser.parseString(text(path(name))).getAsJsonObject();
            equal(file.getAsJsonObject("colors").keySet(), Stream.of(StyleColor.values()).map(StyleColor::key).collect(Collectors.toSet()), "colors in the file of " + name);
            BufferedImage picture = picture(style);
            equal(List.of(picture.getWidth(), picture.getHeight()), List.of(style.width(), style.height()), "size of the picture of " + name);
            equal(List.of(style.width(), style.height(), style.fonts()), List.of(original.width(), original.height(), original.fonts()), "size and fonts of " + name);
            for (StyleArea area : StyleArea.values()) {
                Style.Box box = style.area(area), same = original.area(area);
                that(box.x() >= 0 && box.y() >= 0 && box.x() + box.width() <= style.width() && box.y() + box.height() <= style.height(), name + ": " + area + " is inside of the picture");
                // Only the two bars beside the model stand a little further left or right.
                if (area != StyleArea.FILTER && area != StyleArea.NUMBERS) equal(box, same, name + ": " + area);
                equal(List.of(box.y(), box.height()), List.of(same.y(), same.height()), name + ": height of " + area);
            }
            for (String language : List.of("en_us", "de_de")) for (String key : List.of("", ".description")) {
                that(text("/assets/lexiscope/lang/" + language + ".json").contains("\"lexiscope.style." + name + key + "\""), "name of " + name + key + " in " + language);
            }
        }
    }

    // ------------------------------------------------------------ contrast, as WCAG defines it

    private static double part(int value) {
        double c = value / 255.0;
        return c <= 0.04045 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4);
    }

    private static double light(int rgb) {
        return 0.2126 * part(rgb >> 16 & 255) + 0.7152 * part(rgb >> 8 & 255) + 0.0722 * part(rgb & 255);
    }

    private static double contrast(double a, double b) {
        return (Math.max(a, b) + 0.05) / (Math.min(a, b) + 0.05);
    }

    /** The darkest and the brightest spot. */
    private static double[] spots(BufferedImage picture, Style.Box box) {
        double darkest = 1, brightest = 0;
        for (int y = box.y(); y + SPOT <= box.y() + box.height(); y += SPOT) for (int x = box.x(); x + SPOT <= box.x() + box.width(); x += SPOT) {
            int[] sum = new int[3];
            for (int i = 0; i < SPOT * SPOT; i++) {
                int rgb = picture.getRGB(x + i % SPOT, y + i / SPOT);
                for (int c = 0; c < 3; c++) sum[c] += rgb >> 16 - 8 * c & 255;
            }
            double light = light(sum[0] / (SPOT * SPOT) << 16 | sum[1] / (SPOT * SPOT) << 8 | sum[2] / (SPOT * SPOT));
            darkest = Math.min(darkest, light);
            brightest = Math.max(brightest, light);
        }
        return new double[] {darkest, brightest};
    }

    /** All problems of one style. */
    private static final class Reading {
        private final String name;
        private final Style style;
        private final BufferedImage picture;
        private final List<String> wrong = new ArrayList<>();
        private double lowest = 99;

        Reading(String name) {
            this.name = name;
            style = style(name);
            picture = picture(style);
        }

        private void check(StyleColor text, double behind, String where, double least) {
            double contrast = contrast(light(style.color(text)), behind);
            if (least == TEXT) lowest = Math.min(lowest, contrast);
            if (contrast < least) wrong.add(String.format(Locale.ROOT, "%s: %s on %s only has %.2f", name, text.key(), where, contrast));
        }

        void on(StyleColor fill, double least, StyleColor... texts) {
            for (StyleColor text : texts) check(text, light(style.color(fill)), fill.key(), least);
        }

        /** Straight on the picture. */
        void in(Style.Box box, String where, double least, StyleColor... texts) {
            for (double spot : spots(picture, box)) for (StyleColor text : texts) check(text, spot, where, least);
        }

        /** A fill one can see through. */
        void through(StyleColor fill, StyleArea area, StyleColor text) {
            double alpha = (style.color(fill) >>> 24) / 255.0;
            for (double spot : spots(picture, style.area(area))) check(text, light(style.color(fill)) * alpha + spot * (1 - alpha), fill.key(), TEXT);
        }
    }

    private static void contrast() {
        List<String> wrong = new ArrayList<>();
        for (String name : NAMES) {
            Reading read = new Reading(name);
            for (StyleColor fill : List.of(BUTTON_FILL, BUTTON_HOVER_FILL)) {
                read.on(fill, TEXT, BUTTON_TEXT, ROW_TIER);
                read.on(fill, PALE, ROW_NEW);
            }
            read.on(SELECTED_FILL, TEXT, SELECTED_TEXT, ROW_TIER_SELECTED, ROW_NEW_SELECTED);
            read.on(SEARCH_FILL, TEXT, SEARCH_TEXT, SEARCH_HINT);
            read.on(SEARCH_MARKED, TEXT, SEARCH_TEXT);
            read.on(BOX_FILL, PALE, BOX_CHECK);
            read.on(BOX_FILL_SELECTED, PALE, BOX_CHECK_SELECTED);
            read.on(GRID_FILL, TEXT, GRID_TEXT);
            read.on(PROBLEM_FILL, TEXT, PROBLEM_TEXT, PROBLEM_ID);
            for (StyleColor fill : List.of(BUTTON_FILL, BUTTON_HOVER_FILL)) read.on(fill, PALE, ROW_PIN);
            read.on(SELECTED_FILL, PALE, ROW_PIN_SELECTED);
            for (StyleColor fill : List.of(MAP_FILL, MAP_HOVER_FILL)) read.on(fill, TEXT, MAP_TEXT, MAP_PIN);
            read.on(MAP_OFF_FILL, TEXT, MAP_OFF_TEXT);
            read.on(TAB_FILL, TEXT, TAB_TEXT);
            read.on(TAB_HOVER_FILL, TEXT, TAB_TEXT);
            read.on(TAB_SELECTED_FILL, TEXT, TAB_SELECTED_TEXT);
            for (StyleColor fill : List.of(TAB_FILL, TAB_HOVER_FILL, TAB_DOT)) read.on(fill, PALE, TAB_DOT_BORDER);
            read.on(TAB_SELECTED_FILL, PALE, TAB_DOT);
            for (StyleColor fill : List.of(QUEST_FILL, QUEST_HOVER_FILL)) read.on(fill, TEXT, QUEST_TEXT);
            for (StyleColor fill : List.of(PAGE_SELECTED_FILL, PAGE_HOVER_FILL)) {
                read.on(fill, TEXT, PAGE_TEXT, PAGE_BODY, PAGE_NOTE, PAGE_ID, PAGE_ID_BAD);
                read.on(fill, PALE, PAGE_FAINT);
            }
            read.in(read.style.area(StyleArea.FILTER), "the left bar", TEXT, PANEL_HEAD);
            read.in(read.style.area(StyleArea.NUMBERS), "the right bar", TEXT, PANEL_HEAD, PANEL_TEXT, PANEL_NOTE);
            read.in(read.style.area(StyleArea.HEADER), "the line above the list", TEXT, LEATHER_HEAD, LEATHER_NOTE);
            read.in(read.style.area(StyleArea.LIST), "the place of the list", TEXT, LEATHER_HEAD, LEATHER_NOTE, LEATHER_TEXT, LEATHER_ID, LEATHER_GOOD, LEATHER_BAD);
            Style.Box page = read.style.area(StyleArea.PAGE);
            read.in(page, "the page", TEXT, PAGE_TEXT);
            // Only the name stands in the first line, where the scroll is darker.
            Style.Box below = new Style.Box(page.x(), page.y() + 38, page.width(), page.height() - 38);
            read.in(below, "the page", TEXT, PAGE_BODY, PAGE_NOTE, PAGE_TIER, PAGE_ID, PAGE_ID_BAD, PAGE_DONE, PAGE_WAITING);
            read.in(below, "the page", PALE, PAGE_FAINT);
            read.through(NO_MODEL_FILL, StyleArea.MODEL, NO_MODEL_TEXT);
            TestMod.LOG.info("Style {}: the lowest contrast of normal text is {}", name, String.format(Locale.ROOT, "%.2f", read.lowest));
            wrong.addAll(read.wrong);
        }
        that(wrong.isEmpty(), String.join("\n", wrong));
    }

    // ------------------------------------------------------------ resource packs

    private static PackResources pack(Path folder, String name, Map<String, String> styles) throws IOException {
        for (Map.Entry<String, String> one : styles.entrySet()) {
            ResourceLocation id = id(one.getKey());
            Path file = folder.resolve(name).resolve("assets/" + id.getNamespace() + "/lexiscope/styles/" + id.getPath() + ".json");
            Files.createDirectories(file.getParent());
            Files.writeString(file, one.getValue());
        }
        return new PathPackResources(new PackLocationInfo(name, Component.literal(name), PackSource.BUILT_IN, Optional.empty()), folder.resolve(name));
    }

    private static void load(PackResources... packs) {
        try (MultiPackResourceManager resources = new MultiPackResourceManager(PackType.CLIENT_RESOURCES, List.of(packs))) {
            Styles.load(resources);
        }
    }

    private static List<String> known() {
        return Styles.all().stream().map(style -> style.id().toString()).toList();
    }

    private static void packs() {
        try {
            Path folder = Files.createTempDirectory("lexiscope-styles");
            PackResources own = pack(folder, "own", NAMES.stream().collect(Collectors.toMap(name -> "lexiscope:" + name, name -> text(path(name)))));
            // Only whether the pictures are there matters.
            for (String name : NAMES) {
                Path picture = folder.resolve("own/assets/lexiscope").resolve(style(name).background().getPath());
                Files.createDirectories(picture.getParent());
                Files.createFile(picture);
            }
            load(own);
            equal(known(), List.of("lexiscope:original", "lexiscope:hudscope", "lexiscope:vanilla", "lexiscope:ashen"), "the built-in ones in their order");

            PackResources pack = pack(folder, "pack", Map.of(
                    "mypack:night", "{\"name\": \"Night\", \"colors\": {\"button_fill\": \"#102030\", \"button_text\": \"blue\", \"no_color\": \"#FFFFFF\"}}",
                    "mypack:large", "{\"order\": 5, \"background\": {\"width\": 2880, \"height\": 1620}, \"areas\": {\"list\": [1, 2, 3, 4]}}",
                    "mypack:broken", "{\"name\": ", "mypack:list", "[]",
                    "lexiscope:hudscope", "{\"colors\": {\"button_fill\": \"#000000\"}}", "lexiscope:ashen", "nonsense"));
            load(own, pack);
            equal(known(), List.of("mypack:large", "lexiscope:original", "lexiscope:hudscope", "lexiscope:vanilla", "lexiscope:ashen", "mypack:night"), "styles of a pack appear on their own, broken ones don't");
            Style original = style("original"), night = Styles.find("mypack:night"), hudscope = Styles.find("lexiscope:hudscope"), large = Styles.find("mypack:large");
            equal(night.name().getString(), "Night", "plain text as a name");
            equal(night.color(BUTTON_FILL), 0xFF102030, "own color");
            equal(night.color(BUTTON_TEXT), original.color(BUTTON_TEXT), "a wrong color comes from the original style");
            equal(night.color(PAGE_TEXT), original.color(PAGE_TEXT), "a missing one as well");
            equal(List.of(hudscope.color(BUTTON_FILL), hudscope.color(PAGE_TEXT), hudscope.background(), hudscope.order()), List.of(0xFF000000, style("hudscope").color(PAGE_TEXT), style("hudscope").background(), 20), "a pack changes one color of a built-in style");
            equal(Styles.find("lexiscope:ashen").color(BUTTON_FILL), style("ashen").color(BUTTON_FILL), "a broken file of a pack does not take the built-in style away");
            equal(large.area(StyleArea.PAGE), new Style.Box(1916, 176, 736, 1244), "places for another size of the picture");
            equal(List.of(large.area(StyleArea.LIST), large.pedestalX()), List.of(new Style.Box(1, 2, 3, 4), 906), "own place");

            equal(Styles.find("mypack:broken").id(), Styles.ORIGINAL, "a broken style is the original one");
            load(own);
            equal(Styles.find("mypack:night").id(), Styles.ORIGINAL, "without its pack as well");

            // Another mod leads, whatever the player has chosen.
            that(Styles.canChoose(), "players choose");
            try {
                Partner.set(partner(() -> id("lexiscope:vanilla")));
                equal(Styles.active().id(), id("lexiscope:vanilla"), "another mod says which style");
                that(!Styles.canChoose(), "then nobody can choose here");
                Partner.set(partner(() -> id("other:unknown")));
                equal(Styles.active().id(), Styles.ORIGINAL, "a style Lexiscope doesn't have");
                equal(Partner.autoScale(), false, "its setting for the GUI scale");
                Partner.set(partner(() -> { throw new NoSuchMethodError("thrown on purpose by the test"); }));
                that(Partner.style() == null && Partner.autoScale() == null && Styles.canChoose(), "a mod in another version only loses its own say");
            } finally {
                Partner.set(null);
            }
            that(Styles.canChoose(), "without it players choose again");
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
