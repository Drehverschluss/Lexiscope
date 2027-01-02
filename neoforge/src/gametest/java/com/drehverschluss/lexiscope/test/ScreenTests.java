package com.drehverschluss.lexiscope.test;

import com.drehverschluss.lexiscope.client.EntryList;
import com.drehverschluss.lexiscope.client.EntryList.Section;
import com.drehverschluss.lexiscope.client.ScreenMemory;
import com.drehverschluss.lexiscope.client.ScreenTexts;
import com.drehverschluss.lexiscope.client.style.Style;
import com.drehverschluss.lexiscope.client.style.StyleArea;
import com.drehverschluss.lexiscope.client.style.StyleColor;
import com.drehverschluss.lexiscope.client.style.Styles;
import com.drehverschluss.lexiscope.codex.MobKind;
import com.drehverschluss.lexiscope.data.MobEntry.Model;
import com.drehverschluss.lexiscope.data.MobEntry.Place;
import com.drehverschluss.lexiscope.data.Range;
import com.drehverschluss.lexiscope.network.CodexList;
import com.drehverschluss.lexiscope.network.CodexList.Line;
import com.drehverschluss.lexiscope.network.MobDetails;
import com.drehverschluss.lexiscope.places.PlaceOrigin;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import static com.drehverschluss.lexiscope.test.Check.equal;
import static com.drehverschluss.lexiscope.test.Check.that;
import static com.drehverschluss.lexiscope.test.TestList.id;

/** Everything of the screen that works without a window. */
final class ScreenTests {
    private ScreenTests() {}

    static void register() {
        TestList.add("screen_list_order_and_filter", helper -> list());
        TestList.add("screen_list_without_tiers", helper -> dimensions());
        TestList.add("screen_memory", helper -> memory());
        TestList.add("screen_places", helper -> places());
        TestList.add("screen_numbers", helper -> numbers());
        TestList.add("screen_style_file_is_complete", helper -> style());
        StyleTests.register();
        TestList.add("screen_list_with_level_and_model", ScreenTests::wire);
    }

    static Line boss(EntityType<?> type, int tier, int level, String mod, String dimension) {
        return new Line(type, true, false, tier, level, MobKind.HOSTILE, mod, Optional.ofNullable(dimension).map(TestList::id), Optional.empty(), List.of(), Optional.empty());
    }

    private static String name(Line line) {
        return EntityType.getKey(line.type()).getPath();
    }

    private static List<String> names(List<Line> lines) {
        return lines.stream().map(ScreenTests::name).toList();
    }

    private static void list() {
        List<Line> lines = List.of(boss(EntityType.COW, 0, 99, "Farm", null), boss(EntityType.ZOMBIE, 2, 10, "Crypt", null), boss(EntityType.BAT, 2, 10, "Farm", null), boss(EntityType.WOLF, 2, 5, "Crypt", null),
                boss(EntityType.PIG, 1, 50, "Farm", null), new Line(EntityType.FOX, false, false, 0, 0, MobKind.ANIMALS, "Farm", Optional.empty(), Optional.empty(), List.of(), Optional.empty()));
        List<Line> sorted = Section.BOSSES.of(lines, ScreenTests::name);
        equal(names(sorted), List.of("pig", "wolf", "bat", "zombie", "cow"), "tier, level, name, without a tier last, no normal mobs");
        equal(Section.BOSSES.choices(sorted), List.of(new EntryList.All(), new EntryList.Tier(1), new EntryList.Tier(2), new EntryList.Tier(0)), "only tiers that exist");
        equal(names(shown(sorted, new EntryList.Tier(2), "", false)), List.of("wolf", "bat", "zombie"), "one tier");
        equal(names(shown(sorted, new EntryList.All(), "  CRYPT ", false)), List.of("wolf", "zombie"), "name of the mod");
        equal(names(shown(sorted, new EntryList.All(), "farm b", false)), List.of("bat"), "every word counts");
        equal(names(shown(sorted, new EntryList.Tier(2), "crypt", true)), List.of("zombie"), "all filters together, the wolf is defeated");
        Map<EntityType<?>, String> german = Map.of(EntityType.COW, "Zoglin", EntityType.PIG, "Wächter", EntityType.BAT, "Wolf", EntityType.FOX, "Ähre");
        equal(Section.MOBS.of(german.keySet().stream().map(type -> new Line(type, false, false, 0, 0, MobKind.ANIMALS, "", Optional.empty(), Optional.empty(), List.of(), Optional.empty())).toList(), line -> german.get(line.type())).stream().map(line -> german.get(line.type())).toList(),
                List.of("Ähre", "Wächter", "Wolf", "Zoglin"), "letters with dots stand where people look for them");
        equal(shown(sorted, new EntryList.All(), "nobody", false), List.of(), "nothing fits");
    }

    private static List<Line> shown(List<Line> sorted, EntryList.Choice choice, String search, boolean onlyUndefeated) {
        return EntryList.shown(sorted, choice, search, onlyUndefeated, entry -> entry.type() == EntityType.WOLF, ScreenTests::name);
    }

    private static void dimensions() {
        List<Line> bosses = Section.BOSSES.of(List.of(boss(EntityType.COW, 0, 0, "", "minecraft:the_end"), boss(EntityType.PIG, 0, 0, "", null), boss(EntityType.BAT, 0, 0, "", "other:moon"),
                boss(EntityType.WOLF, 0, 0, "", "minecraft:overworld")), ScreenTests::name);
        equal(Section.BOSSES.choices(bosses), List.of(new EntryList.All(), new EntryList.Dimension(Optional.of(id("minecraft:overworld"))), new EntryList.Dimension(Optional.of(id("minecraft:the_end"))),
                new EntryList.Dimension(Optional.of(id("other:moon"))), new EntryList.Dimension(Optional.empty())), "dimensions instead of tiers");
        equal(names(shown(bosses, new EntryList.Dimension(Optional.empty()), "", false)), List.of("pig"), "place unknown");
        equal(Section.BOSSES.choices(List.of()), List.of(new EntryList.All()), "no bosses at all");
    }

    private static void memory() {
        try {
            Path folder = Files.createTempDirectory("lexiscope"), file = folder.resolve("new/client.json");
            ResourceLocation wither = id("minecraft:wither"), dragon = id("minecraft:ender_dragon"), other = id("other:boss");
            ScreenMemory memory = new ScreenMemory(file);
            memory.seen(List.of(wither, dragon));
            that(!memory.isNew(wither) && memory.selected(Section.BOSSES).isEmpty(), "the first list makes nothing new");
            memory.select(Section.BOSSES, dragon);
            memory.select(Section.MOBS, id("minecraft:cow"));
            memory.open(Section.MOBS);
            memory.save();
            memory = new ScreenMemory(file);
            equal(memory.selected(Section.BOSSES), Optional.of(dragon), "selected after a restart");
            equal(memory.section() + " " + memory.selected(Section.MOBS).orElseThrow(), "MOBS minecraft:cow", "the other list, and that it was open");
            memory.seen(List.of(wither, dragon, other));
            that(memory.isNew(other) && !memory.isNew(wither), "only the boss that came later");
            memory.seen(List.of(wither));
            memory.save();
            memory = new ScreenMemory(file);
            that(memory.isNew(other), "still new after a restart, also if it was away in between");
            memory.select(Section.BOSSES, other);
            that(!memory.isNew(other), "no longer new once it was selected");
            for (String broken : List.of("", "[]", "{}", "{\"known\": 5, \"new\": []}", "{\"known\": [\"a b\"], \"new\": []}", "{\"known\": [[]], \"new\": []}")) {
                Files.writeString(file, broken);
                memory = new ScreenMemory(file);
                memory.seen(List.of(wither));
                that(!memory.isNew(wither) && memory.selected(Section.BOSSES).isEmpty(), "starts over with " + broken);
            }
            Files.delete(file);
            Files.delete(file.getParent());
            Files.delete(folder);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static Place place(Place.Kind kind, String id, String dimension) {
        return new Place(kind, Optional.ofNullable(id).map(TestList::id), Optional.ofNullable(dimension).map(TestList::id));
    }

    private static List<String> texts(Optional<PlaceOrigin> origin, int more, boolean searching, Place... places) {
        return ScreenTexts.places(new MobDetails.Places(origin, List.of(places), more, searching)).stream().map(line -> (line.main() ? "" : "- ") + line.text()).toList();
    }

    private static void places() {
        Optional<PlaceOrigin> found = Optional.of(PlaceOrigin.FOUND), file = Optional.of(PlaceOrigin.BUILT_IN);
        String over = "minecraft:overworld";
        equal(texts(Optional.empty(), 0, false), List.of("- Unknown"), "unknown");
        equal(texts(Optional.empty(), 0, true), List.of("- Still searching ..."), "searching");
        equal(texts(file, 0, false), List.of("- Never appears by itself"), "nowhere");
        equal(texts(file, 0, false, place(Place.Kind.SUMMONED, null, "minecraft:the_nether")), List.of("Has to be summoned"), "summoned, the dimension says nothing then");
        equal(texts(found, 0, false, place(Place.Kind.NATURAL, null, over)), List.of("Almost everywhere", "- Overworld"), "almost everywhere");
        equal(texts(file, 0, false, place(Place.Kind.NATURAL, null, "minecraft:the_end")), List.of("Appears by itself", "- The End"), "a file says naturally");
        equal(texts(file, 0, false, place(Place.Kind.BIOME, "minecraft:deep_dark", over), place(Place.Kind.STRUCTURE, "minecraft:ancient_city", over)), List.of("Ancient City", "Biome: Deep Dark", "- Overworld"), "both in one dimension");
        equal(texts(found, 7, true, place(Place.Kind.STRUCTURE, "other:lost_tower", "other:moon_base"), place(Place.Kind.BIOME, "minecraft:plains", over)),
                List.of("Lost Tower", "- Moon Base", "Biome: Plains", "- Overworld", "- and 7 more places", "- Still searching for more ..."), "two dimensions, names without a text, more places");
        Place[] biomes = Stream.of("plains", "desert", "swamp", "taiga", "jungle").map(one -> place(Place.Kind.BIOME, "minecraft:" + one, over)).toArray(Place[]::new);
        equal(texts(found, 0, false, biomes), List.of("Biomes: Desert, Jungle, Plains and 2 more", "- Overworld"), "many biomes");
        equal(ScreenTexts.places(new MobDetails.Places(found, List.of(biomes), 0, false)).getFirst().hover(), List.of("Desert", "Jungle", "Plains", "Swamp", "Taiga"), "all of them in the hover text");
    }

    private static void numbers() {
        equal(ScreenTexts.number(7200, ScreenTexts.locale("en_us")), "7,200", "English");
        equal(ScreenTexts.number(7200.25, ScreenTexts.locale("de_de")), "7.200,2", "German");
        equal(ScreenTexts.range(new Range(3, 8.5), Locale.US), "3–8.5", "range");
        equal(ScreenTexts.range(new Range(3, 3.001), Locale.US), "3", "a range nobody can see");
    }

    private static void style() {
        Style style = Styles.builtIn(Styles.ORIGINAL); // throws if something is missing in the file
        for (StyleArea area : StyleArea.values()) {
            Style.Box box = style.area(area);
            that(box.x() >= 0 && box.y() >= 0 && box.x() + box.width() <= style.width() && box.y() + box.height() <= style.height(), area + " is inside of the picture");
        }
        equal(style.color(StyleColor.SELECTED_FILL), 0xFFE0B65A, "color of the design");
        for (int scale = 1; scale <= 4; scale++) for (Style.Letters letters : List.of(style.fonts(scale).text(), style.fonts(scale).heading())) {
            String file = "/assets/" + letters.font().getNamespace() + "/font/" + letters.font().getPath();
            that(letters.font().getNamespace().equals("minecraft") || Styles.class.getResource(file + ".json") != null && Styles.class.getResource(file + ".ttf") != null, "font file " + letters.font());
            that(style.fonts(scale).heading().capitals() > style.fonts(scale).text().capitals(), "headings are larger at GUI scale " + scale);
        }
        equal(style.fonts(6), new Style.Fonts(new Style.Letters(id("lexiscope:jersey_15"), 30, 4), new Style.Letters(id("lexiscope:jersey_20"), 40, 6)), "GUI scale 6 is 3 with every dot doubled");
        equal(style.fonts(5).text().capitals(), 20, "GUI scale 5 is 2 doubled, 3 would be too large");
        equal(style.width() * 270, style.height() * 480, "the picture has the shape of the screen");
    }

    private static void wire(GameTestHelper helper) {
        CodexList list = new CodexList(List.of(boss(EntityType.WITHER, 6, 300, "Minecraft", "minecraft:the_nether"),
                new Line(EntityType.COW, false, false, 0, 0, MobKind.WATER, "Minecraft", Optional.empty(), Optional.of(new Model(1.5F, List.of(0.5F, -1F), 180)), List.of(1, 5), Optional.empty()),
                new Line(EntityType.PIG, false, false, 0, 0, MobKind.SPECIAL, "Farm", Optional.empty(), Optional.empty(), List.of(1, 2, 5, 10), Optional.of(new CodexList.Special(3, id("farm:lexiscope_group/gold"), "Gold", "Somewhere", "")))), Optional.empty(), true);
        equal(TestList.overTheWire(helper, CodexList.STREAM_CODEC, list, 200), list, "list with level and model");
    }
}
