package com.drehverschluss.lexiscope.network;

import com.drehverschluss.lexiscope.Constants;
import com.drehverschluss.lexiscope.codex.BossSteps;
import com.drehverschluss.lexiscope.codex.Codex;
import com.drehverschluss.lexiscope.codex.CodexMob;
import com.drehverschluss.lexiscope.codex.EntryKey;
import com.drehverschluss.lexiscope.codex.MobKind;
import com.drehverschluss.lexiscope.codex.Steps;
import com.drehverschluss.lexiscope.data.GroupFiles;
import com.drehverschluss.lexiscope.data.MobEntry.Model;
import com.drehverschluss.lexiscope.places.PlaceIndex;
import com.drehverschluss.lexiscope.quests.Quests;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.ToIntFunction;
import javax.annotation.Nullable;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;

/**
 * Server to client, when joining, after {@code /reload} and when the player has found another boss: all bosses and mobs, a few bytes each. Everything else only comes on
 * request.
 *
 * @param scanner which scanner shows what about a boss, empty if nothing about bosses is hidden
 * @param scans a normal mob in range of a danger scanner counts like the first kill
 * @param hiddenQuests for every tier the quests of the bosses the player has not found yet. Only numbers, and only if there are any
 */
public record CodexList(List<Line> lines, Optional<BossSteps> scanner, boolean scans, Map<Integer, Quests.Count> hiddenQuests) implements CustomPacketPayload {
    public static final Type<CodexList> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "list"));
    public static final StreamCodec<RegistryFriendlyByteBuf, CodexList> STREAM_CODEC = StreamCodec.ofMember(CodexList::write, CodexList::read);

    public CodexList(List<Line> lines, Optional<BossSteps> scanner, boolean scans) {
        this(lines, scanner, scans, Map.of());
    }

    /**
     * What a player can do to learn more about a boss. Also says where it lives, but only as much as somebody needs who wants to scan it.
     *
     * @param least the lowest tier of a danger scanner that works there, 1 if all of them do, 0 if none does
     * @param inStructure its structure can be scanned, otherwise only the boss itself
     */
    public record Clue(int least, boolean inStructure) {}

    /**
     * @param type null for a boss the player has not found yet, see {@link #hidden}
     * @param tier 1 to 6, 0 without one
     * @param level the highest level of a boss, 0 if nobody knows levels
     * @param model what a file says about the picture. Part of the list so that the picture never jumps when the details arrive
     * @param steps how many kills show how much, see {@link Steps}. Empty if everything is open
     * @param special for an entry that stands for several mobs, {@code type} is only its picture then
     * @param found the player has discovered a structure of this boss
     * @param clue only if something about this boss is still hidden
     * @param number only for a hidden one: its place among the others. It says nothing about which boss it is
     * @param quests the ids a file gives it, mostly empty. The client finds all other quests by itself
     */
    public record Line(@Nullable EntityType<?> type, boolean boss, boolean miniboss, int tier, int level, MobKind kind, String modName, Optional<ResourceLocation> dimension, Optional<Model> model, List<Integer> steps,
            Optional<Special> special, boolean found, Optional<Clue> clue, int number, List<String> quests) {
        public Line(EntityType<?> type, boolean boss, boolean miniboss, int tier, int level, MobKind kind, String modName, Optional<ResourceLocation> dimension, Optional<Model> model, List<Integer> steps, Optional<Special> special) {
            this(type, boss, miniboss, tier, level, kind, modName, dimension, model, steps, special, false, Optional.empty(), 0, List.of());
        }

        /** A boss of which the player may only know that it is there. */
        public static Line hidden(int number, int tier, Clue clue) {
            return new Line(null, true, false, tier, 0, MobKind.HOSTILE, "", Optional.empty(), Optional.empty(), List.of(), Optional.empty(), false, Optional.of(clue), number, List.of());
        }

        /** The same boss for one player. */
        public Line seen(boolean withLevel, boolean found, Optional<Clue> clue) {
            return new Line(type, boss, miniboss, tier, withLevel ? level : 0, kind, modName, dimension, model, steps, special, found, clue, number, quests);
        }

        public boolean isHidden() {
            return type == null;
        }

        public int key() {
            if (type == null) return EntryKey.hidden(number);
            return special.map(one -> EntryKey.group(one.number)).orElseGet(() -> EntryKey.of(type));
        }

        public ResourceLocation id() {
            if (type == null) return ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "hidden/" + number);
            return special.map(Special::id).orElseGet(() -> EntityType.getKey(type));
        }
    }

    /**
     * All texts are translation keys or plain text, or empty.
     *
     * @param number its place among the special entries of the server
     */
    public record Special(int number, ResourceLocation id, String name, String about, String drops) {}

    /**
     * @param levels asked for bosses only
     * @param byKills players unlock normal mobs by kills
     * @param scans see {@link CodexList}
     */
    public static CodexList of(Codex codex, PlaceIndex places, ToIntFunction<CodexMob> levels, boolean byKills, boolean scans) {
        return new CodexList(codex.entries().stream().map(mob -> line(mob, places, levels, byKills)).toList(), Optional.empty(), scans);
    }

    /** The dimension is only sent for bosses, the screen sorts them by it. Without a file it is the one of the first place. */
    private static Line line(CodexMob mob, PlaceIndex places, ToIntFunction<CodexMob> levels, boolean byKills) {
        Optional<ResourceLocation> dimension = !mob.isBoss() ? Optional.empty() : mob.files().flatMap(files -> files.entry().dimension())
                .or(() -> places.of(mob.id()).flatMap(known -> known.places().stream().flatMap(place -> place.dimension().stream()).findFirst()));
        return new Line(mob.type(), mob.isBoss(), mob.miniboss(), mob.tier(), mob.isBoss() ? levels.applyAsInt(mob) : 0, mob.kind(), mob.modName(), dimension, mob.files().flatMap(files -> files.entry().model()),
                byKills ? mob.steps() : List.of(), mob.special().map(special -> special(mob, special)), false, Optional.empty(), 0, mob.files().flatMap(files -> files.entry().quests()).orElse(List.of()));
    }

    private static Special special(CodexMob mob, CodexMob.Special special) {
        GroupFiles.Group group = special.file().content();
        return new Special(special.number(), mob.id(), group.name(), group.about().orElse(""), group.drops().orElse(""));
    }

    private void write(RegistryFriendlyByteBuf to) {
        List<Line> lines = this.lines.stream().filter(line -> !line.isHidden()).toList(), hidden = this.lines.stream().filter(Line::isHidden).toList();
        List<String> mods = lines.stream().map(Line::modName).distinct().toList();
        List<ResourceLocation> dimensions = lines.stream().flatMap(line -> line.dimension.stream()).distinct().toList();
        List<List<Integer>> steps = lines.stream().map(Line::steps).distinct().toList();
        List<Line> withQuests = lines.stream().filter(line -> !line.quests.isEmpty()).toList();
        to.writeCollection(withQuests, (out, line) -> {
            out.writeVarInt(line.key());
            out.writeCollection(line.quests, FriendlyByteBuf::writeUtf);
        });
        to.writeCollection(steps, (out, one) -> out.writeCollection(one, FriendlyByteBuf::writeVarInt));
        to.writeCollection(mods, (out, name) -> out.writeUtf(name));
        to.writeCollection(dimensions, (out, id) -> out.writeResourceLocation(id));
        to.writeCollection(lines, (out, line) -> {
            out.writeVarInt(BuiltInRegistries.ENTITY_TYPE.getId(line.type));
            out.writeByte((line.boss ? 1 : 0) | (line.miniboss ? 2 : 0) | line.tier << 2 | line.kind.ordinal() << 5 | (line.model.isPresent() ? 128 : 0));
            out.writeVarInt(mods.indexOf(line.modName));
            if (line.boss) {
                out.writeVarInt(line.dimension.map(dimensions::indexOf).orElse(-1) + 1);
                out.writeVarInt(line.level);
                out.writeByte((line.found ? 1 : 0) | line.clue.map(clue -> 2 | clue(clue) << 2).orElse(0));
            } else out.writeVarInt(steps.indexOf(line.steps));
            line.special.ifPresent(special -> {
                out.writeVarInt(special.number);
                out.writeResourceLocation(special.id);
                out.writeUtf(special.name);
                out.writeUtf(special.about);
                out.writeUtf(special.drops);
            });
            line.model.ifPresent(model -> {
                out.writeFloat(model.scale());
                out.writeFloat(model.offset().get(0));
                out.writeFloat(model.offset().get(1));
                out.writeFloat(model.rotation());
            });
        });
        to.writeCollection(hidden, (out, line) -> out.writeByte(line.tier << 4 | clue(line.clue.orElseThrow())));
        to.writeOptional(scanner, BossSteps.STREAM_CODEC);
        to.writeBoolean(scans);
        to.writeMap(hiddenQuests, FriendlyByteBuf::writeVarInt, (out, count) -> {
            out.writeVarInt(count.done());
            out.writeVarInt(count.all());
        });
    }

    private static int clue(Clue clue) {
        return clue.least << 1 | (clue.inStructure ? 1 : 0);
    }

    private static Clue clue(int bits) {
        return new Clue(bits >> 1 & 7, (bits & 1) != 0);
    }

    private static CodexList read(RegistryFriendlyByteBuf from) {
        Map<Integer, List<String>> quests = new LinkedHashMap<>();
        for (int left = from.readVarInt(); left > 0; left--) quests.put(from.readVarInt(), List.copyOf(from.readList(FriendlyByteBuf::readUtf)));
        List<List<Integer>> steps = from.readList(in -> List.copyOf(in.readList(FriendlyByteBuf::readVarInt)));
        List<String> mods = from.readList(in -> in.readUtf());
        List<ResourceLocation> dimensions = from.readList(in -> in.readResourceLocation());
        List<Line> lines = new ArrayList<>();
        for (int left = from.readVarInt(); left > 0; left--) {
            int id = from.readVarInt(), flags = from.readByte(), mod = from.readVarInt();
            boolean isBoss = (flags & 1) != 0;
            int dimension = isBoss ? from.readVarInt() : 0, level = isBoss ? from.readVarInt() : 0, more = isBoss ? from.readByte() : 0;
            List<Integer> own = isBoss ? List.of() : steps.get(from.readVarInt());
            MobKind kind = MobKind.values()[flags >> 5 & 3];
            Optional<Special> special = kind == MobKind.SPECIAL ? Optional.of(new Special(from.readVarInt(), from.readResourceLocation(), from.readUtf(), from.readUtf(), from.readUtf())) : Optional.empty();
            Optional<Model> model = (flags & 128) != 0 ? Optional.of(new Model(from.readFloat(), List.of(from.readFloat(), from.readFloat()), from.readFloat())) : Optional.empty();
            BuiltInRegistries.ENTITY_TYPE.getHolder(id).ifPresent(type -> lines.add(new Line(type.value(), isBoss, (flags & 2) != 0, flags >> 2 & 7, level,
                    kind, mods.get(mod), dimension == 0 ? Optional.empty() : Optional.of(dimensions.get(dimension - 1)), model, own, special, (more & 1) != 0, (more & 2) != 0 ? Optional.of(clue(more >> 2)) : Optional.empty(), 0,
                    quests.getOrDefault(special.map(one -> EntryKey.group(one.number)).orElseGet(() -> EntryKey.of(type.value())), List.of()))));
        }
        for (int i = 0, count = from.readVarInt(); i < count; i++) {
            int bits = from.readByte();
            lines.add(Line.hidden(i, bits >> 4 & 7, clue(bits & 15)));
        }
        return new CodexList(List.copyOf(lines), from.readOptional(BossSteps.STREAM_CODEC), from.readBoolean(), from.readMap(FriendlyByteBuf::readVarInt, in -> new Quests.Count(in.readVarInt(), in.readVarInt())));
    }

    @Override
    public Type<CodexList> type() {
        return TYPE;
    }
}
