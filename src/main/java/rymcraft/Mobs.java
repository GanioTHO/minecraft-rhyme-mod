package rymcraft;

import java.util.*;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.*;
import net.minecraft.sounds.*;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ResolvableProfile;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** Moby, które czasem zamiast atakować wyzywają na rymy, i rozbrojony creeper do noszenia i rzucania. */
final class Mobs {
    private static final int BREAK = 4 * 60 * 20; // przerwa po wyzwaniu, żeby nie dało się farmić
    private static final String HOLD = "rymcraft_hold";

    /** Rodzaj moba z tekstami. Wersy rozdziela "/". */
    private record Kind(BlockTypes.Type type, SoundEvent sound, List<String> ids, String[] pl, String[] en) {}

    private static final List<Kind> KINDS = List.of(
        new Kind(BlockTypes.of("zombie", 0, "Zombie", "Zombie", "zomb trup mózg gnij noc potwor potwór brain dead rot night flesh", "zombie_head", "zomb"), SoundEvents.ZOMBIE_AMBIENT, List.of("zombie", "husk", "drowned", "zombie_villager"), new String[]{
            "Mózgu szukałem u ciebie w głowie,/wracam głodny, nic więcej nie powiem.", "Gnije mi ręka, odpada mi noga,/a i tak przy mnie twoja zwrotka uboga.", "Uuuugh. Tyle. I tak lepsze od twojego."}, new String[]{
            "I looked for a brain inside of your head,/I'm going home hungry, enough has been said.", "My arm is all rotten, I'm missing a knee,/and still you can't put out a verse against me.", "Uuuugh. That's all. Still better than yours."}),
        new Kind(BlockTypes.of("skeleton", 0, "Szkielet", "Skeleton", "szkiel kości kość łuk strzał bone bow arrow skull", "skeleton_skull", "szkiel skelet"), SoundEvents.SKELETON_AMBIENT, List.of("skeleton", "stray", "bogged", "parched"), new String[]{
            "Jestem na diecie, same kości i łuk,/a twoje wersy to zwykły stuk-puk.", "Nie mam żołądka, a niedobrze mi,/jak słyszę, co nawijasz od kilku dni.", "Ja strzelam w punkt, ty strzelasz gafy,/weź te rymy i schowaj do szafy."}, new String[]{
            "I'm on a diet of bones and a bow,/your lines are so heavy, your delivery slow.", "I don't have a stomach, yet I feel sick,/your bars are so weak that they don't even click.", "I hit the target, you miss every line,/go hide in the closet, this cave here is mine."}),
        new Kind(BlockTypes.of("creeper", 1, "Creeper", "Creeper", "creep krip kryp wybuch bum syk zielon lont bomb boom hiss green fuse blow", "creeper_head", "creeper kriper kryper krip"), SoundEvents.CREEPER_PRIMED, List.of("creeper"), new String[]{
            "Ssss... sssłabe to było.", "Ssss... ssserio? To był rym?", "Ssss... ssskończ, bo wybuchnę.", "Ssss... sssiadaj, pała.", "Ssss... sssam się rozbroję, byle nie słuchać.", "Ssss... sssuper chata. Byłaby szkoda."}, new String[]{
            "Ssss... ssso that was weak.", "Ssss... ssseriously? That was a rhyme?", "Ssss... ssstop or I'll blow.", "Ssss... sssit down, you failed.", "Ssss... sssomeone defuse me, I can't listen to this.", "Ssss... sssuper house. Would be a shame."}),
        new Kind(BlockTypes.of("enderman", 1, "Enderman", "Enderman", "ender oczy oko telep ciem czarn blok perł eye stare black teleport pearl", "ender_pearl", "ender"), SoundEvents.ENDERMAN_AMBIENT, List.of("enderman"), new String[]{
            "Nie patrz mi w oczy, bo wpadnę w szał,/ukradłem ci blok, żebyś mniej do rymu miał.", "Teleportuję się, gdy robi się nudno,/przy twojej zwrotce ustać mi trudno.", "Wody nie znoszę, a ty ją lejesz,/cztery wersy i sam się z nich śmiejesz."}, new String[]{
            "Don't look in my eyes or I'm losing my mind,/I stole you a block, now there's less to be rhymed.", "I teleport off when it's boring around,/your verse makes me wanna go deep underground.", "I can't stand the water, your flow is a flood,/four bars and your rhymes are all stuck in the mud."}));

    private final Game g;
    private final Map<UUID, Long> next = new HashMap<>();       // kiedy gracz może dostać kolejne wyzwanie
    private final Map<Creeper, ServerPlayer> thrown = new HashMap<>();
    private boolean allow;                                      // nasze własne obrażenia przechodzą
    Mobs(Game g) { this.g = g; }

    private static Kind kind(Entity e) {
        Identifier id = BuiltInRegistries.ENTITY_TYPE.getKey(e.getType());
        return id.getNamespace().equals("minecraft") ? KINDS.stream().filter(k -> k.ids.contains(id.getPath())).findFirst().orElse(null) : null;
    }
    private Battle of(Entity e) { return g.battles.stream().filter(b -> b.foe == e).findFirst().orElse(null); }

    /** Mob właśnie wziął gracza na cel. */
    void aggro(Mob m, ServerPlayer p) {
        if (!g.rules.mobs() || kind(m) == null || thrown.containsKey(m) || of(m) != null || p.isCreative() || g.now() < next.getOrDefault(p.getUUID(), 0L) || !g.free(p)) return;
        if (m.getRandom().nextInt(100) < g.rules.mobChance) g.after(1, () -> { if (m.isAlive() && g.free(p)) challenge(m, p); });
    }

    private void challenge(Mob m, ServerPlayer p) {
        Kind k = kind(m);
        next.put(p.getUUID(), g.now() + BREAK);
        g.tellBattle(List.of(p.getUUID()), k.type.pl() + " wyzywa na rymy: " + Game.name(p) + "!", k.type.en() + " challenges " + Game.name(p) + " to a rap battle!");
        m.addTag(HOLD);
        m.setNoAi(true);
        m.setPersistenceRequired();
        UUID u = p.getUUID();
        g.solo(p, k.type, Battle.Mode.MOB, g.rules.mobNeed, b -> {
            b.foe = m;
            b.end = o -> end(m, g.player(u), o.result >= 0);
            b.undo = () -> release(m);
        });
    }

    static void release(Mob m) { m.removeTag(HOLD); m.setNoAi(false); }
    /** Po restarcie serwera mob z przerwanej bitwy ma znów się ruszać. */
    void loaded(Entity e) { if (e instanceof Mob m && m.entityTags().contains(HOLD) && of(m) == null) release(m); }

    /** Trzyma moba przed graczem. false = bitwy już nie ma. */
    boolean hold(Battle b) {
        ServerPlayer p = b.rappers.getFirst();
        if (!b.foe.isAlive() || b.foe.isRemoved() || !p.isAlive() || p.level() != b.foe.level() || p.distanceTo(b.foe) > 48) {
            g.cancel(b);
            g.tell(p, "Bitwa z mobem przerwana.", "The mob battle is off.");
            return false;
        }
        b.foe.clearFire();
        b.foe.lookAt(EntityAnchorArgument.Anchor.EYES, p.getEyePosition());
        b.foe.setYBodyRot(b.foe.getYRot());
        return true;
    }

    /** Mob nawija pierwszy: jeden tekst z puli, wers na takt. */
    void speak(Battle b) {
        Kind k = kind(b.foe);
        int n = b.foe.getRandom().nextInt(k.pl.length), lines = k.pl[n].split("/").length;
        b.phase = Battle.Phase.TALK;
        b.timer = (int) ((lines + 1) * 240.0 / b.bpm * 20) + 10;
        for (ServerPlayer o : g.audience(b)) g.send(o, Msg.of("mobrap", "no", b.no, "name", k.type.name(g.ui(o)), "item", k.type.icon(), "lines", (g.ui(o).equals("en") ? k.en : k.pl)[n].split("/"), "bpm", b.bpm, "beat", b.beat, "seed", b.seed, "seconds", b.timer / 20.0));
    }

    /** Odgłosy moba w rytm bitu. */
    void talk(Battle b) {
        double beat = 1200.0 / b.bpm, t = b.timer / beat;
        if ((int) t != (int) ((b.timer + 1) / beat) && b.timer > beat * 3)
            b.foe.level().playSound(null, b.foe, kind(b.foe).sound, SoundSource.HOSTILE, 1, 0.8f + 0.15f * ((int) t % 4));
    }

    private void end(Mob m, ServerPlayer p, boolean won) {
        release(m);
        if (!m.isAlive() || p == null) return;
        if (!won) { m.setTarget(p); return; }
        ServerLevel l = (ServerLevel) m.level();
        DamageSource src = l.damageSources().playerAttack(p);
        m.setLastHurtByPlayer(p, 100);
        m.getLootTable().ifPresent(t -> { for (int i = 0; i < 4; i++) m.dropFromLootTable(l, src, true, t, s -> m.spawnAtLocation(l, s)); }); // piąty drop leci z samej śmierci
        m.spawnAtLocation(l, head(m, g.ui(p)));
        if (g.rules.notes() && l.getRandom().nextInt(3) == 0) m.spawnAtLocation(l, Items.note(g.ui(p)));
        hurt(m, l, src, m.getMaxHealth() * 20 + 1000);
    }

    private ItemStack head(Mob m, String lang) {
        return switch (kind(m).type.id()) {
            case "zombie" -> new ItemStack(net.minecraft.world.item.Items.ZOMBIE_HEAD);
            case "skeleton" -> new ItemStack(net.minecraft.world.item.Items.SKELETON_SKULL);
            case "creeper" -> g.rules.creeper() ? Items.creeper(lang) : new ItemStack(net.minecraft.world.item.Items.CREEPER_HEAD);
            default -> {
                ItemStack s = new ItemStack(net.minecraft.world.item.Items.PLAYER_HEAD);
                s.set(DataComponents.PROFILE, ResolvableProfile.createUnresolved("MHF_Enderman"));
                yield s;
            }
        };
    }

    void hurt(LivingEntity e, ServerLevel l, DamageSource s, float v) {
        allow = true;
        try { e.setInvulnerableTime(0); e.hurtServer(l, s, v); } finally { allow = false; }
    }

    /** Moba w trakcie bitwy i bossa nie ruszy żadna broń, tylko rymy. */
    boolean mayHurt(LivingEntity e, DamageSource s) {
        if (allow) return true;
        Battle b = of(e);
        if (b != null && b.mode == Battle.Mode.MOB) return false;
        return g.bosses.mayHurt(e, s);
    }

    // ---- rozbrojony creeper ----

    /** Rzut: leci prawdziwy creeper z podpalonym lontem i wybucha przy trafieniu. */
    boolean throwIt(ServerPlayer p, ItemStack s) {
        if (!Items.kind(s).equals(Items.CREEPER) || !g.rules.creeper()) return false;
        ServerLevel l = (ServerLevel) p.level();
        Creeper c = EntityTypes.CREEPER.create(l, EntitySpawnReason.TRIGGERED);
        if (c == null) return false;
        if (!p.isCreative()) s.shrink(1);
        Vec3 look = p.getLookAngle(), at = p.getEyePosition().add(look.scale(0.9));
        c.snapTo(at.x, at.y - 0.6, at.z, p.getYRot(), 0);
        c.setDeltaMovement(look.scale(1.7).add(0, 0.2, 0));
        c.ignite();
        thrown.put(c, p);
        l.addFreshEntity(c);
        l.playSound(null, p, SoundEvents.CREEPER_PRIMED, SoundSource.PLAYERS, 1, 1.2f);
        return true;
    }
    boolean throwWorn(ServerPlayer p) { return throwIt(p, p.getItemBySlot(EquipmentSlot.HEAD)); }

    void tick() {
        for (Creeper c : List.copyOf(thrown.keySet())) {
            ServerPlayer by = thrown.get(c);
            if (c.isRemoved() || !c.isAlive()) { thrown.remove(c); continue; }
            boolean hit = c.onGround() || c.horizontalCollision || c.tickCount > 2 && !c.level().getEntitiesOfClass(LivingEntity.class, c.getBoundingBox().inflate(0.4), e -> e != c && e != by && e.isAlive()).isEmpty();
            if (!hit) continue;
            thrown.remove(c);
            c.level().explode(c, c.getX(), c.getY() + 0.5, c.getZ(), 3, Level.ExplosionInteraction.MOB);
            c.discard();
        }
    }

    /** Zakładka Testy: mob przed graczem, który od razu wyzywa. */
    void summon(ServerPlayer p, String id) {
        Kind k = KINDS.stream().filter(x -> x.type.id().equals(id)).findFirst().orElse(KINDS.getFirst());
        if (!g.free(p)) { g.tell(p, "Gracz jest zajęty albo jego model głosu się ładuje.", "The player is busy or their voice model is loading."); return; }
        if (spawn(p, k.ids.getFirst(), 5) instanceof Mob m) challenge(m, p);
    }

    static Entity spawn(ServerPlayer p, String id, double dist) {
        ServerLevel l = (ServerLevel) p.level();
        Entity e = BuiltInRegistries.ENTITY_TYPE.getValue(Identifier.withDefaultNamespace(id)).create(l, EntitySpawnReason.COMMAND);
        Vec3 v = Vec3.directionFromRotation(0, p.getYRot()).scale(dist).add(p.position());
        e.snapTo(v.x, v.y, v.z, p.getYRot() + 180, 0);
        l.addFreshEntity(e);
        return e;
    }
}
