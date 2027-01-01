package com.drehverschluss.lexiscope.network;

import com.drehverschluss.lexiscope.Constants;
import com.drehverschluss.lexiscope.codex.Codex;
import com.drehverschluss.lexiscope.codex.CodexMob;
import com.drehverschluss.lexiscope.codex.MobKind;
import com.drehverschluss.lexiscope.places.PlaceIndex;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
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

    /** @param tier 1 to 6, 0 without one */
    public record Line(EntityType<?> type, boolean boss, boolean miniboss, int tier, MobKind kind, String modName, Optional<ResourceLocation> dimension) {}

    public static CodexList of(Codex codex, PlaceIndex places) {
        return new CodexList(codex.mobs().stream().map(mob -> line(mob, places)).toList());
    }

    /** The dimension is only sent for bosses, the screen sorts them by it. Without a file it is the one of the first place. */
    private static Line line(CodexMob mob, PlaceIndex places) {
        Optional<ResourceLocation> dimension = !mob.isBoss() ? Optional.empty() : mob.files().flatMap(files -> files.entry().dimension())
                .or(() -> places.of(mob.id()).flatMap(known -> known.places().stream().flatMap(place -> place.dimension().stream()).findFirst()));
        return new Line(mob.type(), mob.isBoss(), mob.miniboss(), mob.tier(), mob.kind(), mob.modName(), dimension);
    }

    private void write(RegistryFriendlyByteBuf to) {
        List<String> mods = lines.stream().map(Line::modName).distinct().toList();
        List<ResourceLocation> dimensions = lines.stream().flatMap(line -> line.dimension.stream()).distinct().toList();
        to.writeCollection(mods, (out, name) -> out.writeUtf(name));
        to.writeCollection(dimensions, (out, id) -> out.writeResourceLocation(id));
        to.writeCollection(lines, (out, line) -> {
            out.writeVarInt(BuiltInRegistries.ENTITY_TYPE.getId(line.type));
            out.writeByte((line.boss ? 1 : 0) | (line.miniboss ? 2 : 0) | line.tier << 2 | line.kind.ordinal() << 5);
            out.writeVarInt(mods.indexOf(line.modName));
            out.writeVarInt(line.dimension.map(dimensions::indexOf).orElse(-1) + 1);
        });
    }

    private static CodexList read(RegistryFriendlyByteBuf from) {
        List<String> mods = from.readList(in -> in.readUtf());
        List<ResourceLocation> dimensions = from.readList(in -> in.readResourceLocation());
        List<Line> lines = new ArrayList<>();
        for (int left = from.readVarInt(); left > 0; left--) {
            int id = from.readVarInt(), flags = from.readByte(), mod = from.readVarInt(), dimension = from.readVarInt();
            BuiltInRegistries.ENTITY_TYPE.getHolder(id).ifPresent(type -> lines.add(new Line(type.value(), (flags & 1) != 0, (flags & 2) != 0, flags >> 2 & 7,
                    MobKind.values()[Math.min(flags >> 5 & 3, MobKind.values().length - 1)], mods.get(mod), dimension == 0 ? Optional.empty() : Optional.of(dimensions.get(dimension - 1)))));
        }
        return new CodexList(List.copyOf(lines));
    }

    @Override
    public Type<CodexList> type() {
        return TYPE;
    }
}
