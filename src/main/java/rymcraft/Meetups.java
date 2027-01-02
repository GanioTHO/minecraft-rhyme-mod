package rymcraft;

import java.util.*;
import net.minecraft.ChatFormatting;
import net.minecraft.core.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.tags.*;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.Heightmap;

/** Ustawka: co jakiś czas mała scena w środku między graczami. Kto zdąży przyjść, nawija; coś dostaje każdy, a lepsza połowa wybiera crafting. Kto przyjdzie sam, wygrywa walkowerem. Sceny nie da się zniszczyć i nie ma na niej PvP. */
public final class Meetups {
    private static final int NEAR = 20, R = 8, TOP = 7, DEEP = 3, QUIET = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;
    private final Game g;
    private final Map<BlockPos, BlockState> old = new LinkedHashMap<>(), ours = new HashMap<>();
    private final Map<UUID, Integer> pot = new HashMap<>(); // Pisanki postawione na tę ustawkę
    private ServerLevel level;
    private BlockPos at, spot; // spot: środek sceny, także wtedy, gdy po ustawce jeszcze stoi
    private long next, until, clean;
    private boolean fighting;
    Meetups(Game g) { this.g = g; }

    private void plan() { next = g.now() + (long) (g.rules.meetupMinutes * 1200 * (0.85 + Math.random() * 0.3)); }
    private List<ServerPlayer> crew() { return g.online().stream().filter(p -> p.level().dimension() == Level.OVERWORLD && !p.isSpectator()).toList(); }
    /** Wszyscy, którzy stoją przy scenie, także ci, którym jeszcze ładuje się rozpoznawanie głosu. */
    private List<ServerPlayer> here() { return at == null ? List.of() : g.online().stream().filter(p -> p.level() == level && p.blockPosition().closerThan(at, NEAR) && p.isAlive() && !p.isSpectator()).toList(); }
    private long everyone() { return g.online().stream().filter(p -> !p.isSpectator()).count(); }

    void tick() {
        long now = g.now();
        if (now % 20 == 0) heal();
        if (at == null) {
            if (clean > 0 && now >= clean) { clean = 0; restore(); }
            if (!g.rules.meetups()) { next = 0; return; }
            if (next == 0) plan();
            if (now < next) return;
            if (crew().size() < 2) { next = now + 1200; return; } // samemu nie ma z kim
            start(false);
            return;
        }
        if (fighting || now % 20 != 0) return;
        long left = (until - now) / 20;
        List<ServerPlayer> h = here();
        if (left == 60) g.tellAll("Ustawka za minutę! " + where(), "Meetup in one minute! " + where());
        boolean all = !h.isEmpty() && h.size() == everyone() && until - now < g.rules.arriveMinutes * 1200L - 60, can = h.size() == 1 ? g.of(h.getFirst()) == null : h.stream().allMatch(g::free);
        if (left <= 0 || all && can) { go(h); return; } // są wszyscy, nie ma na co czekać
        for (ServerPlayer p : g.online()) send(p);
    }

    private String where() { return "x " + at.getX() + ", y " + at.getY() + ", z " + at.getZ(); }

    void send(ServerPlayer p) {
        if (at != null && !fighting) g.send(p, Msg.of("meet", "x", at.getX(), "y", at.getY(), "z", at.getZ(), "left", Math.max(0, (until - g.now()) / 20), "here", here().size(), "of", everyone(), "pot", pot.values().stream().mapToInt(x -> x).sum(), "same", p.level() == level));
    }
    private void hide() { for (ServerPlayer p : g.online()) g.send(p, Msg.of("meet", "left", -1)); }

    void start(boolean forced) {
        if (at != null) return;
        if (clean > 0) { clean = 0; restore(); }
        List<ServerPlayer> c = crew();
        if (c.isEmpty()) return;
        level = g.server.overworld();
        double cx = c.stream().mapToDouble(p -> p.getX()).average().orElse(0), cz = c.stream().mapToDouble(p -> p.getZ()).average().orElse(0);
        BlockPos best = null;
        for (int i = 0; i < 30 && best == null; i++) { // szukamy równego miejsca bez niczyjej budowli, drzewa ruszamy dopiero, gdy nie ma wolnej polany
            double r = 18 + i * 2, a = Math.random() * Math.PI * 2;
            BlockPos q = BlockPos.containing(cx + Math.cos(a) * r, 0, cz + Math.sin(a) * r);
            for (int x = -R; x <= R; x += R) for (int z = -R; z <= R; z += R) level.getChunkAt(q.offset(x, 0, z)); // środek między graczami bywa niewczytany
            BlockPos p = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, q);
            if (flat(p, i < 15 ? 2 : 3, i >= 15) && g.online().stream().noneMatch(o -> o.level() == level && o.blockPosition().closerThan(p, R + 3))) best = p;
        }
        if (best == null) {
            if (forced) g.tellAll("Nie ma tu równego miejsca na ustawkę, spróbuj gdzie indziej.", "No flat spot for a meetup here, try somewhere else.");
            next = g.now() + 2400;
            return;
        }
        at = spot = best;
        until = g.now() + g.rules.arriveMinutes * 1200L;
        fighting = false;
        pot.clear();
        build();
        g.tellAll("USTAWKA! " + where() + ". Macie " + g.rules.arriveMinutes + " min. Każdy, kto przyjdzie, coś dostanie, a lepsza połowa wybiera crafting z drzewka. Kto przyjdzie sam, wygrywa walkowerem. Na scenie nie ma PvP.", "MEETUP! " + where() + ". You have " + g.rules.arriveMinutes + " min. Everyone who shows up gets something, the better half picks a crafting from the tree. Come alone and you win by walkover. No PvP on the stage.");
        for (ServerPlayer p : g.online()) send(p);
    }

    private static boolean disc(int x, int z, double r) { return x * x + z * z <= r * r; }

    private boolean flat(BlockPos p, int bumps, boolean trees) {
        for (int x = -R; x <= R; x++) for (int z = -R; z <= R; z++) {
            if (!disc(x, z, R + 0.3)) continue;
            BlockPos q = p.offset(x, 0, z), top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, q);
            boolean trunk = trees && level.getBlockState(top.below()).is(BlockTags.LOGS);
            if (!trunk && (Math.abs(top.getY() - p.getY()) > bumps || !natural(level.getBlockState(top.below())))) return false;
            for (int y = -DEEP; y <= TOP; y++) {
                BlockState s = level.getBlockState(q.above(y));
                if (!s.getFluidState().isEmpty() || s.hasBlockEntity() || Placed.has(level, q.above(y))) return false;
                if (y > bumps && !s.isAir() && !s.canBeReplaced() && !s.is(BlockTags.LEAVES) && !(trees && s.is(BlockTags.LOGS))) return false;
            }
        }
        return true;
    }
    private static boolean natural(BlockState s) {
        return s.is(BlockTags.SUBSTRATE_OVERWORLD) || s.is(BlockTags.DIRT) || s.is(BlockTags.SAND) || s.is(BlockTags.BASE_STONE_OVERWORLD) || s.is(BlockTags.TERRACOTTA) || s.is(BlockTags.SNOW) || s.is(Blocks.GRAVEL) || s.is(Blocks.SANDSTONE) || s.is(Blocks.RED_SANDSTONE);
    }

    private void put(int x, int y, int z, Block b) { put(x, y, z, b.defaultBlockState()); }
    private void put(int x, int y, int z, BlockState s) {
        BlockPos p = spot.offset(x, y, z);
        old.putIfAbsent(p, level.getBlockState(p));
        level.setBlock(p, s, QUIET);
        ours.put(p, s);
    }
    private static Block paint(DyeColor c) { return Blocks.CONCRETE.pick(c); }

    /** Scena: wielka płyta winylowa, za nią mural podzielony jak ekran VS, konsola DJ-a, kolumny i lampiony na łańcuchach. */
    private void build() {
        Block brick = Blocks.POLISHED_BLACKSTONE_BRICKS;
        for (int x = -R; x <= R; x++) for (int z = -R; z <= R; z++) {
            if (!disc(x, z, R + 0.3)) continue;
            double r = Math.sqrt(x * x + z * z);
            for (int y = 1; y <= TOP; y++) put(x, y, z, Blocks.AIR);
            if (r > 7.3) { put(x, 0, z, Blocks.POLISHED_BLACKSTONE_BRICK_SLAB); if (!level.getBlockState(spot.offset(x, -1, z)).canOcclude()) put(x, -1, z, brick); continue; } // stopień dookoła
            for (int y = -DEEP; y < 0; y++) if (y == -1 || !level.getBlockState(spot.offset(x, y, z)).canOcclude()) put(x, y, z, brick);
            put(x, 0, z, r < 0.5 ? Blocks.SEA_LANTERN : r < 2.3 ? paint(DyeColor.ORANGE) : r < 3.2 ? paint(DyeColor.YELLOW) : r > 6.4 ? Blocks.SMOOTH_QUARTZ : paint((int) Math.round(r) % 2 == 0 ? DyeColor.BLACK : DyeColor.GRAY));
        }
        put(-4, 0, 0, Blocks.OCHRE_FROGLIGHT); // miejsca dla dwóch raperów
        put(4, 0, 0, Blocks.VERDANT_FROGLIGHT);
        for (int x = -4; x <= 4; x++) { // mural
            for (int y = 1; y <= 4; y++) { double side = x + (y - 2.5) * 0.7; put(x, y, -6, paint(Math.abs(side) < 0.6 ? DyeColor.WHITE : side < 0 ? DyeColor.ORANGE : DyeColor.BLUE)); }
            put(x, 5, -6, x % 2 == 0 ? Blocks.SEA_LANTERN : brick);
        }
        for (int s : new int[]{-1, 1}) {
            for (int k = 0; k < 2; k++) { // kolumny głośnikowe
                int x = s * (5 + k), z = -5 + k;
                put(x, 1, z, paint(DyeColor.BLACK));
                put(x, 2, z, Blocks.NOTE_BLOCK);
                put(x, 3, z, Blocks.NOTE_BLOCK);
                put(x, 4, z, paint(DyeColor.BLACK));
            }
            put(s * 5, 5, -5, brick);
            put(s * 5, 6, -5, brick);
            for (int y = 1; y <= 6; y++) put(s * 5, y, 5, brick);
            put(s * 5, 7, 5, Blocks.OCHRE_FROGLIGHT);
            put(s * 5, 7, -5, Blocks.OCHRE_FROGLIGHT);
            for (int z = -4; z <= 4; z++) {
                put(s * 5, 6, z, Blocks.IRON_CHAIN.defaultBlockState().setValue(BlockStateProperties.AXIS, Direction.Axis.Z));
                if (z % 2 == 0) put(s * 5, 5, z, Blocks.LANTERN.defaultBlockState().setValue(BlockStateProperties.HANGING, true));
            }
            put(s, 1, -4, Blocks.JUKEBOX);
        }
        put(0, 1, -4, brick);
    }

    /** Czy to miejsce należy do stojącej sceny. */
    boolean inside(Level l, BlockPos p) { return spot != null && l == level && Math.abs(p.getX() - spot.getX()) <= R && Math.abs(p.getZ() - spot.getZ()) <= R && p.getY() >= spot.getY() - DEEP && p.getY() <= spot.getY() + TOP + 2; }
    public static boolean guarded(Level l, BlockPos p) { Game x = RhymeMod.game; return x != null && !l.isClientSide() && (Arena.in(l) || x.meetups.inside(l, p)); }

    /** Czy gracz może ruszyć ten blok; gdy nie, mówi mu dlaczego. */
    boolean may(ServerPlayer p, BlockPos b) {
        if (Arena.in(p.level())) { p.sendOverlayMessage(Component.literal(g.tr(p, "Na arenie bossa nie da się budować ani kopać.", "You can't build or dig in the boss arena.")).withStyle(ChatFormatting.RED)); return false; }
        if (!inside(p.level(), b)) return true;
        p.sendOverlayMessage(Component.literal(g.tr(p, "Sceny ustawki nie da się zniszczyć ani przebudować.", "The meetup stage can't be broken or changed.")).withStyle(ChatFormatting.RED));
        return false;
    }

    /** Na scenie gracze nie ranią się nawzajem, także wybuchami. */
    boolean mayHurt(Player v, DamageSource s) {
        Player by = s.getEntity() instanceof Player a && a != v ? a : null;
        boolean boom = s.is(DamageTypeTags.IS_EXPLOSION);
        return by == null && !boom || !inside(v.level(), v.blockPosition()) && (by == null || !inside(by.level(), by.blockPosition()));
    }

    /** Co i tak udało się ruszyć (tłok, enderman, woda), wraca na miejsce. */
    private void heal() {
        if (spot != null) ours.forEach((p, s) -> { if (level.isLoaded(p) && !level.getBlockState(p).is(s.getBlock())) level.setBlock(p, s, QUIET); });
    }

    /** Oddaje teren dokładnie taki, jaki był. */
    private void restore() {
        spot = null;
        for (var e : List.copyOf(old.entrySet()).reversed()) level.setBlock(e.getKey(), e.getValue(), QUIET);
        old.clear();
        ours.clear();
    }

    private void go(List<ServerPlayer> h) {
        hide();
        if (h.isEmpty()) {
            g.tellAll("Na ustawkę nikt nie przyszedł.", "Nobody showed up to the meetup.");
            refund();
            over();
            return;
        }
        List<ServerPlayer> can = h.stream().filter(g::free).toList();
        if (can.isEmpty() && (h.size() > 1 || g.of(h.getFirst()) != null)) { until = g.now() + 400; return; } // zaraz skończą bitwę albo wczytają model głosu
        if (can.size() < 2) { walkover(can.isEmpty() ? h.getFirst() : can.getFirst()); return; }
        h = can;
        fighting = true;
        BlockTypes.Type t = BlockTypes.of("meetup", 2, "Ustawka", "Meetup", "ekip ulic osiedl scen mikrofon bit rap bitw crew street block stage mic beat battle", "jukebox", "ustawk meetup");
        Battle b = new Battle(g.nextNo(), t, Battle.Mode.MEETUP, false, g.rules);
        b.rappers.addAll(h);
        b.need = g.rules.mobNeed;
        b.end = this::reward;
        b.undo = () -> { refund(); over(); };
        g.battles.add(b);
        g.begin(b);
    }

    private void refund() { pot.forEach((u, n) -> { ServerPlayer p = g.player(u); if (p != null) for (int i = 0; i < n; i++) Game.give(p, Items.note(g.ui(p))); }); pot.clear(); }
    private void over() { at = null; fighting = false; clean = g.now() + 1200; plan(); }

    private void reward(Outcome o) {
        int n = o.who.size(), half = (n + 1) / 2;
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < n; i++) order.add(i);
        order.sort(Comparator.comparingInt(i -> i == o.result ? -1000 : -o.total(i)));
        for (int k = 0; k < n; k++) {
            int i = order.get(k);
            prize(o.who.get(i), k < half && o.total(i) > 0, i == o.result);
        }
        if (o.result < 0) refund();
        pot.clear();
        over();
    }

    /** Przyszła tylko jedna osoba: wygrywa bez nawijania. Respectu za to nie ma, bo nikogo nie pokonała. */
    private void walkover(ServerPlayer p) {
        hide();
        g.tellAll(Game.name(p) + " wygrywa ustawkę walkowerem!", Game.name(p) + " wins the meetup by walkover!");
        prize(p.getUUID(), true, true);
        pot.clear();
        over();
        g.syncAll();
        g.save();
    }

    private void prize(UUID u, boolean top, boolean winner) {
        ServerPlayer p = g.player(u);
        PlayerData d = g.players.get(u);
        d.stats.meetups++;
        if (top && g.rules.tree()) d.picks++;
        if (p == null) return;
        Random r = new Random();
        for (ItemStack s : List.of(new ItemStack(net.minecraft.world.item.Items.IRON_INGOT, 4 + r.nextInt(5)), new ItemStack(net.minecraft.world.item.Items.COAL, 8 + r.nextInt(9)), new ItemStack(net.minecraft.world.item.Items.BREAD, 4), new ItemStack(net.minecraft.world.item.Items.GOLD_INGOT, 1 + r.nextInt(4)))) Game.give(p, s);
        if (winner) {
            Game.give(p, new ItemStack(net.minecraft.world.item.Items.DIAMOND, 2));
            int notes = (g.rules.notes() ? 1 : 0) + pot.values().stream().mapToInt(x -> x).sum();
            for (int j = 0; j < notes; j++) Game.give(p, Items.note(g.ui(p)));
        }
        if (top && g.rules.tree()) p.sendSystemMessage(Component.literal(g.tr(p, "♪ Masz darmowy wybór w drzewku: [K] Drzewko.", "♪ You have a free pick in the tree: [K] Tree.")).withStyle(ChatFormatting.GREEN));
    }

    /** Pisanka postawiona na ustawkę: zwycięzca zgarnia wszystkie. */
    boolean stake(ServerPlayer p, ItemStack s) {
        if (at == null || fighting || p.level() != level || !p.blockPosition().closerThan(at, NEAR)) return false;
        s.shrink(1);
        pot.merge(p.getUUID(), 1, Integer::sum);
        g.tellAll(Game.name(p) + " stawia Pisankę. Zwycięzca bierze wszystkie.", Game.name(p) + " puts up a cheat sheet. The winner takes them all.");
        return true;
    }

    void hurry() { if (at == null) start(true); else if (!fighting) until = g.now() + 20; }
    void stop() { if (at != null) refund(); at = null; if (level != null) restore(); }
}
