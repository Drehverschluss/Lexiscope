package com.drehverschluss.lexiscope.compat;

import com.drehverschluss.lexiscope.Constants;
import com.drehverschluss.lexiscope.codex.MobTags;
import com.drehverschluss.lexiscope.data.DropFiles;
import com.drehverschluss.lexiscope.data.EntryFiles;
import com.yanny.ali.api.AliEntrypoint;
import com.yanny.ali.api.ILootModifier;
import com.yanny.ali.api.IPlugin;
import com.yanny.ali.api.IServerRegistry;
import com.yanny.ali.api.IServerUtils;
import com.yanny.ali.api.LootModel;
import com.yanny.ali.api.Modification;
import com.yanny.ali.api.Prob;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.storage.loot.entries.NestedLootTable;

/**
 * Advanced Loot Info, tested with 3.1.0: it also gets the tables the files of Lexiscope give to mobs, in {@code drop_sources} and in {@code loot_tables}. So JEI names the
 * bosses an item comes from. The mod finds this class by itself, without it nobody ever loads it. Rules stay out, they depend on the place and the World Tier.
 */
@AliEntrypoint
public final class AdvancedLootInfoTables implements IPlugin {
    @Override
    public String getModId() {
        return Constants.MOD_ID;
    }

    @Override
    public void registerServer(IServerRegistry registry) {
        registry.registerLootModifiers(AdvancedLootInfoTables::all);
    }

    private static List<ILootModifier<?>> all(IServerUtils utils) {
        List<ILootModifier<?>> all = new ArrayList<>();
        for (DropFiles.Named<DropFiles.Source> source : DropFiles.current().sources()) {
            ResourceLocation usual = source.content().table(), mini = source.content().minibossTable().orElse(usual);
            Predicate<EntityType<?>> isHere = type -> source.content().entities().stream().anyMatch(one -> MobTags.fits(type, one)) && !EntryFiles.of(EntityType.getKey(type)).map(files -> files.entry().onlyOwnLoot() && !files.entry().scriptedLoot()).orElse(false);
            if (mini.equals(usual)) all.add(new Table(utils, usual, isHere));
            else {
                all.add(new Table(utils, usual, isHere.and(type -> !type.is(MobTags.MINIBOSS))));
                all.add(new Table(utils, mini, isHere.and(type -> type.is(MobTags.MINIBOSS))));
            }
        }
        for (EntryFiles.Merged files : EntryFiles.all()) files.entry().lootTables().forEach(table -> all.add(new Table(utils, table, type -> EntityType.getKey(type).equals(files.entry().entity()))));
        return all;
    }

    /** One more table for some mobs. */
    private record Table(IServerUtils utils, ResourceLocation table, Predicate<EntityType<?>> mobs) implements ILootModifier<Entity> {
        @Override
        public boolean predicate(Entity entity) {
            return mobs.test(entity.getType());
        }

        @Override
        public List<Modification> getModifications() {
            LootModel model = utils.expandEntry(utils, NestedLootTable.lootTableReference(ResourceKey.create(Registries.LOOT_TABLE, table)).build(), List.of(), List.of());
            return List.of(new Modification.Add(Prob.ALWAYS, new LootModel.Table(List.of(new LootModel.Pool(Prob.ALWAYS, List.of(model), List::getFirst)), List::getFirst)));
        }

        @Override
        public IType<Entity> getType() {
            return IType.ENTITY;
        }
    }
}
