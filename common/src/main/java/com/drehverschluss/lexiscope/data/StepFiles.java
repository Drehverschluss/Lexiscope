package com.drehverschluss.lexiscope.data;

import com.drehverschluss.lexiscope.Constants;
import com.drehverschluss.lexiscope.codex.MobKind;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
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
 * Reads {@code data/<namespace>/lexiscope/steps/*.json}: how many kills show how much about a mob, for every group of mobs. Only used if the server lets players
 * unlock mobs by kills. First the file of Lexiscope, a later data pack replaces the groups it names.
 */
public final class StepFiles extends SimplePreparableReloadListener<StepFiles.Loaded> {
    private static final FileToIdConverter FILES = FileToIdConverter.json(Constants.MOD_ID + "/steps");
    /** Strength, own drops, common rows, rare rows, see {@link com.drehverschluss.lexiscope.codex.Steps}. */
    static final Codec<List<Integer>> STEPS = Codec.INT.listOf(1, 4).validate(StepFiles::check);
    private static final Codec<Map<MobKind, List<Integer>>> CODEC = Codec.unboundedMap(MobKind.CODEC, STEPS);
    private static volatile Loaded current = new Loaded(Map.of(), List.of());

    public record Loaded(Map<MobKind, List<Integer>> steps, List<DropFiles.Broken> broken) {}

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

    @Override
    protected Loaded prepare(ResourceManager manager, ProfilerFiller profiler) {
        List<DropFiles.Broken> broken = new ArrayList<>();
        return read(EntryFiles.sources(FILES, manager, (file, pack, reason) -> broken.add(new DropFiles.Broken(FILES.idToFile(file), reason))), broken);
    }

    public static Loaded read(List<EntryFiles.Source> sources, List<DropFiles.Broken> before) {
        List<DropFiles.Broken> broken = new ArrayList<>(before);
        Map<MobKind, List<Integer>> steps = new EnumMap<>(MobKind.class);
        for (EntryFiles.Source source : sources) {
            ResourceLocation file = FILES.idToFile(source.file());
            try {
                var result = CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString(source.json()));
                if (result.error().isPresent()) broken.add(new DropFiles.Broken(file, EntryFiles.firstLine(result.error().get().message())));
                else steps.putAll(result.getOrThrow());
            } catch (JsonParseException e) {
                broken.add(new DropFiles.Broken(file, "not valid JSON, " + EntryFiles.firstLine(e.getMessage())));
            }
        }
        return new Loaded(Map.copyOf(steps), List.copyOf(broken));
    }

    @Override
    protected void apply(Loaded loaded, ResourceManager manager, ProfilerFiller profiler) {
        current = loaded;
        DropFiles.report(loaded.broken);
    }
}
