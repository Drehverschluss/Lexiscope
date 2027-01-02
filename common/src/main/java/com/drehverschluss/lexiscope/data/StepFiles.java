package com.drehverschluss.lexiscope.data;

import com.drehverschluss.lexiscope.Constants;
import com.drehverschluss.lexiscope.codex.BossSteps;
import com.drehverschluss.lexiscope.codex.MobKind;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.JsonOps;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;

/**
 * Reads {@code data/<namespace>/lexiscope/steps/*.json}: how many kills show how much about a mob, for every group of mobs, and under "bosses" which tier of a scanner
 * shows what about a boss. Only used if the server lets players unlock them. First the file of Lexiscope, a later data pack replaces the groups it names, and for bosses
 * every single number.
 */
public final class StepFiles extends SimplePreparableReloadListener<StepFiles.Loaded> {
    private static final FileToIdConverter FILES = FileToIdConverter.json(Constants.MOD_ID + "/steps");
    /** Strength, own drops, common rows, rare rows, see {@link com.drehverschluss.lexiscope.codex.Steps}. */
    static final Codec<List<Integer>> STEPS = Codec.INT.listOf(1, 4).validate(StepFiles::check);
    private static final String BOSSES = "bosses";
    private static final Codec<Map<MobKind, List<Integer>>> CODEC = Codec.unboundedMap(MobKind.CODEC, STEPS);
    private static volatile Loaded current = new Loaded(Map.of(), BossSteps.USUAL, List.of());

    public record Loaded(Map<MobKind, List<Integer>> steps, BossSteps bosses, List<DropFiles.Broken> broken) {}

    private static DataResult<List<Integer>> check(List<Integer> steps) {
        for (int i = 1; i < steps.size(); i++) if (steps.get(i) < steps.get(i - 1)) return DataResult.error(() -> "steps have to go up: " + steps);
        return steps.getFirst() < 0 || steps.getLast() < 1 ? DataResult.error(() -> "the last step has to be at least 1, and none can be below 0: " + steps) : DataResult.success(List.copyOf(steps));
    }

    public static Loaded current() {
        return current;
    }

    /** One kill for everything if no file says something. */
    public static List<Integer> of(MobKind kind) {
        return current.steps.getOrDefault(kind, List.of(1));
    }

    public static BossSteps ofBosses() {
        return current.bosses;
    }

    @Override
    protected Loaded prepare(ResourceManager manager, ProfilerFiller profiler) {
        List<DropFiles.Broken> broken = new ArrayList<>();
        return read(EntryFiles.sources(FILES, manager, (file, pack, reason) -> broken.add(new DropFiles.Broken(FILES.idToFile(file), reason))), broken);
    }

    public static Loaded read(List<EntryFiles.Source> sources, List<DropFiles.Broken> before) {
        List<DropFiles.Broken> broken = new ArrayList<>(before);
        Map<MobKind, List<Integer>> steps = new EnumMap<>(MobKind.class);
        Map<BossSteps.Step, Integer> bosses = new EnumMap<>(BossSteps.Step.class);
        for (EntryFiles.Source source : sources) {
            ResourceLocation file = FILES.idToFile(source.file());
            try {
                JsonElement json = EntryFiles.parse(source.json());
                // A mistake on one side does not take the other one away.
                JsonElement own = json instanceof JsonObject all ? all.remove(BOSSES) : null;
                read(CODEC, json, steps, file, broken);
                if (own != null) read(BossSteps.CODEC, own, bosses, file, broken);
            } catch (JsonParseException e) {
                broken.add(new DropFiles.Broken(file, e.getMessage()));
            }
        }
        return new Loaded(Map.copyOf(steps), new BossSteps(bosses), List.copyOf(broken));
    }

    private static <K, V> void read(Codec<Map<K, V>> codec, JsonElement json, Map<K, V> to, ResourceLocation file, List<DropFiles.Broken> broken) {
        DataResult<Map<K, V>> result = codec.parse(JsonOps.INSTANCE, json);
        if (result.error().isPresent()) broken.add(new DropFiles.Broken(file, EntryFiles.firstLine(result.error().get().message())));
        else to.putAll(result.getOrThrow());
    }

    @Override
    protected void apply(Loaded loaded, ResourceManager manager, ProfilerFiller profiler) {
        current = loaded;
        DropFiles.report(loaded.broken);
    }
}
