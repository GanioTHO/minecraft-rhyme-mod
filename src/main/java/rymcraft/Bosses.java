package rymcraft;

import java.util.*;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.sounds.*;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import rymcraft.core.Judge;

/** Bossowie na rymy: wszyscy z okolicy nawijają po kolei. Dobra czwórka zabiera bossowi życie, słaba go leczy, a broń nie działa. */
final class Bosses {
    private static final Map<String, BlockTypes.Type> KINDS = new LinkedHashMap<>();
    static {
        add("warden", "Warden", "Warden", "warden ciem głęb słuch cisz sculk serce dark deep hear silent heart", "echo_shard");
        add("wither", "Wither", "Wither", "wither czaszk głow dusz czarn śmier gwiazd skull soul black death star", "wither_skeleton_skull");
        add("ender_dragon", "Smok Endu", "Ender Dragon", "smok end lec skrzyd kryszta jaj ogień dragon fly wing crystal egg fire", "dragon_head");
        add("elder_guardian", "Starszy strażnik", "Elder Guardian", "straż wod ocean mor ryb oko laser świąty guard water ocean sea fish eye temple", "prismarine_shard");
    }
    private static void add(String id, String pl, String en, String topic, String icon) { KINDS.put(id, BlockTypes.of(id, 3, pl, en, topic, icon, pl.toLowerCase())); }

    /** Kto ile zadał bossowi, w procentach jego życia. */
    private static class Fight { final Map<UUID, Double> dealt = new HashMap<>(); final Map<UUID, String> names = new HashMap<>(); int idle, last = -1; }

    private final Game g;
    private final Map<Battle, Fight> fights = new HashMap<>();
    Bosses(Game g) { this.g = g; }

    private static BlockTypes.Type kind(Entity e) {
        var id = BuiltInRegistries.ENTITY_TYPE.getKey(e.getType());
        return id.getNamespace().equals("minecraft") ? KINDS.get(id.getPath()) : null;
    }
    private static double reach(LivingEntity e) { return e.level().dimension() == Level.END ? 250 : 64; }

    boolean mayHurt(LivingEntity e, DamageSource s) {
        if (e instanceof ServerPlayer v) { // kto właśnie nawija, tego boss nie rusza; między czwórkami nie rusza nikogo
            for (Battle b : fights.keySet()) if (b.foe == s.getEntity() && b.has(v) && (b.phase != Battle.Phase.RAP || b.rappers.get(b.now().who) == v)) return false;
            return true;
        }
        if (!g.rules.bosses() || kind(e) == null || !(s.getEntity() instanceof Player p)) return true;
        if (p.isCreative()) return true;
        if (p instanceof ServerPlayer sp) sp.sendOverlayMessage(Component.literal(g.tr(sp, "Tego bossa ranią tylko rymy. [R]", "Only rhymes hurt this boss. [R]")).withStyle(ChatFormatting.RED));
        return false;
    }

    /** R w pobliżu bossa: zaczyna walkę całej ekipy albo dołącza do trwającej. */
    boolean press(ServerPlayer p) {
        if (!g.rules.bosses()) return false;
        LivingEntity boss = null;
        for (Entity e : ((ServerLevel) p.level()).getAllEntities())
            if (e instanceof LivingEntity l && kind(l) != null && l.isAlive() && l.distanceTo(p) < reach(l) && (boss == null || l.distanceTo(p) < boss.distanceTo(p))) boss = l;
        if (boss == null) return false;
        String[] no = g.notReady(p);
        if (no != null) { g.tell(p, no[0], no[1]); return true; }
        LivingEntity foe = boss;
        Battle b = g.battles.stream().filter(x -> x.foe == foe).findFirst().orElse(null);
        if (b != null) { b.rappers.add(p); g.tellAll(Game.name(p) + " dołącza do walki z bossem!", Game.name(p) + " joins the boss fight!"); return true; }
        BlockTypes.Type t = kind(foe);
        b = new Battle(g.nextNo(), t, Battle.Mode.BOSS, false, g.rules);
        b.foe = foe;
        b.need = g.rules.bossNeed;
        b.rappers.add(p);
        for (ServerPlayer o : g.online()) if (o != p && g.free(o) && o.level() == foe.level() && o.distanceTo(foe) < reach(foe)) b.rappers.add(o);
        fights.put(b, new Fight());
        Battle f = b;
        b.undo = () -> fights.remove(f);
        g.battles.add(b);
        g.tellAll("Walka na rymy: " + t.pl() + "! Nawijacie po kolei, od " + b.need + " punktów boss traci życie, poniżej się leczy.", "Rap battle: " + t.en() + "! Take turns. " + b.need + "+ points hurt the boss, less heals it.");
        g.begin(b);
        return true;
    }

    /** Następny żywy gracz w kolejce. false = teraz nie ma kto nawijać. */
    boolean turn(Battle b) {
        Fight f = fights.get(b);
        int n = b.rappers.size();
        for (int k = 1; k <= n; k++) {
            int i = Math.floorMod(f.last + k, n);
            ServerPlayer p = g.player(b.rappers.get(i).getUUID());
            if (p == null || !p.isAlive() || p.isSpectator() || p.level() != b.foe.level() || p.distanceTo(b.foe) > reach(b.foe) * 1.5) continue;
            f.last = i;
            f.idle = 0;
            g.add(b, i, 0);
            return true;
        }
        b.timer = 20;
        if (++f.idle > 30) finish(b, false); // pół minuty bez nikogo
        return false;
    }

    /** Sprawdza bossa i stosuje gotowe oceny. false = walki już nie ma. */
    boolean tick(Battle b) {
        if (b.foe instanceof Warden w) w.getBrain().setMemoryWithExpiry(MemoryModuleType.DIG_COOLDOWN, net.minecraft.util.Unit.INSTANCE, 1200); // bez tego zakopuje się w połowie walki
        if (!b.foe.isAlive() || b.foe.isRemoved()) { finish(b, b.foe.isDeadOrDying()); return false; }
        for (int i = 0; i < b.turns.size(); i++) {
            Battle.Turn t = b.turns.get(i);
            if (t.hit || !t.score.isDone()) continue;
            t.hit = true;
            if (hit(b, t, t.score.join())) return false;
        }
        return true;
    }

    private boolean hit(Battle b, Battle.Turn t, Judge.Score s) {
        ServerPlayer p = b.rappers.get(t.who);
        Fight f = fights.get(b);
        int total = Judge.strict(s.total(), g.rules.strict);
        double part = total >= b.need ? 0.05 + (total - b.need) * 0.0025 : -Math.min(0.08, (b.need - total) * 0.002);
        float max = b.foe.getMaxHealth(), hp = b.foe.getHealth();
        ServerLevel l = (ServerLevel) b.foe.level();
        PlayerData.Stats st = g.data(p).stats;
        if (total > 0) { st.verses++; st.sum += total; }
        if (total > st.best) { st.best = total; st.bestBlock = b.type.id(); st.bestLines = s.lines(); }
        f.names.put(p.getUUID(), Game.name(p));
        if (part > 0) f.dealt.merge(p.getUUID(), Math.min(part, hp / max) * 100, Double::sum);
        boolean dead = part > 0 && hp - part * max < 1;
        if (!dead) b.foe.setHealth((float) Math.min(max, hp - part * max));
        l.playSound(null, b.foe, part > 0 ? SoundEvents.WITHER_HURT : SoundEvents.PLAYER_LEVELUP, SoundSource.HOSTILE, 2, part > 0 ? 1.3f : 0.6f);
        for (ServerPlayer o : g.audience(b)) g.send(o, Msg.of("boss", "no", b.no, "name", b.type.name(g.ui(o)), "item", b.type.icon(), "hp", dead ? 0 : b.foe.getHealth() / max, "who", Game.name(p), "total", total, "delta", (int) Math.round(-part * 100), "line", s.lines().isEmpty() ? "" : s.lines().getLast()));
        if (!dead) return false;
        slay(b, p);
        return true;
    }

    private void slay(Battle b, ServerPlayer p) {
        ServerLevel l = (ServerLevel) b.foe.level();
        b.foe.setHealth(1);
        b.foe.setLastHurtByPlayer(p, 200);
        g.mobs.hurt(b.foe, l, l.damageSources().playerAttack(p), 1e6f);
        if (b.foe.isAlive() && kind(b.foe) != null && !(b.foe instanceof net.minecraft.world.entity.boss.enderdragon.EnderDragon)) b.foe.kill(l); // np. odporność tuż po przywołaniu
        finish(b, true);
    }

    void kill(Battle b, ServerPlayer p) { slay(b, p); }

    private void finish(Battle b, boolean won) {
        Fight f = fights.remove(b);
        List<ServerPlayer> a = g.audience(b);
        g.battles.remove(b);
        double all = f.dealt.values().stream().mapToDouble(x -> x).sum();
        List<Object> rows = new ArrayList<>();
        for (ServerPlayer p : b.rappers) {
            double d = f.dealt.getOrDefault(p.getUUID(), 0.0);
            int r = won && g.rules.ranks() ? 20 + (int) Math.round(all == 0 ? 0 : 20.0 * Math.min(3, b.rappers.size()) * d / all) : 0;
            PlayerData.Stats st = g.data(p).stats;
            if (won) { st.bosses++; st.respect += r; }
            rows.add(Map.of("name", Game.name(p), "uuid", p.getUUID().toString(), "part", (int) Math.round(d), "respect", r));
        }
        for (ServerPlayer o : a) g.send(o, Msg.of("bossend", "won", won, "name", b.type.name(g.ui(o)), "item", b.type.icon(), "rows", rows));
        g.tellAll(won ? b.type.pl() + " pokonany rymami!" : b.type.pl() + ": walka przerwana.", won ? b.type.en() + " was beaten with rhymes!" : b.type.en() + ": the fight is off.");
        if (won) g.run.event("boss:" + b.type.id(), b.rappers.stream().map(Game::name).reduce((x, y) -> x + ", " + y).orElse(""));
        g.syncAll();
        g.save();
    }

    /** Test: boss od razu staje do walki. */
    void summon(ServerPlayer p, String id) { Mobs.spawn(p, KINDS.containsKey(id) ? id : "elder_guardian", 10); press(p); }
}
