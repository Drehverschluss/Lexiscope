package com.drehverschluss.lexiscope.compat;

import com.drehverschluss.lexiscope.Constants;
import com.drehverschluss.lexiscope.drops.DropSources;
import com.drehverschluss.lexiscope.client.ClientQuests;
import com.drehverschluss.lexiscope.client.MapViewer;
import com.drehverschluss.lexiscope.client.Partner;
import com.drehverschluss.lexiscope.client.QuestViewer;
import com.drehverschluss.lexiscope.platform.Services;
import com.drehverschluss.lexiscope.quests.ServerQuests;
import com.drehverschluss.lexiscope.scan.Scanners;
import com.drehverschluss.lexiscope.server.CodexServer;
import com.drehverschluss.lexiscope.strength.BossHealthRule;
import com.drehverschluss.lexiscope.strength.StrengthSources;
import java.util.HashSet;
import java.util.Set;
import net.neoforged.fml.ModList;
import org.apache.maven.artifact.versioning.DefaultArtifactVersion;

/**
 * The only place that knows other mods. Every connection is a class of its own behind one of the interfaces of Lexiscope and is only touched if its mod is installed. A
 * version that does not fit only costs this one connection and one line in the log.
 *
 * <p>A new connection: a class in this package, and a line in {@link #connect()}.
 */
public final class Connections {
    /** What is already in the log. A mod can have one connection for strength and one for drops. */
    private static final Set<String> CONNECTED = new HashSet<>();

    private Connections() {}

    public static void connect() {
        // In the order the values are explained in. The sum is the same in every order.
        connect("dynamic_difficulty", () -> StrengthSources.add(new DynamicDifficultySource()));
        connect("dungeon_difficulty", () -> StrengthSources.add(new DungeonDifficultySource()));
        connect("apotheosis", () -> StrengthSources.add(new ApotheosisSource()));
        StrengthSources.add(new BossHealthRule());

        connect("dungeon_difficulty", () -> DropSources.add(new DungeonDifficultyLoot()));
        connect("dynamic_difficulty", () -> DropSources.add(new DynamicDifficultyLoot()));
        connect("lootintegrations", () -> DropSources.add(new LootIntegrationsLoot()));
        connect("spell_engine", () -> DropSources.add(new SpellEngineLoot()));
        connect("apotheosis", () -> DropSources.add(new ApotheosisLoot()));
        connect("flaskborne", () -> DropSources.add(new FlaskborneLoot()));
        connect("mowziesmobs", () -> DropSources.add(new MowziesMobsLoot()));
        connect("bosses_of_mass_destruction", () -> DropSources.add(new BossesOfMassDestructionLoot()));
        connect("brutalbosses", () -> DropSources.add(new BrutalBossesLoot()));
        connect("renegades", () -> DropSources.add(new RenegadesLoot()));

        // Older ones only have the map, and nothing other mods could ask.
        connect("journeyscope", "0.3.0", () -> Scanners.set(new JourneyscopeScanners(CodexServer.SCANNERS)));
        connect("ftbquests", () -> ServerQuests.set(new FtbQuestsServer()));
    }

    /** What needs classes of the client, called from there. */
    public static void connectClient() {
        connect("journeyscope", "0.3.0", () -> MapViewer.set(new JourneyscopeMap()));
        connect("ftbquests", () -> ClientQuests.set(quests()));
    }

    /** What has to wait until all mods are loaded: the button in Gearscope comes behind its own ones. */
    public static void connectWindows() {
        connect("gearscope", "0.7.0", () -> Partner.set(gearscope()));
    }

    private static QuestViewer quests() {
        try {
            return new FtbQuestsViewer();
        } catch (NoSuchMethodException e) {
            throw new IllegalStateException(e);
        }
    }

    private static Partner.Window gearscope() {
        try {
            return new GearscopeWindow();
        } catch (NoSuchMethodException e) {
            throw new IllegalStateException(e);
        }
    }

    /** @param least an older version is no mistake, only this connection is missing then */
    private static void connect(String mod, String least, Runnable connect) {
        if (!isInstalled(mod) || new DefaultArtifactVersion(version(mod)).compareTo(new DefaultArtifactVersion(least)) >= 0) connect(mod, connect);
        else if (CONNECTED.add(mod)) Constants.LOG.warn("Lexiscope: no connection with {} {}, it needs {} or newer", mod, version(mod), least);
    }

    /** @param connect must only name classes of this package. Everything of the other mod is touched in the constructor, so that it fails here and not in the game */
    private static void connect(String mod, Runnable connect) {
        if (!Services.PLATFORM.isModLoaded(mod)) return;
        try {
            connect.run();
            if (CONNECTED.add(mod)) Constants.LOG.info("Lexiscope: connected with {} {}", mod, version(mod));
        } catch (RuntimeException | LinkageError e) {
            Constants.LOG.error("Lexiscope: no connection with {} {}, maybe this version is too new or too old: {}", mod, version(mod), e.toString());
            Constants.LOG.debug("Lexiscope: details", e);
        }
    }

    static boolean isInstalled(String mod) {
        return Services.PLATFORM.isModLoaded(mod);
    }

    static String version(String mod) {
        return ModList.get().getModContainerById(mod).map(container -> container.getModInfo().getVersion().toString()).orElse("?");
    }
}
