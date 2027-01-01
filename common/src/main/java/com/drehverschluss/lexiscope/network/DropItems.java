package com.drehverschluss.lexiscope.network;

import com.drehverschluss.lexiscope.Constants;
import com.drehverschluss.lexiscope.data.DropFiles;
import com.drehverschluss.lexiscope.drops.Drops;
import com.drehverschluss.lexiscope.drops.Recipes;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.ExtraCodecs.TagOrElementLocation;
import net.minecraft.world.item.ItemStack;

/**
 * Server to client, the answer to {@link DropsRequest.What#ROW} and {@link DropsRequest.What#MADE}.
 *
 * @param what and {@code index} are the ones of the request
 * @param part long lists come in several packets
 * @param filters names of buttons that show only some of the items, translation keys or plain text
 * @param gives only for MADE: what the item can be taken apart into
 */
public record DropItems(int mob, int what, int index, int part, int parts, List<Entry> items, List<String> filters, List<ItemStack> gives) implements CustomPacketPayload {
    public static final Type<DropItems> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "drop_items"));
    public static final StreamCodec<RegistryFriendlyByteBuf, DropItems> STREAM_CODEC = StreamCodec.ofMember(DropItems::write, DropItems::read);

    /**
     * @param chance in a kill, empty if it depends on something or if this is no drop
     * @param filters one bit for each filter it belongs to
     */
    public record Entry(ItemStack item, Optional<Double> chance, int filters) {}

    public static List<DropItems> of(int mob, int index, Drops.Row row) {
        List<DropFiles.Filter> filters = row.file().filters().stream().limit(8).toList();
        List<Entry> items = row.items().stream().map(item -> {
            int fits = 0;
            for (int i = 0; i < filters.size(); i++) if (filters.get(i).items().stream().anyMatch(one -> fits(item.item(), one))) fits |= 1 << i;
            return new Entry(item.item(), item.chance(), fits);
        }).toList();
        return split(mob, DropsRequest.What.ROW, index, items, filters.stream().map(DropFiles.Filter::name).toList(), List.of());
    }

    private static boolean fits(ItemStack item, TagOrElementLocation one) {
        return one.tag() ? item.getTags().anyMatch(tag -> tag.location().equals(one.id())) : item.getItemHolder().is(one.id());
    }

    public static List<DropItems> of(int mob, int index, Recipes.Uses uses) {
        return split(mob, DropsRequest.What.MADE, index, uses.items().stream().map(item -> new Entry(item, Optional.empty(), 0)).toList(), List.of(), uses.gives());
    }

    private static List<DropItems> split(int mob, DropsRequest.What what, int index, List<Entry> items, List<String> filters, List<ItemStack> gives) {
        List<List<Entry>> parts = MobDrops.split(items);
        List<DropItems> all = new ArrayList<>();
        for (int i = 0; i < parts.size(); i++) all.add(new DropItems(mob, what.ordinal(), index, i, parts.size(), parts.get(i), filters, gives));
        return all;
    }

    private void write(RegistryFriendlyByteBuf to) {
        to.writeVarInt(mob);
        to.writeVarInt(what);
        to.writeVarInt(index);
        to.writeVarInt(part);
        to.writeVarInt(parts);
        to.writeCollection(filters, (out, name) -> out.writeUtf(name));
        ItemStack.OPTIONAL_LIST_STREAM_CODEC.encode(to, gives);
        to.writeVarInt(items.size());
        for (Entry entry : items) {
            ItemStack.OPTIONAL_STREAM_CODEC.encode(to, entry.item);
            MobDrops.chance(to, entry.chance);
            to.writeByte(entry.filters);
        }
    }

    private static DropItems read(RegistryFriendlyByteBuf from) {
        int mob = from.readVarInt(), what = from.readVarInt(), index = from.readVarInt(), part = from.readVarInt(), parts = from.readVarInt();
        List<String> filters = from.readList(in -> in.readUtf());
        List<ItemStack> gives = ItemStack.OPTIONAL_LIST_STREAM_CODEC.decode(from);
        List<Entry> items = new ArrayList<>();
        for (int left = from.readVarInt(); left > 0; left--) items.add(new Entry(ItemStack.OPTIONAL_STREAM_CODEC.decode(from), MobDrops.chance(from), from.readByte()));
        return new DropItems(mob, what, index, part, parts, List.copyOf(items), filters, gives);
    }

    @Override
    public Type<DropItems> type() {
        return TYPE;
    }
}
