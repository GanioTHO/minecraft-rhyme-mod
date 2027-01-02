package rymcraft;

import java.util.*;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.sounds.*;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.*;
import net.minecraft.world.BossEvent;
import rymcraft.core.Judge;

/** Bossowie na rymy. Wyzwanie przenosi ekipę na arenę, gdzie stoi kopia bossa, a prawdziwy czeka zamrożony u siebie. Gracze nawijają po kolei i unikają ataków, dobra czwórka zabiera bossowi życie, słaba go leczy, a boss odpowiada rymem. */
final class Bosses {
    private static final Map<String, BlockTypes.Type> KINDS = new LinkedHashMap<>();
    static {
        add("warden", "Warden", "Warden", "warden ciem głęb słuch cisz sculk serce dark deep hear silent heart", "echo_shard");
        add("wither", "Wither", "Wither", "wither czaszk głow dusz czarn śmier gwiazd skull soul black death star", "wither_skeleton_skull");
        add("ender_dragon", "Smok Endu", "Ender Dragon", "smok end lec skrzyd kryszta jaj ogień dragon fly wing crystal egg fire", "dragon_head");
        add("elder_guardian", "Starszy strażnik", "Elder Guardian", "straż wod ocean mor ryb oko laser świąty guard water ocean sea fish eye temple", "prismarine_shard");
    }
    private static void add(String id, String pl, String en, String topic, String icon) { KINDS.put(id, BlockTypes.of(id, 3, pl, en, topic, icon, pl.toLowerCase())); }

    private static final String ACTOR = "rymcraft_actor", HOLD = "rymcraft_boss";
    private static final int WAIT = 15 * 20, AFTER = 120, CALM = 30 * 20; // ile czekamy na ocenę czwórki i ile trwa koniec walki na arenie; CALM: jak długo boss stoi po wygranej

    private class Fight {
        final Map<UUID, Double> dealt = new HashMap<>(); // kto ile zadał, w procentach życia bossa
        final Map<UUID, String> names = new HashMap<>();
        final Arena arena;
        final ServerBossEvent bar;
        final Mob boss, actor; // prawdziwy i jego kopia na arenie
        final float max;
        final boolean forced;  // kawałek świata z bossem był trzymany już wcześniej
        float hp;              // życie liczymy sami, bo smok i wither same się leczą
        int idle, wait, last = -1, clock, beat = -1;
        String mood = "start";
        boolean over;

        Fight(Mob boss, String id) {
            this.boss = boss;
            int s = 0;
            while (used(s)) s++;
            arena = new Arena(g, id, s);
            hp = max = boss.getMaxHealth();
            bar = new ServerBossEvent(UUID.randomUUID(), boss.getDisplayName(), BossEvent.BossBarColor.RED, BossEvent.BossBarOverlay.NOTCHED_10);
            ServerLevel l = (ServerLevel) boss.level();
            ChunkPos c = boss.chunkPosition();
            forced = !l.setChunkForced(c.x(), c.z(), true);
            boss.addTag(HOLD);
            boss.setNoAi(true);
            boss.setPersistenceRequired();
            boss.setTarget(null);
            actor = (Mob) boss.getType().create(arena.level, EntitySpawnReason.COMMAND);
            actor.addTag(ACTOR);
            actor.setNoAi(true);
            actor.setNoGravity(true);
            actor.setPersistenceRequired();
            if (actor instanceof rymcraft.mixin.WitherAccess w) w.rymcraft$bar().setVisible(false); // swój pasek mamy jeden
            place();
            arena.hold(true);
            arena.level.addFreshEntity(actor);
        }
        void place() {
            double y = arena.mid.y + (actor instanceof EnderDragon ? 1.5 : actor.getType() == EntityTypes.ELDER_GUARDIAN ? 1.2 : 0), z = arena.mid.z - (actor instanceof EnderDragon ? 6 : 0);
            if (actor.distanceToSqr(arena.mid.x, y, z) > 0.01) actor.snapTo(arena.mid.x, y, z, actor.getYRot(), 0);
            actor.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
        }
        void release() {
            boss.removeTag(HOLD);
            boss.setNoAi(false);
        }
        void unload() { arena.hold(false); ChunkPos c = boss.chunkPosition(); if (!forced) ((ServerLevel) boss.level()).setChunkForced(c.x(), c.z(), false); }
    }
    private final List<Fight> all = new ArrayList<>(); // także te, po których gracze jeszcze stoją na arenie
    private boolean used(int slot) { return all.stream().anyMatch(f -> f.arena.slot == slot); }

    private final Game g;
    private final Map<Battle, Fight> fights = new HashMap<>();
    Bosses(Game g) { this.g = g; }

    private static BlockTypes.Type kind(Entity e) {
        if (e.entityTags().contains(ACTOR)) return null;
        var id = BuiltInRegistries.ENTITY_TYPE.getKey(e.getType());
        return id.getNamespace().equals("minecraft") ? KINDS.get(id.getPath()) : null;
    }
    private static double reach(LivingEntity e) { return e.level().dimension() == Level.END ? 250 : 64; }

    /** Po awarii serwera: kopia znika, a prawdziwy boss znów się rusza. */
    void loaded(Entity e) {
        if (!e.entityTags().contains(ACTOR) && !e.entityTags().contains(HOLD)) return;
        g.after(1, () -> {
            if (all.stream().anyMatch(f -> f.actor == e || f.boss == e)) return;
            if (e.entityTags().contains(ACTOR)) e.discard();
            else if (e instanceof Mob m) { m.removeTag(HOLD); m.setNoAi(false); }
        });
    }

    boolean mayHurt(LivingEntity e, DamageSource s) {
        if (e instanceof ServerPlayer) return !Arena.in(e.level()) || Arena.mayHurt(); // na arenie ranią tylko ataki, których można uniknąć
        if (e.entityTags().contains(ACTOR) || e.entityTags().contains(HOLD)) return false;
        if (!g.rules.bosses() || kind(e) == null || !(s.getEntity() instanceof Player p)) return true;
        if (p.isCreative()) return true;
        if (p instanceof ServerPlayer sp) sp.sendOverlayMessage(Component.literal(g.tr(sp, "Tego bossa ranią tylko rymy. [R]", "Only rhymes hurt this boss. [R]")).withStyle(ChatFormatting.RED));
        return false;
    }

    /** Na arenie się nie ginie: kto stracił całe życie, odpada i patrzy z balkonu. */
    boolean mayDie(ServerPlayer p) {
        if (!Arena.in(p.level())) return true;
        p.setHealth(1);
        Battle b = g.of(p);
        Fight f = b == null ? null : fights.get(b);
        if (f == null) { g.after(1, () -> Arena.home(g, p)); return false; }
        f.arena.knock(p);
        g.tellBattle(Game.ids(b), Game.name(p) + " odpada z walki z bossem!", Game.name(p) + " is out of the boss fight!");
        return false;
    }

    /** R w pobliżu bossa: przenosi całą ekipę na arenę albo dołącza do trwającej walki. */
    boolean press(ServerPlayer p) {
        if (!g.rules.bosses() || Arena.in(p.level())) return false;
        Mob boss = null;
        for (Entity e : ((ServerLevel) p.level()).getAllEntities())
            if (e instanceof Mob l && kind(l) != null && l.isAlive() && l.distanceTo(p) < reach(l) && (boss == null || l.distanceTo(p) < boss.distanceTo(p))) boss = l;
        if (boss == null) return false;
        String[] no = g.notReady(p);
        if (no != null) { g.tell(p, no[0], no[1]); return true; }
        Mob foe = boss;
        Battle b = g.battles.stream().filter(x -> x.foe == foe).findFirst().orElse(null);
        if (b != null) {
            b.rappers.add(p);
            fights.get(b).arena.enter(p, b.rappers.size() - 1);
            g.tellBattle(Game.ids(b), Game.name(p) + " dołącza do walki z bossem!", Game.name(p) + " joins the boss fight!");
            return true;
        }
        if (all.stream().anyMatch(x -> x.boss == foe)) return true; // poprzednia walka właśnie się kończy
        if (g.server.getLevel(Arena.DIM) == null) { g.tell(p, "Arena pojawi się po ponownym uruchomieniu świata.", "The arena appears after you reopen the world."); return true; }
        BlockTypes.Type t = kind(foe);
        b = new Battle(g.nextNo(), t, Battle.Mode.BOSS, false, g.rules);
        b.foe = foe;
        b.need = g.rules.bossNeed;
        b.rappers.add(p);
        for (ServerPlayer o : g.online()) if (o != p && g.free(o) && o.level() == foe.level() && o.distanceTo(foe) < reach(foe)) b.rappers.add(o);
        Fight f = new Fight(foe, t.id());
        all.add(f);
        fights.put(b, f);
        Battle it = b;
        b.undo = () -> { fights.remove(it); close(it, f, false, null, true); };
        g.battles.add(b);
        g.tellBattle(Game.ids(b), "Walka na rymy: " + t.pl() + "! Nawijacie po kolei, od " + b.need + " punktów boss traci życie, poniżej się leczy. Uciekajcie z oznaczonych miejsc, falę się przeskakuje.", "Rap battle: " + t.en() + "! Take turns, " + b.need + "+ points hurt the boss, less heals it. Leave the marked spots and jump over the wave.");
        for (int i = 0; i < b.rappers.size(); i++) f.arena.enter(b.rappers.get(i), i);
        g.begin(b);
        return true;
    }

    /** Następny gracz w kolejce, który jeszcze stoi na arenie. false = teraz nie ma kto nawijać. */
    boolean turn(Battle b) {
        Fight f = fights.get(b);
        int n = b.rappers.size();
        for (int k = 1; k <= n; k++) {
            int i = Math.floorMod(f.last + k, n);
            if (!f.arena.fighting(g.player(b.rappers.get(i).getUUID()))) continue;
            f.last = i;
            f.idle = f.wait = f.clock = 0;
            f.beat = -1;
            g.add(b, i, 0);
            return true;
        }
        b.timer = 20;
        if (++f.idle > 30) finish(b, false, null); // pół minuty bez nikogo
        return false;
    }

    /** Boss nawija: na start, a potem po każdej czwórce, zależnie od tego, czy oberwał. */
    void speak(Battle b) {
        Fight f = fights.get(b);
        int n = f.actor.getRandom().nextInt(100);
        b.phase = Battle.Phase.TALK;
        b.timer = (int) (3 * 240.0 / b.bpm * 20) + 10;
        f.clock = 0;
        f.beat = -1;
        for (ServerPlayer o : g.audience(b)) g.send(o, Msg.of("mobrap", "no", b.no, "name", b.type.name(g.ui(o)), "item", b.type.icon(), "lines", Texts.boss(b.type.id(), g.ui(o), f.mood, n), "bpm", b.bpm, "beat", b.beat, "seed", b.seed, "seconds", b.timer / 20.0));
    }
    /** Po odzywce na start jest czas na myślenie, potem już tylko walka. */
    boolean opening(Battle b) { return fights.get(b).last < 0; }

    /** Koniec czwórki: czekamy na ocenę, pokazujemy cios, potem odpowiada boss. */
    void gap(Battle b) {
        Fight f = fights.get(b);
        if (!b.turns.getLast().hit && f.wait++ < WAIT) { b.timer = 1; return; }
        speak(b);
    }

    private SoundEvent voice(Battle b) { return switch (b.type.id()) { case "warden" -> SoundEvents.WARDEN_ROAR; case "wither" -> SoundEvents.WITHER_AMBIENT; case "elder_guardian" -> SoundEvents.ELDER_GUARDIAN_AMBIENT_LAND; default -> SoundEvents.ENDER_DRAGON_GROWL; }; }

    /** Pilnuje areny i stosuje gotowe oceny. false = walki już nie ma. */
    boolean tick(Battle b) {
        Fight f = fights.get(b);
        if (!f.boss.isAlive() || f.boss.isRemoved() || f.actor.isRemoved()) { finish(b, false, null); return false; }
        f.place();
        List<ServerPlayer> on = new ArrayList<>();
        for (int i = 0; i < b.rappers.size(); i++) {
            ServerPlayer p = g.player(b.rappers.get(i).getUUID());
            if (p == null) continue;
            f.arena.fence(p, i);
            if (p.level() == f.arena.level) f.bar.addPlayer(p); else f.bar.removePlayer(p);
            if (f.arena.fighting(p)) on.add(p);
        }
        if (on.isEmpty() && b.phase != Battle.Phase.VS && b.rappers.stream().anyMatch(p -> f.arena.out.contains(p.getUUID()))) { finish(b, false, null); return false; } // wszyscy odpadli
        ServerPlayer look = b.phase == Battle.Phase.RAP && on.contains(b.rappers.get(b.now().who)) ? b.rappers.get(b.now().who) : on.isEmpty() ? null : on.getFirst();
        if (look != null) {
            f.actor.lookAt(EntityAnchorArgument.Anchor.EYES, look.getEyePosition());
            if (f.actor instanceof EnderDragon) f.actor.setYRot(f.actor.getYRot() + 180); // smok ma model tyłem do przodu
            f.actor.setYBodyRot(f.actor.getYRot());
            f.actor.setYHeadRot(f.actor.getYRot());
        }
        boolean rap = b.phase == Battle.Phase.RAP, talk = b.phase == Battle.Phase.TALK && !opening(b);
        if (b.phase == Battle.Phase.RAP || b.phase == Battle.Phase.TALK) { // ataki i głos bossa idą w rytm bitu
            double beat = 1200.0 / b.bpm;
            int k = (int) (++f.clock / beat);
            if (k != f.beat) {
                f.beat = k;
                if (b.phase == Battle.Phase.TALK && k >= 4 && k % 2 == 0) f.arena.level.playSound(null, f.actor, voice(b), SoundSource.HOSTILE, 0.7f, 0.8f + 0.1f * (k / 2 % 3));
                if (rap && k >= 4 && k % 8 == 4 || talk && k % 4 == 0 && k < 11) f.arena.attack(on, (int) (beat * (rap ? 3 : 2.5)), talk);
            }
        }
        f.arena.tick(on);
        for (int i = 0; i < b.turns.size(); i++) {
            Battle.Turn t = b.turns.get(i);
            if (t.hit || !t.score.isDone()) continue;
            t.hit = true;
            if (hit(b, f, t, t.score.join())) return false;
        }
        return true;
    }

    private boolean hit(Battle b, Fight f, Battle.Turn t, Judge.Score s) {
        ServerPlayer p = b.rappers.get(t.who);
        int total = Judge.strict(s.total(), g.rules.strict);
        double part = total >= b.need ? 0.05 + (total - b.need) * 0.0025 : -Math.min(0.08, (b.need - total) * 0.002);
        float was = f.hp;
        f.hp = (float) Math.clamp(was - part * f.max, 0, f.max);
        if (f.hp < f.max * 0.005f) f.hp = 0;
        double real = (f.hp - was) / f.max; // tyle naprawdę ubyło albo przybyło
        PlayerData.Stats st = g.data(p).stats;
        if (total > 0) { st.verses++; st.sum += total; }
        if (total > st.best) { st.best = total; st.bestBlock = b.type.id(); st.bestLines = s.lines(); }
        f.names.put(p.getUUID(), Game.name(p));
        if (real < 0) f.dealt.merge(p.getUUID(), -real * 100, Double::sum);
        f.mood = part > 0 ? "hit" : "weak";
        f.bar.setProgress(f.hp / f.max);
        f.arena.level.playSound(null, f.actor, part > 0 ? SoundEvents.WITHER_HURT : SoundEvents.PLAYER_LEVELUP, SoundSource.HOSTILE, 2, part > 0 ? 1.3f : 0.6f);
        if (part > 0) f.arena.burst(f.actor, false);
        for (ServerPlayer o : g.audience(b)) g.send(o, Msg.of("boss", "no", b.no, "name", b.type.name(g.ui(o)), "item", b.type.icon(), "hp", f.hp / f.max, "was", was / f.max, "who", Game.name(p), "total", total, "need", b.need, "line", s.lines().isEmpty() ? "" : s.lines().getLast()));
        if (f.hp <= 0) { finish(b, true, p); return true; }
        if (b.phase == Battle.Phase.GAP) b.timer = 70; // chwila na obejrzenie ciosu
        return false;
    }

    /** Prawdziwy boss ginie od gracza, więc zostawia zwykły łup, doświadczenie i otwiera to, co zwykle. */
    private void slay(Mob m, ServerPlayer p) {
        if (!m.isAlive() || m.isRemoved()) return;
        ServerLevel l = (ServerLevel) m.level();
        m.setHealth(1);
        if (p != null) m.setLastHurtByPlayer(p, 200);
        g.mobs.hurt(m, l, p == null ? l.damageSources().generic() : l.damageSources().playerAttack(p), 1e6f);
        if (m.isAlive() && !(m instanceof EnderDragon)) m.kill(l); // np. odporność tuż po przywołaniu
    }

    void kill(Battle b, ServerPlayer p) { Fight f = fights.get(b); f.dealt.merge(p.getUUID(), f.hp / f.max * 100.0, Double::sum); f.hp = 0; finish(b, true, p); }

    private void finish(Battle b, boolean won, ServerPlayer last) {
        Fight f = fights.remove(b);
        List<ServerPlayer> a = g.audience(b);
        g.battles.remove(b);
        g.bossOutcome(b, won, f.dealt);
        double all = f.dealt.values().stream().mapToDouble(x -> x).sum();
        boolean first = won && g.first("boss:" + b.type.id()).isEmpty(); // pierwsza ekipa, która go pokonała
        List<Object> rows = new ArrayList<>();
        for (ServerPlayer p : b.rappers) {
            double d = f.dealt.getOrDefault(p.getUUID(), 0.0);
            PlayerData me = g.data(p);
            int base = Math.max(20, 50 - 10 * me.slain.getOrDefault(b.type.id(), 0)); // za tego samego bossa coraz mniej, ale nie mniej niż 20
            int r = won && g.rules.ranks() ? base + (int) Math.round(all == 0 ? 0 : 20.0 * Math.min(3, b.rappers.size()) * d / all) : 0;
            if (first) { r *= g.rules.firstBonus; me.firsts.add("boss:" + b.type.id()); }
            if (won) { me.stats.bosses++; me.stats.respect += r; me.slain.merge(b.type.id(), 1, Integer::sum); }
            rows.add(Map.of("name", Game.name(p), "uuid", p.getUUID().toString(), "part", (int) Math.round(d), "respect", r));
        }
        for (ServerPlayer o : a) g.send(o, Msg.of("bossend", "no", b.no, "won", won, "hp", f.hp / f.max, "name", b.type.name(g.ui(o)), "item", b.type.icon(), "rows", rows));
        g.tellBattle(Game.ids(b), won ? b.type.pl() + " pokonany rymami!" + (first ? " Pierwszy raz na serwerze, Respect x" + g.rules.firstBonus + "." : "") : b.type.pl() + " wygrywa tym razem. Zostało mu " + Math.round(f.hp / f.max * 100) + "% życia.", won ? b.type.en() + " was beaten with rhymes!" + (first ? " First time on the server, Respect x" + g.rules.firstBonus + "." : "") : b.type.en() + " wins this time with " + Math.round(f.hp / f.max * 100) + "% health left.");
        if (won) g.run.event("boss:" + b.type.id(), b.rappers.stream().map(Game::name).reduce((x, y) -> x + ", " + y).orElse(""));
        f.arena.level.playSound(null, f.actor, won ? SoundEvents.ENDER_DRAGON_DEATH : voice(b), SoundSource.HOSTILE, 1.5f, won ? 1.4f : 0.7f);
        if (won) { f.arena.burst(f.actor, true); f.actor.discard(); }
        close(b, f, won, last, false);
        g.syncAll();
        g.save();
    }

    /** Oddaje graczy i prawdziwego bossa do świata. now = od razu, np. gdy serwer się wyłącza. */
    private void close(Battle b, Fight f, boolean won, ServerPlayer last, boolean now) {
        f.arena.calm();
        f.bar.removeAllPlayers();
        List<UUID> who = Game.ids(b);
        UUID by = last == null ? null : last.getUUID();
        Runnable back = () -> {
            for (UUID u : who) { ServerPlayer p = g.player(u); if (p != null) Arena.home(g, p); }
            f.actor.discard();
            f.unload();
            all.remove(f);
            if (won || now) f.release();
            else g.after(CALM, () -> { if (all.stream().noneMatch(x -> x.boss == f.boss)) f.release(); }); // po przegranej jest czas uciec albo spróbować jeszcze raz
            if (won) slay(f.boss, by == null ? null : g.player(by));
        };
        if (now) back.run(); else g.after(AFTER, back);
    }

    /** Test: boss od razu staje do walki. */
    void summon(ServerPlayer p, String id) { Mobs.spawn(p, KINDS.containsKey(id) ? id : "elder_guardian", 10); press(p); }
}
