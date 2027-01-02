package rymcraft;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.*;
import net.minecraft.server.level.*;
import net.minecraft.sounds.*;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.effect.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.phys.Vec3;

/** Arena bossa: okrągła scena w osobnym, pustym wymiarze. Nie da się na niej budować ani bić, ranią tylko ataki do uniknięcia. */
final class Arena {
    static final ResourceKey<Level> DIM = ResourceKey.create(Registries.DIMENSION, Identifier.fromNamespaceAndPath("rymcraft", "arena"));
    static final int R = 18, Y = 64;

    /** Skąd gracz przyszedł i w jakim stanie, żeby po walce oddać go dokładnie tam. */
    static class Home { String dim; double x, y, z; float yaw, pitch, health, sat; int food; }

    /** Wygląd areny jednego bossa. */
    private record Theme(Block a, Block b, Block edge, Block pillar, Block light, int color, ParticleOptions dust, SoundEvent boom) {}
    private static Theme theme(String boss) {
        return switch (boss) {
            case "warden" -> new Theme(Blocks.DEEPSLATE_TILES, Blocks.SCULK, Blocks.DEEPSLATE_BRICKS, Blocks.DEEPSLATE_BRICKS, Blocks.SEA_LANTERN, 0x29DFEB, ParticleTypes.SCULK_SOUL, SoundEvents.WARDEN_SONIC_BOOM);
            case "wither" -> new Theme(Blocks.POLISHED_BLACKSTONE_BRICKS, Blocks.SOUL_SOIL, Blocks.CHISELED_POLISHED_BLACKSTONE, Blocks.CRYING_OBSIDIAN, Blocks.SHROOMLIGHT, 0xFF5A36, ParticleTypes.SOUL_FIRE_FLAME, SoundEvents.WITHER_SHOOT);
            case "elder_guardian" -> new Theme(Blocks.PRISMARINE_BRICKS, Blocks.DARK_PRISMARINE, Blocks.DARK_PRISMARINE, Blocks.PRISMARINE_BRICKS, Blocks.SEA_LANTERN, 0xFFB13D, ParticleTypes.NAUTILUS, SoundEvents.ELDER_GUARDIAN_HURT);
            default -> new Theme(Blocks.END_STONE_BRICKS, Blocks.PURPUR_BLOCK, Blocks.PURPUR_BLOCK, Blocks.PURPUR_PILLAR, Blocks.OCHRE_FROGLIGHT, 0xE65CFF, ParticleTypes.END_ROD, SoundEvents.ENDER_DRAGON_GROWL);
        };
    }

    /** Jeden atak: najpierw go widać, potem uderza. BOMB = koło, WAVE = fala od środka do przeskoczenia, BEAM = pas przez całą arenę. */
    private enum Kind { BOMB, WAVE, BEAM }
    private class Attack {
        final Kind kind; final Vec3 at; final double angle; final int warn; int age;
        final Set<UUID> hit = new HashSet<>();
        Attack(Kind kind, Vec3 at, double angle, int warn) { this.kind = kind; this.at = at; this.angle = angle; this.warn = warn; }
    }

    private final Game g;
    final ServerLevel level;
    final int slot;
    final Vec3 mid;
    private final Theme t;
    private final List<Attack> attacks = new ArrayList<>();
    private final Random rnd = new Random();
    final Set<UUID> out = new HashSet<>();
    private static boolean hitting; // nasze własne obrażenia przechodzą

    Arena(Game g, String boss, int slot) {
        this.g = g;
        this.slot = slot;
        level = g.server.getLevel(DIM);
        mid = new Vec3(slot * 512 + 0.5, Y + 1, 0.5);
        t = theme(boss);
        build();
    }

    static boolean in(Level l) { return l.dimension() == DIM; }
    static boolean mayHurt() { return hitting; }

    /** Trzyma środek areny wczytany, bo kopia bossa staje tam chwilę przed graczami. */
    void hold(boolean on) { int x = (int) mid.x >> 4; level.setChunkForced(x, 0, on); level.setChunkForced(x, -1, on); }

    private void put(int x, int y, int z, Block b) { level.setBlock(BlockPos.containing(mid.x + x, Y + y, mid.z + z), b.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE); }

    private void build() {
        for (int x = -R - 2; x <= R + 2; x++) for (int z = -R - 2; z <= R + 2; z++) {
            double r = Math.hypot(x, z);
            if (r > R + 1.5) continue;
            boolean rim = r > R + 0.5;
            for (int y = 1; y <= 7; y++) put(x, y, z, rim ? Blocks.BARRIER : Blocks.AIR);
            if (rim) { put(x, 0, z, Blocks.BARRIER); continue; }
            double a = (Math.atan2(z, x) + Math.PI) / (Math.PI / 8); // promienie jak na płycie
            put(x, 0, z, r < 0.8 ? t.light : r < 3.4 ? t.edge : r > R - 1 ? t.edge : Math.abs(r - 10) < 0.5 ? t.b : (int) a % 2 == 0 && r > 4 && r < 9.4 ? t.b : t.a);
            put(x, -1, z, t.edge);
            if (r < R - 3) put(x, -2, z, t.a);
        }
        for (int i = 0; i < 8; i++) { // słupy ze światłem
            double a = Math.PI / 8 + i * Math.PI / 4;
            int x = (int) Math.round(Math.cos(a) * (R - 1)), z = (int) Math.round(Math.sin(a) * (R - 1));
            for (int y = 1; y <= 4 + i % 2 * 2; y++) put(x, y, z, t.pillar);
            put(x, 5 + i % 2 * 2, z, t.light);
        }
        for (int x = -6; x <= 6; x++) for (int z = R + 3; z <= R + 8; z++) { // balkon dla tych, którzy odpadli
            boolean wall = Math.abs(x) == 6 || z == R + 3 || z == R + 8;
            put(x, 5, z, wall ? t.edge : t.a);
            for (int y = 6; y <= 9; y++) put(x, y, z, wall ? Blocks.BARRIER : Blocks.AIR);
        }
    }

    // ---- gracze ----

    void enter(ServerPlayer p, int i) {
        PlayerData d = g.data(p);
        p.stopRiding();
        if (p.isSleeping()) p.stopSleepInBed(true, true);
        if (d.home == null) {
            Home h = d.home = new Home();
            h.dim = p.level().dimension().identifier().toString();
            h.x = p.getX(); h.y = p.getY(); h.z = p.getZ();
            h.yaw = p.getYRot(); h.pitch = p.getXRot();
            h.health = p.getHealth();
            h.food = p.getFoodData().getFoodLevel();
            h.sat = p.getFoodData().getSaturationLevel();
        }
        spot(p, i);
        p.setHealth(p.getMaxHealth());
        p.getFoodData().setFoodLevel(20);
        p.getFoodData().setSaturation(5);
        p.clearFire();
    }
    private void spot(ServerPlayer p, int i) {
        double a = Math.PI / 2 + (i % 2 == 0 ? 1 : -1) * ((i + 1) / 2) * 0.35; // wachlarzem przed bossem
        go(p, level, mid.x + Math.cos(a) * 11, mid.y, mid.z + Math.sin(a) * 11, (float) Math.toDegrees(a) + 90, 0);
    }
    private static void go(ServerPlayer p, ServerLevel l, double x, double y, double z, float yaw, float pitch) {
        p.teleportTo(l, x, y, z, Set.of(), yaw, pitch, true);
        p.setDeltaMovement(Vec3.ZERO);
        p.resetFallDistance();
    }

    /** Oddaje gracza tam, skąd przyszedł. Bez zapisu (dziwny przypadek) trafia na początek świata. */
    static void home(Game g, ServerPlayer p) {
        Home h = g.data(p).home;
        if (!in(p.level())) { g.data(p).home = null; return; }
        ServerLevel l = h == null ? null : g.server.getLevel(ResourceKey.create(Registries.DIMENSION, Identifier.parse(h.dim)));
        if (l == null) {
            l = g.server.overworld();
            BlockPos s = l.getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, l.getRespawnData().pos());
            go(p, l, s.getX() + 0.5, s.getY(), s.getZ() + 0.5, 0, 0);
        } else {
            go(p, l, h.x, h.y, h.z, h.yaw, h.pitch);
            p.setHealth(Math.min(p.getMaxHealth(), h.health));
            p.getFoodData().setFoodLevel(h.food);
            p.getFoodData().setSaturation(h.sat);
        }
        p.addEffect(new MobEffectInstance(MobEffects.RESISTANCE, 100, 4, false, false)); // chwila spokoju po powrocie
        g.data(p).home = null;
    }

    /** Odpada z walki: patrzy dalej z balkonu. */
    void knock(ServerPlayer p) {
        p.setHealth(p.getMaxHealth());
        if (!out.add(p.getUUID())) return;
        go(p, level, mid.x + rnd.nextInt(5) - 2, Y + 6, mid.z + R + 5.5, 180, 15);
        level.playSound(null, p, SoundEvents.PLAYER_HURT, SoundSource.PLAYERS, 1, 0.7f);
    }
    boolean fighting(ServerPlayer p) { return p != null && p.level() == level && p.isAlive() && !p.isSpectator() && !out.contains(p.getUUID()); }

    /** Kto wypadł za barierę (perła, latanie), wraca na środek. */
    void fence(ServerPlayer p, int i) {
        if (p.level() != level || p.isSpectator()) return;
        if (p.getY() < Y - 8 || Math.hypot(p.getX() - mid.x, p.getZ() - mid.z) > R + 12) { if (out.remove(p.getUUID())) knock(p); else spot(p, i); }
    }

    // ---- ataki ----

    /** Nowy atak, warn = ile tików go widać, zanim uderzy. */
    void attack(List<ServerPlayer> on, int warn, boolean hard) {
        List<ServerPlayer> l = on.stream().filter(this::fighting).toList();
        if (l.isEmpty() || g.rules.bossDamage == 0) return;
        ServerPlayer one = l.get(rnd.nextInt(l.size()));
        int k = rnd.nextInt(hard ? 3 : 2);
        if (k == 0) {
            for (ServerPlayer p : l) attacks.add(new Attack(Kind.BOMB, new Vec3(p.getX(), mid.y, p.getZ()), 0, warn));
            for (int i = 0; i < (hard ? 5 : 2); i++) { double a = rnd.nextDouble() * Math.PI * 2, r = 5 + rnd.nextDouble() * 11; attacks.add(new Attack(Kind.BOMB, mid.add(Math.cos(a) * r, 0, Math.sin(a) * r), 0, warn)); }
        } else if (k == 1) {
            double a = Math.atan2(one.getZ() - mid.z, one.getX() - mid.x);
            for (int i = 0; i < (hard ? 3 : 1); i++) attacks.add(new Attack(Kind.BEAM, mid, a + i * Math.PI * 2 / 3, warn));
        } else attacks.add(new Attack(Kind.WAVE, mid, 0, warn));
    }
    void calm() { attacks.clear(); }

    private void dot(ParticleOptions o, double x, double y, double z) { level.sendParticles(o, false, true, x, y, z, 1, 0.03, 0.02, 0.03, 0); }

    void tick(List<ServerPlayer> on) {
        DustParticleOptions c = new DustParticleOptions(t.color, 1.4f);
        for (Attack a : List.copyOf(attacks)) {
            a.age++;
            boolean live = a.age >= a.warn;
            if (a.age == a.warn) level.playSound(null, mid.x, mid.y, mid.z, t.boom, SoundSource.HOSTILE, 1.2f, 1.1f);
            switch (a.kind) {
                case BOMB -> {
                    if (!live && a.age % 3 == 1) {
                        double in = 2.6 * (1 - a.age / (double) a.warn); // pierścień domyka się tuż przed uderzeniem
                        for (int i = 0; i < 20; i++) { double v = i * Math.PI / 10; dot(c, a.at.x + Math.cos(v) * 2.6, a.at.y + 0.1, a.at.z + Math.sin(v) * 2.6); if (i % 2 == 0) dot(c, a.at.x + Math.cos(v) * in, a.at.y + 0.1, a.at.z + Math.sin(v) * in); }
                    }
                    if (live) {
                        level.sendParticles(ParticleTypes.POOF, false, true, a.at.x, a.at.y + 0.3, a.at.z, 14, 0.9, 0.2, 0.9, 0.08);
                        level.sendParticles(t.dust, false, true, a.at.x, a.at.y + 0.3, a.at.z, 25, 1, 0.5, 1, 0.06);
                        for (ServerPlayer p : on) if (Math.hypot(p.getX() - a.at.x, p.getZ() - a.at.z) < 2.6 && p.getY() < mid.y + 3) hurt(a, p);
                        attacks.remove(a);
                    }
                }
                case BEAM -> {
                    double dx = Math.cos(a.angle), dz = Math.sin(a.angle);
                    if (!live && a.age % 3 == 1) for (double r = 2; r < R; r += 0.8) for (int s = -1; s <= 1; s += 2) dot(c, mid.x + dx * r - dz * 1.2 * s, mid.y + 0.1, mid.z + dz * r + dx * 1.2 * s);
                    if (live) {
                        for (double r = 2; r < R; r += 0.7) { dot(t.dust, mid.x + dx * r, mid.y + 0.9, mid.z + dz * r); dot(c, mid.x + dx * r, mid.y + 0.5, mid.z + dz * r); }
                        for (ServerPlayer p : on) {
                            double x = p.getX() - mid.x, z = p.getZ() - mid.z, along = x * dx + z * dz;
                            if (along > 0 && Math.abs(z * dx - x * dz) < 1.4) hurt(a, p);
                        }
                        if (a.age > a.warn + 8) attacks.remove(a);
                    }
                }
                case WAVE -> {
                    if (!live && a.age % 3 == 1) for (int i = 0; i < 24; i++) { double v = i * Math.PI / 12; dot(c, mid.x + Math.cos(v) * 3.2, mid.y + 0.1 + a.age * 0.05, mid.z + Math.sin(v) * 3.2); }
                    if (live) {
                        double r = 3 + (a.age - a.warn) * 0.42;
                        int n = (int) (r * 5);
                        if (a.age % 2 == 0) for (int i = 0; i < n; i++) { double v = i * Math.PI * 2 / n; dot(i % 3 == 0 ? t.dust : c, mid.x + Math.cos(v) * r, mid.y + 0.25, mid.z + Math.sin(v) * r); }
                        for (ServerPlayer p : on) if (Math.abs(Math.hypot(p.getX() - mid.x, p.getZ() - mid.z) - r) < 0.45 && p.getY() < mid.y + 0.45) hurt(a, p); // nad falą się przeskakuje
                        if (r > R) attacks.remove(a);
                    }
                }
            }
        }
    }

    private void hurt(Attack a, ServerPlayer p) {
        if (!fighting(p) || p.isCreative() || !a.hit.add(p.getUUID())) return;
        hitting = true;
        try { p.setInvulnerableTime(0); p.hurtServer(level, level.damageSources().magic(), g.rules.bossDamage); } finally { hitting = false; }
    }

    /** Efekt, gdy boss obrywa albo pada. */
    void burst(Entity e, boolean big) {
        level.sendParticles(big ? ParticleTypes.EXPLOSION_EMITTER : ParticleTypes.CRIT, false, true, e.getX(), e.getY() + e.getBbHeight() / 2, e.getZ(), big ? 3 : 40, 1, 1, 1, big ? 0 : 0.5);
        level.sendParticles(t.dust, false, true, e.getX(), e.getY() + e.getBbHeight() / 2, e.getZ(), big ? 120 : 30, 1.5, 1.5, 1.5, 0.1);
    }
}
