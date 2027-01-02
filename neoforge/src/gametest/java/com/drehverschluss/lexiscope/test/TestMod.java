package com.drehverschluss.lexiscope.test;

import com.mojang.serialization.MapCodec;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.world.BossEvent;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.structures.JigsawStructure;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Plays a mod with mobs of all kinds. A mod of its own that only exists in the test run, see neoforge/build.gradle. */
@Mod(TestMod.ID)
public final class TestMod {
    static final String ID = "lexiscope_tests";
    /** Some mods use a namespace that is not their id. */
    static final String OTHER_NAMESPACE = "lexi_strangers";
    static final Logger LOG = LoggerFactory.getLogger("Lexiscope Tests");
    private static final List<java.util.function.Supplier<? extends EntityType<? extends Mob>>> ALL = new ArrayList<>();

    public TestMod(IEventBus modBus) {
        DeferredRegister<EntityType<?>> types = DeferredRegister.create(Registries.ENTITY_TYPE, ID), others = DeferredRegister.create(Registries.ENTITY_TYPE, OTHER_NAMESPACE);
        for (String name : List.of("tagged", "only_mini", "filed", "refused", "plain", "picks", "scanned", "buried", "endling")) add(types, name, Plain::new);
        for (String letter : List.of("a", "b", "c", "d", "e")) add(types, "five_" + letter, Five::new);
        for (String letter : List.of("a", "b", "c", "d", "e", "f")) add(types, "six_" + letter, Six::new);
        add(types, "broken", Broken::new);
        add(others, "stranger", Plain::new);
        DeferredRegister<StructureType<?>> structures = DeferredRegister.create(Registries.STRUCTURE_TYPE, ID);
        structures.register("unwritable", () -> Unwritable.TYPE);
        structures.register(modBus);
        types.register(modBus);
        others.register(modBus);
        modBus.addListener(EntityAttributeCreationEvent.class, event -> ALL.forEach(type -> event.put(type.get(), Mob.createMobAttributes().build())));
        modBus.addListener(RegisterGameTestsEvent.class, event -> event.register(TestList.class));
    }

    private static <T extends Mob> void add(DeferredRegister<EntityType<?>> types, String name, EntityType.EntityFactory<T> factory) {
        ALL.add(types.register(name, () -> EntityType.Builder.of(factory, MobCategory.MISC).build(name)));
    }

    static class Plain extends PathfinderMob {
        Plain(EntityType<? extends Plain> type, Level level) {
            super(type, level);
        }
    }

    /** A base class with a boss bar that five kinds of mobs share. */
    static class Five extends Plain {
        final ServerBossEvent bar = new ServerBossEvent(Component.literal("five"), BossEvent.BossBarColor.RED, BossEvent.BossBarOverlay.PROGRESS);

        Five(EntityType<? extends Five> type, Level level) {
            super(type, level);
        }
    }

    /** The same with one kind too many. */
    static class Six extends Plain {
        final ServerBossEvent bar = new ServerBossEvent(Component.literal("six"), BossEvent.BossBarColor.RED, BossEvent.BossBarOverlay.PROGRESS);

        Six(EntityType<? extends Six> type, Level level) {
            super(type, level);
        }
    }

    /** The game can read it, but writing it down fails, as with the structures of a real mod. */
    static class Unwritable extends Structure {
        static final MapCodec<Unwritable> CODEC = JigsawStructure.CODEC.xmap(inner -> new Unwritable(new StructureSettings(inner.biomes())), one -> {
            throw new IllegalAccessError("thrown on purpose by the test");
        });

        static final StructureType<Unwritable> TYPE = () -> CODEC;

        Unwritable(StructureSettings settings) {
            super(settings);
        }

        @Override
        protected Optional<GenerationStub> findGenerationPoint(GenerationContext context) {
            return Optional.empty();
        }

        @Override
        public StructureType<?> type() {
            return TYPE;
        }
    }

    static class Broken extends Plain {
        Broken(EntityType<? extends Broken> type, Level level) {
            super(type, level);
            throw new IllegalStateException("thrown on purpose by the test");
        }
    }
}
