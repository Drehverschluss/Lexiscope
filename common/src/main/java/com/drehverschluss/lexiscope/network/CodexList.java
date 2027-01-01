package com.drehverschluss.lexiscope.network;

import com.drehverschluss.lexiscope.Constants;
import com.drehverschluss.lexiscope.codex.Codex;
import com.drehverschluss.lexiscope.codex.CodexMob;
import com.drehverschluss.lexiscope.codex.MobKind;
import com.drehverschluss.lexiscope.data.MobEntry.Model;
import com.drehverschluss.lexiscope.places.PlaceIndex;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.ToIntFunction;
import net.minecraft.core.registries.BuiltInRegistries;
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
     */
    public record Line(EntityType<?> type, boolean boss, boolean miniboss, int tier, int level, MobKind kind, String modName, Optional<ResourceLocation> dimension, Optional<Model> model) {}

    /** @param levels asked for bosses only */
    public static CodexList of(Codex codex, PlaceIndex places, ToIntFunction<CodexMob> levels) {
        return new CodexList(codex.mobs().stream().map(mob -> line(mob, places, levels)).toList());
    }

    /** The dimension is only sent for bosses, the screen sorts them by it. Without a file it is the one of the first place. */
    private static Line line(CodexMob mob, PlaceIndex places, ToIntFunction<CodexMob> levels) {
        Optional<ResourceLocation> dimension = !mob.isBoss() ? Optional.empty() : mob.files().flatMap(files -> files.entry().dimension())
                .or(() -> places.of(mob.id()).flatMap(known -> known.places().stream().flatMap(place -> place.dimension().stream()).findFirst()));
        return new Line(mob.type(), mob.isBoss(), mob.miniboss(), mob.tier(), mob.isBoss() ? levels.applyAsInt(mob) : 0, mob.kind(), mob.modName(), dimension, mob.files().flatMap(files -> files.entry().model()));
    }

    private void write(RegistryFriendlyByteBuf to) {
        List<String> mods = lines.stream().map(Line::modName).distinct().toList();
        List<ResourceLocation> dimensions = lines.stream().flatMap(line -> line.dimension.stream()).distinct().toList();
        to.writeCollection(mods, (out, name) -> out.writeUtf(name));
        to.writeCollection(dimensions, (out, id) -> out.writeResourceLocation(id));
        to.writeCollection(lines, (out, line) -> {
            out.writeVarInt(BuiltInRegistries.ENTITY_TYPE.getId(line.type));
            out.writeByte((line.boss ? 1 : 0) | (line.miniboss ? 2 : 0) | line.tier << 2 | line.kind.ordinal() << 5 | (line.model.isPresent() ? 128 : 0));
            out.writeVarInt(mods.indexOf(line.modName));
            out.writeVarInt(line.dimension.map(dimensions::indexOf).orElse(-1) + 1);
            if (line.boss) out.writeVarInt(line.level);
            line.model.ifPresent(model -> {
                out.writeFloat(model.scale());
                out.writeFloat(model.offset().get(0));
                out.writeFloat(model.offset().get(1));
                out.writeFloat(model.rotation());
            });
        });
    }

    private static CodexList read(RegistryFriendlyByteBuf from) {
        List<String> mods = from.readList(in -> in.readUtf());
        List<ResourceLocation> dimensions = from.readList(in -> in.readResourceLocation());
        List<Line> lines = new ArrayList<>();
        for (int left = from.readVarInt(); left > 0; left--) {
            int id = from.readVarInt(), flags = from.readByte(), mod = from.readVarInt(), dimension = from.readVarInt();
            int level = (flags & 1) != 0 ? from.readVarInt() : 0;
            Optional<Model> model = (flags & 128) != 0 ? Optional.of(new Model(from.readFloat(), List.of(from.readFloat(), from.readFloat()), from.readFloat())) : Optional.empty();
            BuiltInRegistries.ENTITY_TYPE.getHolder(id).ifPresent(type -> lines.add(new Line(type.value(), (flags & 1) != 0, (flags & 2) != 0, flags >> 2 & 7, level,
                    MobKind.values()[Math.min(flags >> 5 & 3, MobKind.values().length - 1)], mods.get(mod), dimension == 0 ? Optional.empty() : Optional.of(dimensions.get(dimension - 1)), model)));
        }
        return new CodexList(List.copyOf(lines));
    }

    @Override
    public Type<CodexList> type() {
        return TYPE;
    }
}
