package com.drehverschluss.lexiscope.data;

import com.drehverschluss.lexiscope.Constants;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.ExtraCodecs.TagOrElementLocation;
import net.minecraft.util.profiling.ProfilerFiller;

/**
 * Reads {@code data/<namespace>/lexiscope/groups/*.json}: entries that stand for several kinds of mobs, like all elites of a mod. Lexiscope itself has none. A file of
 * a later data pack with the same name replaces the whole file.
 */
public final class GroupFiles extends SimplePreparableReloadListener<GroupFiles.Loaded> {
    private static final FileToIdConverter FILES = FileToIdConverter.json(Constants.MOD_ID + "/groups");
    private static volatile Loaded current = new Loaded(List.of(), List.of());

    /**
     * Every text is a translation key or plain text.
     *
     * @param mod the line below the name, without it the mod of the namespace of the file
     * @param model the mob that is shown
     * @param members without them every mob that has the marker
     * @param marker without one every member counts
     * @param about where to find them
     * @param drops what stands below "Own drops"
     * @param ruleSource which chance of {@code drop_rules} counts for them
     * @param steps without them the ones for all special entries, see {@link StepFiles}
     */
    public record Group(String name, Optional<String> mod, ResourceLocation model, List<TagOrElementLocation> members, Optional<Marker> marker, Optional<String> about, Optional<String> drops,
            Optional<String> ruleSource, List<Integer> steps, Optional<String> needsMod) implements DropFiles.ForMod {
        static final Codec<Group> CODEC = RecordCodecBuilder.<Group>create(instance -> instance.group(
                Codec.STRING.fieldOf("name").forGetter(Group::name),
                Codec.STRING.optionalFieldOf("mod").forGetter(Group::mod),
                ResourceLocation.CODEC.fieldOf("model").forGetter(Group::model),
                DropFiles.SEVERAL.optionalFieldOf("members", List.of()).forGetter(Group::members),
                Marker.CODEC.optionalFieldOf("marker").forGetter(Group::marker),
                Codec.STRING.optionalFieldOf("about").forGetter(Group::about),
                Codec.STRING.optionalFieldOf("own_drops").forGetter(Group::drops),
                Codec.STRING.optionalFieldOf("rule_source").forGetter(Group::ruleSource),
                StepFiles.STEPS.optionalFieldOf("steps", List.of()).forGetter(Group::steps),
                DropFiles.NEEDS_MOD.forGetter(Group::needsMod)).apply(instance, Group::new))
                .validate(group -> group.members.isEmpty() && group.marker.isEmpty() ? DataResult.error(() -> "needs \"members\" or a \"marker\"") : DataResult.success(group));
    }

    /**
     * How a single mob is recognized. With several, all of them have to fit.
     *
     * @param persistentData a name in the data mods keep on a mob. A number has to be something else than 0
     * @param tag as in {@code /tag}
     * @param saved a name in everything the game saves about a mob, for mods that don't use the two others. Slower, but only asked when a mob dies
     */
    public record Marker(Optional<String> persistentData, Optional<String> tag, Optional<String> saved) {
        static final Codec<Marker> CODEC = RecordCodecBuilder.<Marker>create(instance -> instance.group(
                Codec.STRING.optionalFieldOf("persistent_data").forGetter(Marker::persistentData),
                Codec.STRING.optionalFieldOf("tag").forGetter(Marker::tag),
                Codec.STRING.optionalFieldOf("saved_data").forGetter(Marker::saved)).apply(instance, Marker::new))
                .validate(marker -> marker.persistentData.isEmpty() && marker.tag.isEmpty() && marker.saved.isEmpty() ? DataResult.error(() -> "a marker needs \"persistent_data\", \"tag\" or \"saved_data\"") : DataResult.success(marker));
    }

    /** @param groups with the id as in {@code <namespace>:<name of the file>} */
    public record Loaded(List<DropFiles.Named<Group>> groups, List<DropFiles.Broken> broken) {}

    public static Loaded current() {
        return current;
    }

    @Override
    protected Loaded prepare(ResourceManager manager, ProfilerFiller profiler) {
        Map<ResourceLocation, String> texts = new TreeMap<>();
        List<DropFiles.Broken> broken = new ArrayList<>();
        DropFiles.text(FILES, manager, texts::put, broken);
        return read(texts, broken);
    }

    /** From the texts of the files. A broken file only loses itself, and one for a mod that is not installed is skipped. */
    public static Loaded read(Map<ResourceLocation, String> texts, List<DropFiles.Broken> before) {
        List<DropFiles.Broken> broken = new ArrayList<>(before);
        List<DropFiles.Named<Group>> groups = new ArrayList<>();
        for (DropFiles.Named<Group> one : DropFiles.read(texts, Group.CODEC, broken)) {
            ResourceLocation model = one.content().model();
            if (BuiltInRegistries.ENTITY_TYPE.containsKey(model)) groups.add(new DropFiles.Named<>(FILES.fileToId(one.file()), one.content()));
            else if (EntryFiles.isInstalled(model)) broken.add(new DropFiles.Broken(one.file(), "there is no mob " + model));
        }
        return new Loaded(List.copyOf(groups), List.copyOf(broken));
    }

    @Override
    protected void apply(Loaded loaded, ResourceManager manager, ProfilerFiller profiler) {
        current = loaded;
        DropFiles.report(loaded.broken);
    }
}
