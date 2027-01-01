package com.drehverschluss.lexiscope.server;

import com.drehverschluss.lexiscope.Constants;
import com.drehverschluss.lexiscope.codex.Codex;
import com.drehverschluss.lexiscope.codex.CodexMob;
import com.drehverschluss.lexiscope.data.Range;
import com.drehverschluss.lexiscope.strength.Strength;
import com.mojang.brigadier.CommandDispatcher;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.stream.Collectors;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.ResourceArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;

/** {@code /lexiscope list [bosses|mobs]} and {@code /lexiscope info <mob>} for operators. */
public final class LexiscopeCommand {
    /** A longer list goes into a file, the chat only shows the beginning. */
    private static final int MOST_LINES = 20;

    private LexiscopeCommand() {}

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher, CommandBuildContext context) {
        dispatcher.register(Commands.literal(Constants.MOD_ID).requires(source -> source.hasPermission(2))
                .then(Commands.literal("list").executes(command -> list(command.getSource(), "all"))
                        .then(Commands.literal("bosses").executes(command -> list(command.getSource(), "bosses")))
                        .then(Commands.literal("mobs").executes(command -> list(command.getSource(), "mobs"))))
                .then(Commands.literal("info").then(Commands.argument("mob", ResourceArgument.resource(context, Registries.ENTITY_TYPE))
                        .suggests((command, builder) -> SharedSuggestionProvider.suggestResource(CodexServer.codex(command.getSource().getServer()).mobs().stream().map(CodexMob::id), builder))
                        .executes(command -> info(command.getSource(), ResourceArgument.getResource(command, "mob", Registries.ENTITY_TYPE).value())))));
    }

    private static int list(CommandSourceStack source, String which) {
        List<CodexMob> mobs = CodexServer.codex(source.getServer()).mobs().stream().filter(mob -> which.equals("all") || mob.isBoss() == which.equals("bosses")).toList();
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
            Path file = source.getServer().getServerDirectory().resolve(Constants.MOD_ID).resolve(which + ".txt");
            try {
                Files.createDirectories(file.getParent());
                Files.writeString(file, table(source, mobs));
                say(source, ServerTexts.of("list.more", mobs.size() - MOST_LINES, Constants.MOD_ID + "/" + which + ".txt"));
            } catch (IOException e) {
                Constants.LOG.error("Lexiscope: can't write {}", file, e);
                source.sendFailure(ServerTexts.of("list.failed", Constants.MOD_ID + "/" + which + ".txt"));
            }
        }
        return mobs.size();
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
        rows.add(new String[] {"id", "name", "mod", "group", "tier", "found by", "health", "armor", "toughness", "attack", "attack kind", "level", "files"});
        for (CodexMob mob : mobs) {
            Optional<Strength> strength = strength(source, mob);
            rows.add(new String[] {mob.id().toString(), ServerTexts.name(mob.type()).getString(), mob.modName(), mob.isBoss() ? mob.miniboss() ? "miniboss" : "boss" : lower(mob.kind()),
                    mob.tier() > 0 ? String.valueOf(mob.tier()) : "-", lower(mob.foundBy()), text(strength.map(Strength::health)), text(strength.map(Strength::armor)),
                    text(strength.map(Strength::toughness)), text(strength.flatMap(Strength::attack)), strength.map(one -> lower(one.attackKind())).orElse("-"),
                    text(strength.flatMap(Strength::level)), mob.files().map(files -> files.files().stream().map(ResourceLocation::toString).collect(Collectors.joining(", "))).orElse("-")});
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

    private static String text(Optional<Range> range) {
        return range.map(Range::toString).orElse("-");
    }

    private static int info(CommandSourceStack source, EntityType<?> type) {
        Codex codex = CodexServer.codex(source.getServer());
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
        if (strength.isEmpty()) {
            say(source, ServerTexts.of("info.no_values"));
            return 1;
        }
        Strength values = strength.get();
        values.level().ifPresent(level -> say(source, ServerTexts.of("info.level", level.toString())));
        say(source, ServerTexts.of("info.defence", values.health().toString(), values.armor().toString(), values.toughness().toString()));
        Component kind = ServerTexts.of("attack." + values.attackKind().getSerializedName());
        if (values.attack().isEmpty()) say(source, ServerTexts.of("info.no_attack", kind));
        else {
            say(source, ServerTexts.of("info.attack", values.attack().get().toString(), kind));
            values.attackOnPlayers(source.getLevel().getDifficulty()).filter(now -> !now.equals(values.attack().get()))
                    .ifPresent(now -> say(source, ServerTexts.of("info.attack.now", now.toString(), source.getLevel().getDifficulty().getDisplayName())));
        }
        say(source, ServerTexts.of("info.memory"));
        mob.files().ifPresent(files -> say(source, ServerTexts.of("info.files", files.files().stream().map(ResourceLocation::toString).collect(Collectors.joining(", ")),
                files.entry().baseAttributes().isEmpty() ? "-" : files.entry().baseAttributes().keySet().stream().map(ResourceLocation::getPath).sorted().collect(Collectors.joining(", ")))));
        if (!values.sources().isEmpty()) say(source, ServerTexts.of("info.sources", String.join(", ", values.sources())));
        return 1;
    }

    private static Optional<Strength> strength(CommandSourceStack source, CodexMob mob) {
        return CodexServer.strength(mob, source.getLevel(), BlockPos.containing(source.getPosition()), source.getPlayer());
    }

    private static String lower(Enum<?> value) {
        return value.name().toLowerCase(Locale.ROOT);
    }

    /** Not sendSuccess: that stays silent with the game rule sendCommandFeedback off. */
    private static void say(CommandSourceStack source, Component text) {
        source.sendSystemMessage(text);
    }
}
