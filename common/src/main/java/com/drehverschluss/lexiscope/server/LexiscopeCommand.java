package com.drehverschluss.lexiscope.server;

import com.drehverschluss.lexiscope.Constants;
import com.drehverschluss.lexiscope.codex.Codex;
import com.drehverschluss.lexiscope.codex.CodexMob;
import com.drehverschluss.lexiscope.data.AttackKind;
import com.drehverschluss.lexiscope.data.MobEntry;
import com.drehverschluss.lexiscope.data.Range;
import com.drehverschluss.lexiscope.drops.DropCheck;
import com.drehverschluss.lexiscope.drops.Finding;
import com.drehverschluss.lexiscope.places.PlaceIndex;
import com.drehverschluss.lexiscope.places.PlaceOrigin;
import com.drehverschluss.lexiscope.platform.Services;
import com.drehverschluss.lexiscope.progress.MobProgress;
import com.drehverschluss.lexiscope.scan.Scanners;
import com.drehverschluss.lexiscope.strength.Strength;
import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.DynamicCommandExceptionType;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Collectors;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.GameProfileArgument;
import net.minecraft.commands.arguments.ResourceArgument;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;

/**
 * {@code /lexiscope list [bosses|mobs]}, {@code info <mob>}, {@code check}, {@code progress reset <player> [mob]}, {@code progress set <player> <mob> <kills>} and
 * {@code unlocking [mobs <open|kills>|bosses <open|scanner>]} for operators.
 */
public final class LexiscopeCommand {
    /** A longer list goes into a file, the chat only shows the beginning. */
    private static final int MOST_LINES = 20;
    private static final int MOST_PLACES = 8;

    private LexiscopeCommand() {}

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher, CommandBuildContext context) {
        dispatcher.register(Commands.literal(Constants.MOD_ID).requires(source -> source.hasPermission(2))
                .then(Commands.literal("list").executes(command -> list(command.getSource(), "all"))
                        .then(Commands.literal("bosses").executes(command -> list(command.getSource(), "bosses")))
                        .then(Commands.literal("mobs").executes(command -> list(command.getSource(), "mobs"))))
                .then(Commands.literal("info").then(Commands.argument("mob", ResourceArgument.resource(context, Registries.ENTITY_TYPE))
                        .suggests(LexiscopeCommand::suggest)
                        .executes(command -> info(command.getSource(), ResourceArgument.getResource(command, "mob", Registries.ENTITY_TYPE).value()))))
                .then(Commands.literal("check").executes(command -> check(command.getSource())))
                .then(Commands.literal("progress").then(Commands.literal("reset").then(Commands.argument("player", GameProfileArgument.gameProfile())
                        .executes(command -> reset(command.getSource(), GameProfileArgument.getGameProfiles(command, "player"), null))
                        .then(Commands.argument("mob", ResourceLocationArgument.id()).suggests(LexiscopeCommand::suggestEntries)
                                .executes(command -> reset(command.getSource(), GameProfileArgument.getGameProfiles(command, "player"), entry(command))))))
                        .then(Commands.literal("set").then(Commands.argument("player", GameProfileArgument.gameProfile()).then(Commands.argument("mob", ResourceLocationArgument.id()).suggests(LexiscopeCommand::suggestEntries)
                                .then(Commands.argument("kills", IntegerArgumentType.integer(0)).executes(command -> set(command.getSource(), GameProfileArgument.getGameProfiles(command, "player"), entry(command), IntegerArgumentType.getInteger(command, "kills"))))))))
                .then(Commands.literal("unlocking").executes(command -> bosses(command.getSource(), null) + mobs(command.getSource(), null))
                        .then(Commands.literal("mobs").executes(command -> mobs(command.getSource(), null))
                                .then(Commands.literal("open").executes(command -> mobs(command.getSource(), false)))
                                .then(Commands.literal("kills").executes(command -> mobs(command.getSource(), true))))
                        .then(Commands.literal("bosses").executes(command -> bosses(command.getSource(), null))
                                .then(Commands.literal("open").executes(command -> bosses(command.getSource(), false)))
                                .then(Commands.literal("scanner").executes(command -> bosses(command.getSource(), true))))));
    }

    private static final DynamicCommandExceptionType UNKNOWN = new DynamicCommandExceptionType(id -> ServerTexts.of("info.unknown", id.toString()));

    private static CompletableFuture<Suggestions> suggestEntries(CommandContext<CommandSourceStack> command, SuggestionsBuilder builder) {
        return SharedSuggestionProvider.suggestResource(CodexServer.of(command.getSource().getServer()).codex().entries().stream().map(CodexMob::id), builder);
    }

    private static CodexMob entry(CommandContext<CommandSourceStack> command) throws CommandSyntaxException {
        ResourceLocation id = ResourceLocationArgument.getId(command, "mob");
        return CodexServer.of(command.getSource().getServer()).codex().get(id).orElseThrow(() -> UNKNOWN.create(id));
    }

    private static Component name(CodexMob mob) {
        return mob.special().<Component>map(special -> Component.translatable(special.file().content().name())).orElseGet(() -> ServerTexts.name(mob.type()));
    }

    /** Only the counter of Lexiscope, the statistics of the game stay. To see what a player sees after so many kills. */
    private static int set(CommandSourceStack source, Collection<GameProfile> players, CodexMob mob, int kills) {
        for (GameProfile player : players) {
            CodexServer.of(source.getServer()).tracker().setKills(player.getId(), mob.id(), kills);
            say(source, ServerTexts.of("set", player.getName(), name(mob), kills));
        }
        return players.size();
    }

    /** @param byScanner null only asks */
    private static int bosses(CommandSourceStack source, @Nullable Boolean byScanner) {
        if (byScanner != null) Services.PLATFORM.setBossesByScanner(byScanner);
        CodexServer.of(source.getServer()).checkSettings();
        boolean now = Services.PLATFORM.bossesByScanner(), works = now && Scanners.areActive();
        say(source, ServerTexts.of(works ? "unlocking.bosses.scanner" : now ? Scanners.isThere() ? "unlocking.bosses.scanners_off" : "unlocking.bosses.no_scanners" : "unlocking.bosses.open"));
        return works ? 1 : 0;
    }

    /** @param byKills null only asks */
    private static int mobs(CommandSourceStack source, @Nullable Boolean byKills) {
        if (byKills != null) Services.PLATFORM.setMobsByKills(byKills);
        CodexServer.of(source.getServer()).checkSettings();
        boolean now = Services.PLATFORM.mobsByKills();
        say(source, ServerTexts.of(now ? "unlocking.mobs.kills" : "unlocking.mobs.open"));
        return now ? 1 : 0;
    }

    private static CompletableFuture<Suggestions> suggest(CommandContext<CommandSourceStack> command, SuggestionsBuilder builder) {
        return SharedSuggestionProvider.suggestResource(CodexServer.of(command.getSource().getServer()).codex().mobs().stream().map(CodexMob::id), builder);
    }

    private static int reset(CommandSourceStack source, Collection<GameProfile> players, @Nullable CodexMob mob) {
        for (GameProfile player : players) {
            CodexServer.of(source.getServer()).reset(player.getId(), mob == null ? null : mob.id());
            say(source, mob == null ? ServerTexts.of("reset.all", player.getName()) : ServerTexts.of("reset.mob", player.getName(), name(mob)));
        }
        return players.size();
    }

    private static int list(CommandSourceStack source, String which) {
        List<CodexMob> mobs = CodexServer.of(source.getServer()).codex().mobs().stream().filter(mob -> which.equals("all") || mob.isBoss() == which.equals("bosses")).toList();
        long bosses = mobs.stream().filter(CodexMob::isBoss).count();
        Component count = switch (which) {
            case "bosses" -> ServerTexts.of("list.bosses", bosses);
            case "mobs" -> ServerTexts.of("list.mobs", mobs.size());
            default -> ServerTexts.of("list.all", bosses, mobs.size() - bosses);
        };
        say(source, count.copy().withStyle(ChatFormatting.GOLD));
        boolean isLong = mobs.size() > MOST_LINES;
        for (CodexMob mob : isLong ? mobs.subList(0, MOST_LINES) : mobs) {
            say(source, Component.literal("- ").append(ServerTexts.name(mob.type())).append(Component.literal(" (" + mob.id() + ") ").withStyle(ChatFormatting.GRAY)).append(group(mob)));
        }
        if (isLong) {
            write(source, which + ".txt", table(source, mobs)).ifPresent(file -> say(source, ServerTexts.of("list.more", mobs.size() - MOST_LINES, file)));
        }
        return mobs.size();
    }

    /** Says so if it does not work. @return the path to click on */
    private static Optional<Component> write(CommandSourceStack source, String name, String text) {
        Path file = source.getServer().getServerDirectory().resolve(Constants.MOD_ID).resolve(name).toAbsolutePath().normalize();
        String shown = Constants.MOD_ID + "/" + name;
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, text);
        } catch (IOException e) {
            Constants.LOG.error("Lexiscope: can't write {}", file, e);
            source.sendFailure(ServerTexts.of("list.failed", shown));
            return Optional.empty();
        }
        // Only on the own computer a click can open it, and the game refuses to send such a click from a server.
        boolean isHere = source.getPlayer() != null && source.getServer().isSingleplayerOwner(source.getPlayer().getGameProfile());
        return Optional.of(Component.literal(shown).withStyle(style -> style.withUnderlined(true).withColor(ChatFormatting.AQUA)
                .withClickEvent(new ClickEvent(isHere ? ClickEvent.Action.OPEN_FILE : ClickEvent.Action.COPY_TO_CLIPBOARD, file.toString()))
                .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, ServerTexts.of(isHere ? "file.open" : "file.copy", file.toString())))));
    }

    // ------------------------------------------------------------ check

    /** The chat only gets the numbers, everything else is in the file. @return how much is wrong */
    private static int check(CommandSourceStack source) {
        CodexServer server = CodexServer.of(source.getServer());
        if (!server.drops().isReady()) {
            source.sendFailure(ServerTexts.of("check.reading"));
            return 0;
        }
        long start = System.nanoTime();
        List<Finding> all = DropCheck.run(source.getServer(), server.codex(), server.drops());
        List<Finding> open = all.stream().filter(finding -> !finding.accepted()).toList();
        long bosses = server.codex().mobs().stream().filter(CodexMob::isBoss).count();
        Constants.LOG.info("Lexiscope: checked {} bosses in {} ms, {} findings", bosses, (System.nanoTime() - start) / 1_000_000, open.size());
        say(source, ServerTexts.of("check.done", bosses, server.drops().tableCount()).withStyle(ChatFormatting.GOLD));
        if (open.isEmpty()) say(source, ServerTexts.of("check.fine").withStyle(ChatFormatting.GREEN));
        for (Finding.Kind kind : Finding.Kind.values()) {
            long count = open.stream().filter(finding -> finding.kind() == kind).count();
            if (count > 0) say(source, Component.literal("- ").append(ServerTexts.of("check." + kind.code())).append(": " + count));
        }
        if (all.size() > open.size()) say(source, ServerTexts.of("check.accepted", all.size() - open.size()).withStyle(ChatFormatting.GRAY));
        write(source, "check.txt", report(server, all, bosses)).ifPresent(file -> say(source, ServerTexts.of("check.file", file)));
        return open.size();
    }

    /** Boss by boss, for pack makers. Always English. */
    private static String report(CodexServer server, List<Finding> all, long bosses) {
        StringBuilder text = new StringBuilder("Lexiscope check: " + bosses + " bosses, " + server.drops().tableCount() + " loot tables\n");
        for (boolean accepted : new boolean[] {false, true}) {
            List<Finding> these = all.stream().filter(finding -> finding.accepted() == accepted).toList();
            if (!these.isEmpty() && accepted) text.append("\n\n=== Accepted in the file of the mob\n");
            if (these.isEmpty() && !accepted) text.append("\nNo problems found.\n");
            Object before = null;
            for (Finding finding : these) {
                if (!finding.mob().equals(before)) text.append("\n").append(finding.mob().map(ResourceLocation::toString).orElse("Files")).append("\n");
                before = finding.mob();
                text.append("  ").append(ServerTexts.english("check." + finding.kind().code())).append(": ").append(finding.what()).append("   [").append(finding.kind().code()).append("]\n");
                if (!finding.hint().isEmpty()) text.append("      ").append(ServerTexts.english("check." + finding.kind().code() + ".hint")).append(" ").append(finding.hint()).append("\n");
                if (!finding.where().isEmpty()) text.append("      in ").append(finding.where()).append("\n");
            }
        }
        if (!all.isEmpty()) text.append("\nIf something is meant to be so, write the word in brackets into the file of the mob: \"accepted\": [\"empty_table\"], or only for one id: \"accepted\": [\"empty_table some:table\"].\n");
        return text.toString();
    }

    /** "Boss, tier 3" or "Hostile". */
    private static Component group(CodexMob mob) {
        if (!mob.isBoss()) return ServerTexts.of("kind." + lower(mob.kind()));
        String key = mob.miniboss() ? "group.miniboss" : "group.boss";
        return mob.tier() > 0 ? ServerTexts.of(key + ".tier", mob.tier()) : ServerTexts.of(key);
    }

    /** Everything about every mob, for pack makers. Always English. */
    private static String table(CommandSourceStack source, List<CodexMob> mobs) {
        List<String[]> rows = new ArrayList<>();
        rows.add(new String[] {"id", "name", "mod", "group", "tier", "found by", "health", "armor", "toughness", "attack", "attack kind", "level", "files", "places from", "places"});
        for (CodexMob mob : mobs) {
            Optional<Strength> strength = strength(source, mob);
            rows.add(new String[] {mob.id().toString(), ServerTexts.name(mob.type()).getString(), mob.modName(), mob.isBoss() ? mob.miniboss() ? "miniboss" : "boss" : lower(mob.kind()),
                    mob.tier() > 0 ? String.valueOf(mob.tier()) : "-", lower(mob.foundBy()), text(strength.map(Strength::health)), text(strength.map(Strength::armor)),
                    text(strength.map(Strength::toughness)), text(strength.flatMap(Strength::attack)), strength.map(one -> one.attackKinds().stream().map(LexiscopeCommand::lower).collect(Collectors.joining(" + "))).orElse("-"),
                    text(strength.flatMap(Strength::level)), mob.files().map(files -> files.files().stream().map(ResourceLocation::toString).collect(Collectors.joining(", "))).orElse("-"),
                    CodexServer.of(source.getServer()).places().of(mob.id()).map(known -> lower(known.origin())).orElse("-"), CodexServer.of(source.getServer()).places().of(mob.id()).map(LexiscopeCommand::places).orElse("-")});
        }
        int[] widths = new int[rows.get(0).length];
        for (String[] row : rows) for (int i = 0; i < row.length; i++) widths[i] = Math.max(widths[i], row[i].length());
        StringBuilder text = new StringBuilder();
        for (String[] row : rows) {
            StringBuilder line = new StringBuilder();
            for (int i = 0; i < row.length; i++) line.append(row[i]).append(" ".repeat(widths[i] - row[i].length() + 2));
            text.append(line.toString().stripTrailing()).append('\n');
        }
        return text.toString();
    }

    private static String places(PlaceIndex.Known known) {
        return known.places().isEmpty() ? "nowhere" : known.places().stream().map(place -> lower(place.type()) + place.id().map(id -> " " + id).orElse("") + place.dimension().map(id -> " in " + id).orElse("")).collect(Collectors.joining(", "));
    }

    private static String text(Optional<Range> range) {
        return range.map(Range::toString).orElse("-");
    }

    private static int info(CommandSourceStack source, EntityType<?> type) {
        CodexServer server = CodexServer.of(source.getServer());
        Codex codex = server.codex();
        Optional<CodexMob> found = codex.get(type);
        if (found.isEmpty()) {
            source.sendFailure(ServerTexts.of(codex.isHidden(type) ? "info.hidden" : "info.unknown", ServerTexts.name(type)));
            return 0;
        }
        CodexMob mob = found.get();
        say(source, ServerTexts.name(type).withStyle(ChatFormatting.GOLD).append(Component.literal(" (" + mob.id() + ")").withStyle(ChatFormatting.GRAY)));
        say(source, ServerTexts.of("info.mod", mob.modName()));
        say(source, ServerTexts.of("info.group", group(mob), ServerTexts.of("found." + lower(mob.foundBy()))));
        mob.files().flatMap(files -> files.entry().dimension()).ifPresent(dimension -> say(source, ServerTexts.of("info.dimension", dimension.toString())));
        Optional<Strength> strength = strength(source, mob);
        if (strength.isEmpty()) say(source, ServerTexts.of("info.no_values"));
        else values(source, mob, strength.get());
        where(source, server, mob);
        if (source.getPlayer() != null) progress(source, mob, server.progress(source.getPlayer().getUUID(), mob.id()));
        return 1;
    }

    private static void values(CommandSourceStack source, CodexMob mob, Strength values) {
        values.level().ifPresent(level -> say(source, ServerTexts.of("info.level", level.toString())));
        say(source, ServerTexts.of("info.defence", values.health().toString(), values.armor().toString(), values.toughness().toString()));
        boolean both = values.attackKinds().contains(AttackKind.MELEE) && values.attackKinds().size() > 1;
        MutableComponent kind = Component.empty();
        values.attackKinds().stream().filter(one -> !both || one != AttackKind.MELEE).forEach(one -> kind.append(kind.getSiblings().isEmpty() ? "" : ", ").append(ServerTexts.of("attack." + one.getSerializedName())));
        if (values.attack().isEmpty()) say(source, ServerTexts.of("info.no_attack", kind));
        else {
            say(source, ServerTexts.of(both ? "info.attack.both" : "info.attack", values.attack().get().toString(), kind));
            values.attackOnPlayers(source.getLevel().getDifficulty()).filter(now -> !now.equals(values.attack().get()))
                    .ifPresent(now -> say(source, ServerTexts.of("info.attack.now", now.toString(), source.getLevel().getDifficulty().getDisplayName())));
        }
        say(source, ServerTexts.of("info.memory"));
        mob.files().ifPresent(files -> say(source, ServerTexts.of("info.files", files.files().stream().map(ResourceLocation::toString).collect(Collectors.joining(", ")),
                files.entry().baseAttributes().isEmpty() ? "-" : files.entry().baseAttributes().keySet().stream().map(ResourceLocation::getPath).sorted().collect(Collectors.joining(", ")))));
        if (!values.sources().isEmpty()) say(source, ServerTexts.of("info.sources", String.join(", ", values.sources())));
        if (values.adjusted()) say(source, ServerTexts.of("info.adjusted"));
    }

    private static void where(CommandSourceStack source, CodexServer server, CodexMob mob) {
        Optional<PlaceIndex.Known> known = server.places().of(mob.id());
        if (known.isEmpty()) say(source, ServerTexts.of("info.place.unknown"));
        else {
            say(source, ServerTexts.of("info.places", ServerTexts.of("origin." + lower(known.get().origin()))));
            if (known.get().places().isEmpty()) say(source, Component.literal("- ").append(ServerTexts.of("place.nowhere")));
            known.get().places().stream().limit(MOST_PLACES).forEach(place -> say(source, Component.literal("- ").append(place(place, known.get().origin()))));
            if (known.get().places().size() > MOST_PLACES) say(source, ServerTexts.of("place.more", known.get().places().size() - MOST_PLACES));
        }
        if (server.isSearching()) say(source, ServerTexts.of("info.place.searching"));
    }

    private static Component place(MobEntry.Place place, PlaceOrigin origin) {
        String dimension = place.dimension().map(ResourceLocation::toString).orElse("");
        return switch (place.type()) {
            case SUMMONED -> ServerTexts.of("place.summoned");
            case NATURAL -> dimension.isEmpty() ? ServerTexts.of("place.natural") : ServerTexts.of(origin == PlaceOrigin.FOUND ? "place.almost_everywhere" : "place.natural.in", dimension);
            case STRUCTURE, BIOME -> ServerTexts.of("place." + lower(place.type()) + (dimension.isEmpty() ? "" : ".in"), place.id().map(ResourceLocation::toString).orElse("?"), dimension);
        };
    }

    private static void progress(CommandSourceStack source, CodexMob mob, MobProgress.View progress) {
        if (!mob.isBoss()) say(source, ServerTexts.of("info.progress.mob", progress.kills(), progress.deaths()));
        else if (!progress.met()) say(source, ServerTexts.of("info.progress.none"));
        else {
            say(source, ServerTexts.of("info.progress.boss", progress.kills(), progress.deaths()));
            if (progress.best() < 1) say(source, ServerTexts.of("info.progress.best", Math.max(1, Math.round(progress.best() * 100)) + " %"));
        }
    }

    private static Optional<Strength> strength(CommandSourceStack source, CodexMob mob) {
        return CodexServer.of(source.getServer()).strength(mob, source.getLevel(), BlockPos.containing(source.getPosition()), source.getPlayer());
    }

    private static String lower(Enum<?> value) {
        return value.name().toLowerCase(Locale.ROOT);
    }

    /** Not sendSuccess: that stays silent with the game rule sendCommandFeedback off. */
    private static void say(CommandSourceStack source, Component text) {
        source.sendSystemMessage(text);
    }
}
