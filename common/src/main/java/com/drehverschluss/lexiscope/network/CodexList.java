package com.drehverschluss.lexiscope.network;

import com.drehverschluss.lexiscope.Constants;
import com.drehverschluss.lexiscope.codex.Codex;
import com.drehverschluss.lexiscope.codex.CodexMob;
import com.drehverschluss.lexiscope.codex.EntryKey;
import com.drehverschluss.lexiscope.codex.MobKind;
import com.drehverschluss.lexiscope.codex.Steps;
import com.drehverschluss.lexiscope.data.GroupFiles;
import com.drehverschluss.lexiscope.data.MobEntry.Model;
import com.drehverschluss.lexiscope.places.PlaceIndex;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.ToIntFunction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;

/** Server to client, when joining and after {@code /reload}: all bosses and mobs, a few bytes each. Everything else only comes on request. */
public record CodexList(List<Line> lines) implements CustomPacketPayload {
    public static final Type<CodexList> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "list"));
    public static final StreamCodec<RegistryFriendlyByteBuf, CodexList> STREAM_CODEC = StreamCodec.ofMember(CodexList::write, CodexList::read);

    /**
     * @param tier 1 to 6, 0 without one
     * @param level the highest level of a boss, 0 if nobody knows levels
     * @param model what a file says about the picture. Part of the list so that the picture never jumps when the details arrive
     * @param steps how many kills show how much, see {@link Steps}. Empty if everything is open
     * @param special for an entry that stands for several mobs, {@code type} is only its picture then
     */
    public record Line(EntityType<?> type, boolean boss, boolean miniboss, int tier, int level, MobKind kind, String modName, Optional<ResourceLocation> dimension, Optional<Model> model, List<Integer> steps,
            Optional<Special> special) {
        public int key() {
            return special.map(one -> EntryKey.group(one.number)).orElseGet(() -> EntryKey.of(type));
        }

        public ResourceLocation id() {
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
     */
    public static CodexList of(Codex codex, PlaceIndex places, ToIntFunction<CodexMob> levels, boolean byKills) {
        return new CodexList(codex.entries().stream().map(mob -> line(mob, places, levels, byKills)).toList());
    }

    /** The dimension is only sent for bosses, the screen sorts them by it. Without a file it is the one of the first place. */
    private static Line line(CodexMob mob, PlaceIndex places, ToIntFunction<CodexMob> levels, boolean byKills) {
        Optional<ResourceLocation> dimension = !mob.isBoss() ? Optional.empty() : mob.files().flatMap(files -> files.entry().dimension())
                .or(() -> places.of(mob.id()).flatMap(known -> known.places().stream().flatMap(place -> place.dimension().stream()).findFirst()));
        return new Line(mob.type(), mob.isBoss(), mob.miniboss(), mob.tier(), mob.isBoss() ? levels.applyAsInt(mob) : 0, mob.kind(), mob.modName(), dimension, mob.files().flatMap(files -> files.entry().model()),
                byKills ? mob.steps() : List.of(), mob.special().map(special -> special(mob, special)));
    }

    private static Special special(CodexMob mob, CodexMob.Special special) {
        GroupFiles.Group group = special.file().content();
        return new Special(special.number(), mob.id(), group.name(), group.about().orElse(""), group.drops().orElse(""));
    }

    private void write(RegistryFriendlyByteBuf to) {
        List<String> mods = lines.stream().map(Line::modName).distinct().toList();
        List<ResourceLocation> dimensions = lines.stream().flatMap(line -> line.dimension.stream()).distinct().toList();
        List<List<Integer>> steps = lines.stream().map(Line::steps).distinct().toList();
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
    }

    private static CodexList read(RegistryFriendlyByteBuf from) {
        List<List<Integer>> steps = from.readList(in -> List.copyOf(in.readList(FriendlyByteBuf::readVarInt)));
        List<String> mods = from.readList(in -> in.readUtf());
        List<ResourceLocation> dimensions = from.readList(in -> in.readResourceLocation());
        List<Line> lines = new ArrayList<>();
        for (int left = from.readVarInt(); left > 0; left--) {
            int id = from.readVarInt(), flags = from.readByte(), mod = from.readVarInt();
            boolean isBoss = (flags & 1) != 0;
            int dimension = isBoss ? from.readVarInt() : 0, level = isBoss ? from.readVarInt() : 0;
            List<Integer> own = isBoss ? List.of() : steps.get(from.readVarInt());
            MobKind kind = MobKind.values()[flags >> 5 & 3];
            Optional<Special> special = kind == MobKind.SPECIAL ? Optional.of(new Special(from.readVarInt(), from.readResourceLocation(), from.readUtf(), from.readUtf(), from.readUtf())) : Optional.empty();
            Optional<Model> model = (flags & 128) != 0 ? Optional.of(new Model(from.readFloat(), List.of(from.readFloat(), from.readFloat()), from.readFloat())) : Optional.empty();
            BuiltInRegistries.ENTITY_TYPE.getHolder(id).ifPresent(type -> lines.add(new Line(type.value(), isBoss, (flags & 2) != 0, flags >> 2 & 7, level,
                    kind, mods.get(mod), dimension == 0 ? Optional.empty() : Optional.of(dimensions.get(dimension - 1)), model, own, special)));
        }
        return new CodexList(List.copyOf(lines));
    }

    @Override
    public Type<CodexList> type() {
        return TYPE;
    }
}
