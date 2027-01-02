package com.drehverschluss.lexiscope.drops;

import com.drehverschluss.lexiscope.Constants;
import com.drehverschluss.lexiscope.codex.Codex;
import com.drehverschluss.lexiscope.codex.CodexMob;
import com.drehverschluss.lexiscope.codex.FoundBy;
import com.drehverschluss.lexiscope.codex.MobTags;
import com.drehverschluss.lexiscope.data.DropFiles;
import com.drehverschluss.lexiscope.data.EntryFiles;
import com.drehverschluss.lexiscope.data.GroupFiles;
import com.drehverschluss.lexiscope.data.Range;
import com.drehverschluss.lexiscope.data.RuleFiles;
import com.drehverschluss.lexiscope.data.StepFiles;
import com.drehverschluss.lexiscope.network.MobDrops;
import com.drehverschluss.lexiscope.quests.QuestBook;
import com.drehverschluss.lexiscope.quests.Quests;
import com.drehverschluss.lexiscope.quests.ServerQuests;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.tags.TagKey;
import net.minecraft.util.ExtraCodecs.TagOrElementLocation;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;

/** Looks at the drops and quests of all bosses at once and at every file about drops. Only reads, and nothing is rolled. */
public final class DropCheck {
    /** A normal mob of the game has at most 100, a boss at least 80. */
    private static final double MUCH_HEALTH = 150;
    private static final ResourceLocation HEALTH = BuiltInRegistries.ATTRIBUTE.getKey(Attributes.MAX_HEALTH.value());

    private final MinecraftServer server;
    private final Codex codex;
    private final DropBook book;
    private final Set<Finding> found = new LinkedHashSet<>();

    private DropCheck(MinecraftServer server, Codex codex, DropBook book) {
        this.server = server;
        this.codex = codex;
        this.book = book;
    }

    /** Ask only when the book is ready. What belongs to a boss comes first, in the order of the list. */
    public static List<Finding> run(MinecraftServer server, Codex codex, DropBook book) {
        DropCheck check = new DropCheck(server, codex, book);
        codex.mobs().stream().filter(CodexMob::isBoss).forEach(check::boss);
        codex.mobs().stream().filter(mob -> !mob.isBoss() && mob.foundBy() != FoundBy.NOT_BOSS_TAG).forEach(check::health);
        ServerQuests.book(server, null).ifPresent(check::quests);
        check.files();
        return List.copyOf(check.found);
    }

    private void add(Optional<CodexMob> mob, Finding.Kind kind, String what, String hint, String where) {
        // A file of rules can accept something for everybody, the file of a mob only for this one.
        List<String> accepted = Stream.concat(RuleFiles.current().files().stream().flatMap(file -> file.content().accepted().stream()), mob.flatMap(CodexMob::files).flatMap(files -> files.entry().accepted()).stream().flatMap(List::stream)).toList();
        found.add(new Finding(mob.map(CodexMob::id), kind, what, hint, where, accepted.contains(kind.code()) || accepted.contains(kind.code() + " " + what) || kind == Finding.Kind.LOST_MODIFIER && isOfMod(where)));
    }

    /** Mods have files for other mods and for older versions of them. Nobody but their authors can do something about those. */
    private boolean isOfMod(String file) {
        ResourceLocation id = ResourceLocation.tryParse(file);
        return id != null && server.getResourceManager().getResource(id).filter(one -> one.sourcePackId().startsWith("mod/")).isPresent();
    }

    // ------------------------------------------------------------ bosses

    private void boss(CodexMob mob) {
        Drops drops = book.of(mob).orElseThrow();
        Optional<CodexMob> boss = Optional.of(mob);
        boolean hasLoot = !drops.lines().isEmpty() || !drops.rows().isEmpty();
        for (ResourceLocation table : drops.tables()) {
            Optional<Drops.Use> use = drops.uses().stream().filter(one -> one.table().equals(Optional.of(table))).findFirst();
            boolean isOwn = use.map(Drops.Use::origin).filter(origin -> origin == LootOrigin.OWN).isPresent();
            String where = use.map(one -> one.origin() == LootOrigin.FILE ? mob.files().map(DropCheck::names).orElse("") : one.from()).orElse("");
            for (Problem problem : book.problems(table, mob)) {
                boolean isItself = problem.what().equals(table.toString());
                // A table that is missing further down is reported by the one that names it.
                if (isItself && use.isEmpty() && (problem.kind() == Problem.Kind.MISSING_TABLE || problem.kind() == Problem.Kind.BROKEN_TABLE)) continue;
                // A file that names its tables knows that it has none of its own.
                if (isOwn && isItself && problem.kind() == Problem.Kind.MISSING_TABLE && mob.files().filter(files -> !files.entry().lootTables().isEmpty()).isPresent()) continue;
                if (isOwn && isItself && problem.kind() == Problem.Kind.MISSING_TABLE) add(boss, Finding.Kind.NO_OWN_TABLE, problem.what(), problem.better(), "");
                // Nobody minds an empty table of its own if the boss gets its loot from elsewhere.
                else if (!isOwn || !isItself || problem.kind() != Problem.Kind.EMPTY_TABLE || !hasLoot) add(boss, Finding.Kind.valueOf(problem.kind().name()), problem.what(), problem.better(), isItself ? where : table.toString());
            }
        }
        mob.files().ifPresent(files -> {
            files.entry().extraDrops().stream().filter(drop -> !BuiltInRegistries.ITEM.containsKey(drop.item()))
                    .forEach(drop -> add(boss, Finding.Kind.MISSING_ITEM, drop.item().toString(), "", names(files)));
            int tag = MobTags.tier(mob.type());
            files.entry().tier().filter(tier -> tag > 0 && tier != tag).ifPresent(tier -> add(boss, Finding.Kind.TIER_CONFLICT, String.valueOf(tier), String.valueOf(tag), names(files)));
        });
        if (DropBook.isOutOfReach(mob)) DropFiles.current().sources().stream().filter(source -> source.content().entities().stream().anyMatch(one -> MobTags.fits(mob.type(), one)))
                .forEach(source -> add(boss, Finding.Kind.IGNORED_SOURCE, source.content().table().toString(), "", source.file().toString()));
        if (drops.rows().size() > MobDrops.MOST_ROWS) add(boss, Finding.Kind.TOO_MANY_ROWS, String.valueOf(drops.rows().size()), String.valueOf(MobDrops.MOST_ROWS), "");
    }

    // ------------------------------------------------------------ quests

    private void quests(QuestBook book) {
        for (CodexMob mob : codex.mobs()) {
            List<String> named = mob.files().flatMap(files -> files.entry().quests()).orElse(List.of()), missing = named.stream().filter(id -> book.byId(id).isEmpty()).toList();
            missing.forEach(id -> add(Optional.of(mob), Finding.Kind.MISSING_QUEST, id, "", mob.files().map(DropCheck::names).orElse("")));
            // A wrong id already says what is wrong.
            if (mob.isBoss() && missing.isEmpty() && Quests.of(book, mob.type(), named).isEmpty()) add(Optional.of(mob), Finding.Kind.NO_QUEST, mob.id().toString(), "", "");
        }
    }

    private static String names(EntryFiles.Merged files) {
        return files.files().stream().map(file -> EntryFiles.path(file).toString()).collect(Collectors.joining(", "));
    }

    /** As the mob is made, without what difficulty mods add: with those every mob has much health. */
    private void health(CodexMob mob) {
        double health = mob.files().map(files -> files.entry().baseAttributes().get(HEALTH)).map(Range::max).orElseGet(() -> {
            Mob body = Codex.create(mob.type(), server.overworld());
            if (body == null) return 0.0;
            try {
                return (double) body.getMaxHealth();
            } catch (RuntimeException | LinkageError e) {
                return 0.0;
            } finally {
                Codex.discard(body);
            }
        });
        if (health >= MUCH_HEALTH) add(Optional.of(mob), Finding.Kind.POSSIBLE_BOSS, mob.id().toString(), Range.of(health).toString(), "");
    }

    // ------------------------------------------------------------ files

    private void files() {
        DropFiles.Loaded files = DropFiles.current();
        for (List<DropFiles.Broken> broken : List.of(files.broken(), RuleFiles.current().broken(), GroupFiles.current().broken(), StepFiles.current().broken())) {
            broken.forEach(one -> add(Optional.empty(), Finding.Kind.BROKEN_FILE, one.file().toString(), one.reason(), ""));
        }
        for (DropFiles.Named<DropFiles.Row> row : files.rows()) {
            String file = row.file().toString();
            row.content().table().ifPresent(table -> table(table, file));
            // Lexiscope brings files for several versions of other mods, nobody can do something about those.
            if (row.file().getNamespace().equals(Constants.MOD_ID)) continue;
            items(row.content().items(), file);
            look(row.content().look(), file);
        }
        for (DropFiles.Named<RuleFiles.Rules> rules : RuleFiles.current().files()) for (RuleFiles.Rule rule : rules.content().rows()) {
            String file = rules.file().toString();
            look(rule.look(), file);
            List<Integer> stages = rule.stage().map(DropCheck::stages).orElse(List.of(1));
            rule.table().ifPresent(table -> stages.forEach(stage -> table(table.at(stage), file)));
            rule.places().forEach(place -> place.table().ifPresent(table -> table(table, file)));
            items(rule.choice().pools().stream().flatMap(pool -> stages.stream().filter(stage -> !pool.tag().hasStage() || stage <= pool.mostStage()).map(stage -> new TagOrElementLocation(pool.tag().at(stage), true))).distinct().toList(), file);
            items(rule.choice().without(), file);
        }
        for (DropFiles.Named<DropFiles.Source> source : files.sources()) {
            table(source.content().table(), source.file().toString());
            source.content().minibossTable().ifPresent(table -> table(table, source.file().toString()));
        }
        for (DropSource source : DropSources.all()) DropSources.ask(source, one -> {
            one.check(server, (kind, what, where) -> {
                if (kind != Finding.Kind.LOST_MODIFIER || !book.exists(what)) add(Optional.empty(), kind, what.toString(), book.missing(what).better(), where);
            });
            return true;
        }, false);
    }

    /** All stages that can come. */
    private static List<Integer> stages(RuleFiles.Stage stage) {
        Set<Integer> byLevel = new TreeSet<>(stage.byLevel().values()), all = new TreeSet<>();
        // Below the first level it is the first stage.
        if (stage.byLevel().floorKey(1) == null) byLevel.add(1);
        for (int level : byLevel) for (int least : stage.byWorldTier().isEmpty() ? List.of(1) : stage.byWorldTier()) all.add(Math.max(level, least));
        return List.copyOf(all);
    }

    private void look(DropFiles.Look look, String file) {
        look.icon().filter(icon -> !BuiltInRegistries.ITEM.containsKey(icon)).ifPresent(icon -> add(Optional.empty(), Finding.Kind.MISSING_ITEM, icon.toString(), "", file));
        look.filters().forEach(filter -> items(filter.items(), file));
    }

    /** Only if it is not already reported for a boss. */
    private void table(ResourceLocation table, String file) {
        if (book.exists(table) || found.stream().anyMatch(one -> one.what().equals(table.toString()))) return;
        Problem problem = book.missing(table);
        add(Optional.empty(), Finding.Kind.valueOf(problem.kind().name()), problem.what(), problem.better(), file);
    }

    private void items(Collection<TagOrElementLocation> items, String file) {
        for (TagOrElementLocation one : items) {
            if (!one.tag()) {
                if (!BuiltInRegistries.ITEM.containsKey(one.id())) add(Optional.empty(), Finding.Kind.MISSING_ITEM, one.id().toString(), "", file);
            } else if (LootTables.tag(one.id().toString()).isEmpty()) {
                boolean exists = BuiltInRegistries.ITEM.getTag(TagKey.create(Registries.ITEM, one.id())).isPresent();
                add(Optional.empty(), exists ? Finding.Kind.EMPTY_TAG : Finding.Kind.MISSING_TAG, one.toString(), "", file);
            }
        }
    }
}
