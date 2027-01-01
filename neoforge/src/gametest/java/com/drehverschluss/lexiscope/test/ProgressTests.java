package com.drehverschluss.lexiscope.test;

import static com.drehverschluss.lexiscope.test.Bot.hit;
import static com.drehverschluss.lexiscope.test.Check.equal;
import static com.drehverschluss.lexiscope.test.Check.that;
import static com.drehverschluss.lexiscope.test.TestList.id;
import static com.drehverschluss.lexiscope.test.TestList.server;

import com.drehverschluss.lexiscope.progress.MobProgress;
import com.drehverschluss.lexiscope.progress.Progress;
import com.drehverschluss.lexiscope.progress.Tracker;
import com.drehverschluss.lexiscope.server.WorldFile;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.stats.Stats;
import net.minecraft.world.damagesource.DamageSources;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.phys.Vec3;

/** Kills, deaths and fights, with real players on the server. The boss is a harmless mob of the tests with 20 health. */
final class ProgressTests {
    private static final ResourceLocation ZOMBIE = id("minecraft:zombie"), BOSS = id("five_d");

    private ProgressTests() {}

    static void register() {
        TestList.add("progress_normal_mobs", helper -> with(helper, ProgressTests::normalMobs));
        TestList.add("progress_statistics_of_the_game", helper -> with(helper, ProgressTests::statistics));
        TestList.add("progress_victory_for_everybody_with_damage", helper -> with(helper, ProgressTests::victory));
        TestList.add("progress_lost_fights", helper -> with(helper, ProgressTests::lostFights));
        TestList.add("progress_given_up", helper -> with(helper, ProgressTests::givenUp));
        TestList.add("progress_strange_deaths", helper -> with(helper, ProgressTests::strangeDeaths));
        TestList.add("progress_reset", helper -> with(helper, ProgressTests::reset));
        TestList.add("progress_file", ProgressTests::file);
        TestList.add("progress_broken_file_is_kept", helper -> brokenFile());
    }

    /** A file the game can't read would be replaced by an empty one. */
    private static void brokenFile() {
        try {
            Path folder = Files.createTempDirectory("lexiscope"), file = folder.resolve("lexiscope_progress.dat");
            WorldFile.putAside(file);
            equal(names(folder), List.of(), "no file, nothing to do");
            CompoundTag all = new CompoundTag(), data = new CompoundTag();
            data.putInt("format", 1);
            all.put("data", data);
            NbtIo.writeCompressed(all, file);
            byte[] good = Files.readAllBytes(file);
            WorldFile.putAside(file);
            equal(names(folder), List.of("lexiscope_progress.dat"), "a good one stays");
            data.putInt("format", 99);
            NbtIo.writeCompressed(all, file);
            WorldFile.putAside(file);
            equal(names(folder), List.of("lexiscope_progress.dat"), "and so does one of a newer version");
            List<byte[]> broken = List.of(new byte[0], "nonsense".getBytes(), Arrays.copyOf(good, good.length / 2), new byte[500]);
            for (byte[] one : broken) {
                Files.write(file, one);
                WorldFile.putAside(file);
                that(!Files.exists(file), "put aside");
            }
            NbtIo.writeCompressed(new CompoundTag(), file); // can be read, but there is nothing in it
            WorldFile.putAside(file);
            equal(names(folder), List.of("lexiscope_progress.dat.broken-1", "lexiscope_progress.dat.broken-2", "lexiscope_progress.dat.broken-3", "lexiscope_progress.dat.broken-4", "lexiscope_progress.dat.broken-5"), "every one is kept");
            for (int i = 0; i < broken.size(); i++) that(Arrays.equals(Files.readAllBytes(folder.resolve("lexiscope_progress.dat.broken-" + (i + 1))), broken.get(i)), "unchanged");
            for (String name : names(folder)) Files.delete(folder.resolve(name));
            Files.delete(folder);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static List<String> names(Path folder) throws IOException {
        try (var files = Files.list(folder)) {
            return files.map(one -> one.getFileName().toString()).sorted().toList();
        }
    }

    private interface Test {
        void run(Scene scene);
    }

    /** Two players and everything they meet. */
    private record Scene(GameTestHelper helper, ServerLevel level, Vec3 place, Bot a, Bot b, java.util.List<Entity> made) {
        DamageSources by() {
            return level.damageSources();
        }

        Mob mob(ResourceLocation type) {
            Mob mob = (Mob) BuiltInRegistries.ENTITY_TYPE.get(type).create(level);
            mob.moveTo(place);
            mob.setNoAi(true);
            level.addFreshEntity(mob);
            made.add(mob);
            return mob;
        }

        Wolf wolfOf(Bot owner) {
            Wolf wolf = (Wolf) mob(id("minecraft:wolf"));
            wolf.tame(owner.player);
            return wolf;
        }

        MobProgress.View of(Bot bot, ResourceLocation mob) {
            return server(helper).progress(bot.id(), mob);
        }

        void kills(int a, int b, ResourceLocation mob, String what) {
            equal(of(this.a, mob).kills() + " and " + of(this.b, mob).kills(), a + " and " + b, what);
        }
    }

    private static void with(GameTestHelper helper, Test test) {
        Vec3 place = helper.absolutePos(new BlockPos(0, 2, 0)).getCenter();
        java.util.List<Entity> made = new java.util.ArrayList<>();
        try (Bot a = new Bot(helper.getLevel(), "LexiA", place); Bot b = new Bot(helper.getLevel(), "LexiB", place)) {
            test.run(new Scene(helper, helper.getLevel(), place, a, b, made));
        } finally {
            made.forEach(Entity::discard);
        }
    }

    private static void normalMobs(Scene s) {
        hit(s.mob(ZOMBIE), s.by().playerAttack(s.a.player), 1000);
        s.kills(1, 0, ZOMBIE, "alone");
        Mob falling = s.mob(ZOMBIE);
        hit(falling, s.by().playerAttack(s.a.player), 1);
        hit(falling, s.by().fall(), 1000);
        s.kills(2, 0, ZOMBIE, "a fall after a hit");
        hit(s.mob(ZOMBIE), s.by().mobAttack(s.wolfOf(s.a)), 1000);
        s.kills(3, 0, ZOMBIE, "the own wolf");
        hit(s.mob(ZOMBIE), s.by().fall(), 1000);
        s.kills(3, 0, ZOMBIE, "only a fall");
        Mob both = s.mob(ZOMBIE);
        hit(both, s.by().playerAttack(s.a.player), 1);
        hit(both, s.by().playerAttack(s.b.player), 1000);
        s.kills(3, 1, ZOMBIE, "the last hit of two players");
        server(s.helper).tracker().died(both);
        s.kills(3, 1, ZOMBIE, "a death that is reported twice");
        hit(s.a.player, s.by().mobAttack(s.mob(ZOMBIE)), 1000);
        equal(s.of(s.a, ZOMBIE).deaths(), 1, "killed by a zombie");
        // The game itself has counted less, the next join must not change anything
        server(s.helper).tracker().joined(s.a.player);
        s.kills(3, 1, ZOMBIE, "joining again");
    }

    private static void statistics(Scene s) {
        s.a.player.getStats().setValue(s.a.player, Stats.ENTITY_KILLED.get(EntityType.ZOMBIE), 40);
        s.a.player.getStats().setValue(s.a.player, Stats.ENTITY_KILLED_BY.get(EntityType.ZOMBIE), 2);
        server(s.helper).tracker().joined(s.a.player);
        equal(s.of(s.a, ZOMBIE), new MobProgress.View(40, 2, true, 1), "an old world");
        hit(s.mob(ZOMBIE), s.by().playerAttack(s.a.player), 1000);
        server(s.helper).tracker().joined(s.a.player);
        s.kills(41, 0, ZOMBIE, "one more, and not twice");
        // After a crash: the statistics were saved later than the file of Lexiscope
        s.a.player.getStats().setValue(s.a.player, Stats.ENTITY_KILLED.get(EntityType.ZOMBIE), 50);
        server(s.helper).tracker().joined(s.a.player);
        server(s.helper).tracker().joined(s.a.player);
        s.kills(50, 0, ZOMBIE, "the larger number");
    }

    private static void victory(Scene s) {
        Mob boss = s.mob(BOSS);
        hit(boss, s.by().mobAttack(s.wolfOf(s.a)), 1);
        that(s.of(s.a, BOSS).met() && !s.of(s.b, BOSS).met(), "met through the wolf");
        hit(boss, s.by().playerAttack(s.b.player), 1000);
        s.kills(1, 1, BOSS, "one with a wolf, one with the last hit");
        server(s.helper).tracker().died(boss);
        boss.remove(Entity.RemovalReason.KILLED);
        s.kills(1, 1, BOSS, "a death that is reported twice");
        equal(s.of(s.a, BOSS).best(), 1F, "a victory is no lost fight");

        Mob second = s.mob(BOSS);
        hit(s.a.player, s.by().mobAttack(second), 1);
        hit(second, s.by().playerAttack(s.b.player), 1000);
        s.kills(1, 2, BOSS, "being hit is not enough");

        Mob third = s.mob(BOSS);
        hit(third, s.by().playerAttack(s.a.player), 1);
        s.a.leave();
        hit(third, s.by().fall(), 1000);
        s.kills(2, 2, BOSS, "the player has left, the boss dies of something else");
    }

    private static void lostFights(Scene s) {
        Mob boss = s.mob(BOSS);
        hit(boss, s.by().playerAttack(s.a.player), 12);
        hit(boss, s.by().playerAttack(s.b.player), 2);
        boss.setHealth(20);
        hit(s.a.player, s.by().fall(), 1000);
        equal(s.of(s.a, BOSS), new MobProgress.View(0, 1, true, 0.3F), "a fall in the fight, 6 of 20 left at the best moment");
        equal(s.of(s.b, BOSS), new MobProgress.View(0, 0, true, 1), "the other one still fights");
        hit(s.b.player, s.by().mobAttack(boss), 1000);
        equal(s.of(s.b, BOSS), new MobProgress.View(0, 1, true, 0.3F), "killed by the boss, counted once");
        hit(boss, s.by().fall(), 1000);
        s.kills(1, 1, BOSS, "both have hurt it, so both have it");
        equal(s.of(s.a, BOSS).best(), 0.3F, "the best try stays");
    }

    private static void givenUp(Scene s) {
        Mob boss = s.mob(BOSS);
        hit(boss, s.by().playerAttack(s.a.player), 5);
        s.a.leave();
        equal(s.of(s.a, BOSS), new MobProgress.View(0, 0, true, 0.75F), "left the world");
        hit(boss, s.by().playerAttack(s.b.player), 5);
        boss.discard();
        equal(s.of(s.b, BOSS), new MobProgress.View(0, 0, true, 0.5F), "the boss is gone");

        int[] now = {1000};
        Progress progress = new Progress();
        Tracker tracker = new Tracker(s.level.getServer(), () -> TestList.codex(s.helper), progress, (mob, player) -> {}, () -> now[0]);
        Mob other = s.mob(BOSS);
        other.setHealth(8);
        tracker.damaged(other, s.by().playerAttack(s.b.player));
        now[0] += Tracker.BREAK - 1;
        tracker.endOldFights();
        equal(progress.view(s.b.id(), BOSS).best(), 1F, "the fight goes on");
        now[0]++;
        tracker.endOldFights();
        equal(progress.view(s.b.id(), BOSS).best(), 0.4F, "a minute without damage");
        tracker.died(s.b.player);
        equal(progress.view(s.b.id(), BOSS).deaths(), 0, "a death after the fight");
        other.setHealth(4);
        tracker.damaged(other, s.by().playerAttack(s.b.player));
        tracker.stopping();
        equal(progress.view(s.b.id(), BOSS).best(), 0.2F, "the server stops");
    }

    private static void strangeDeaths(Scene s) {
        Mob quiet = s.mob(BOSS);
        hit(quiet, s.by().playerAttack(s.a.player), 1);
        quiet.remove(Entity.RemovalReason.KILLED);
        s.kills(1, 0, BOSS, "a boss that never reports its death");
        Mob sleeping = s.mob(BOSS);
        hit(sleeping, s.by().playerAttack(s.a.player), 1);
        sleeping.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
        s.kills(1, 0, BOSS, "unloading is no death");
    }

    private static void reset(Scene s) {
        s.a.player.getStats().setValue(s.a.player, Stats.ENTITY_KILLED.get(EntityType.ZOMBIE), 40);
        s.a.player.getStats().setValue(s.a.player, Stats.ENTITY_KILLED.get(EntityType.COW), 5);
        Tracker tracker = server(s.helper).tracker();
        tracker.joined(s.a.player);
        tracker.reset(s.a.id(), ZOMBIE);
        tracker.joined(s.a.player);
        equal(s.of(s.a, ZOMBIE).kills() + " " + s.of(s.a, id("minecraft:cow")).kills(), "0 5", "one mob");
        hit(s.mob(ZOMBIE), s.by().playerAttack(s.a.player), 1000);
        tracker.joined(s.a.player);
        equal(s.of(s.a, ZOMBIE).kills(), 1, "counts again from zero");
        tracker.reset(s.a.id(), null);
        tracker.joined(s.a.player);
        equal(s.of(s.a, ZOMBIE).kills() + " " + s.of(s.a, id("minecraft:cow")).kills(), "0 0", "everything");
        Bot away = s.b;
        away.player.getStats().setValue(away.player, Stats.ENTITY_KILLED.get(EntityType.COW), 9);
        tracker.joined(away.player);
        away.leave();
        tracker.reset(away.id(), null);
        tracker.joined(away.player);
        equal(s.of(away, id("minecraft:cow")).kills(), 0, "somebody who is not here");
    }

    private static void file(GameTestHelper helper) {
        var registries = helper.getLevel().registryAccess();
        with(helper, s -> {
            Mob boss = s.mob(BOSS);
            hit(boss, s.by().playerAttack(s.a.player), 15);
            hit(s.a.player, s.by().fall(), 1000);
            Progress now = Progress.of(s.level.getServer());
            CompoundTag saved = now.save(new CompoundTag(), registries);
            equal(saved.getInt("format"), 1, "format");
            Progress again = Progress.load(saved);
            equal(again.view(s.a.id(), BOSS), new MobProgress.View(0, 1, true, 0.25F), "after loading");
            equal(again.save(new CompoundTag(), registries), saved, "saved again");
            // A restart in the middle of the fight: who has hurt the boss is in the file
            Tracker tracker = new Tracker(s.level.getServer(), () -> TestList.codex(helper), again, (mob, player) -> {}, () -> 0);
            tracker.died(boss);
            equal(again.view(s.a.id(), BOSS).kills(), 1, "victory after a restart");
            // The world was not saved after that, the boss is back and dies again
            Progress crashed = Progress.load(again.save(new CompoundTag(), registries));
            Tracker afterCrash = new Tracker(s.level.getServer(), () -> TestList.codex(helper), crashed, (mob, player) -> {}, () -> 0);
            afterCrash.damaged(boss, s.by().playerAttack(s.a.player));
            afterCrash.died(boss);
            equal(crashed.view(s.a.id(), BOSS).kills(), 1, "not twice");

            CompoundTag broken = saved.copy();
            broken.getCompound("players").put("nobody", new CompoundTag());
            broken.getCompound("players").getCompound(s.a.id().toString()).getCompound("mobs").putString("Not An Id", "x");
            broken.getCompound("bosses").putString("x", "y");
            broken.putString("counted", "z");
            equal(Progress.load(broken).view(s.a.id(), BOSS).deaths(), 1, "broken entries only lose themselves");
            equal(Progress.load(new CompoundTag()).view(s.a.id(), BOSS), MobProgress.View.NONE, "an empty file");

            CompoundTag newer = saved.copy();
            newer.putInt("format", 99);
            newer.putString("something", "new");
            equal(Progress.load(newer).save(new CompoundTag(), registries), newer, "a file of a newer version stays as it is");
        });
        equal(Progress.load(new CompoundTag()).view(UUID.randomUUID(), BOSS), MobProgress.View.NONE, "a stranger");
    }
}
