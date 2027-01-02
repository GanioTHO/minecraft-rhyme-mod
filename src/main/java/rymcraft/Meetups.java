package rymcraft;

import java.util.*;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

/** Ustawka: co jakiś czas mała scena w środku między graczami. Kto zdąży przyjść, nawija; coś dostaje każdy, a lepsza połowa wybiera crafting. */
final class Meetups {
    private static final int NEAR = 20;
    private final Game g;
    private final Map<BlockPos, BlockState> old = new LinkedHashMap<>(), ours = new HashMap<>();
    private final Map<UUID, Integer> pot = new HashMap<>(); // Kartki postawione na tę ustawkę
    private ServerLevel level;
    private BlockPos at;
    private long next, until, clean;
    private boolean fighting;
    Meetups(Game g) { this.g = g; }

    private void plan() { next = g.now() + (long) (g.rules.meetupMinutes * 1200 * (0.85 + Math.random() * 0.3)); }
    private List<ServerPlayer> crew() { return g.online().stream().filter(p -> p.level().dimension() == Level.OVERWORLD && !p.isSpectator()).toList(); }
    private List<ServerPlayer> here() { return at == null ? List.of() : g.online().stream().filter(p -> p.level() == level && p.blockPosition().closerThan(at, NEAR) && g.free(p)).toList(); }

    void tick() {
        long now = g.now();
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
        if (left <= 0 || h.size() >= 2 && h.size() == g.online().size() && until - now < g.rules.arriveMinutes * 1200L - 200) { go(h); return; } // są wszyscy, nie ma na co czekać
        for (ServerPlayer p : g.online()) send(p);
    }

    private String where() { return "x " + at.getX() + ", y " + at.getY() + ", z " + at.getZ(); }

    void send(ServerPlayer p) {
        if (at != null && !fighting) g.send(p, Msg.of("meet", "x", at.getX(), "y", at.getY(), "z", at.getZ(), "left", Math.max(0, (until - g.now()) / 20), "here", here().size(), "pot", pot.values().stream().mapToInt(x -> x).sum(), "same", p.level() == level));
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
        for (int i = 0; i < 24 && best == null; i++) { // szukamy równego miejsca bez niczyjej budowli
            double r = 14 + i * 3, a = Math.random() * Math.PI * 2;
            BlockPos p = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, BlockPos.containing(cx + Math.cos(a) * r, 0, cz + Math.sin(a) * r));
            if (flat(p)) best = p;
        }
        if (best == null) {
            if (forced) g.tellAll("Nie ma tu równego miejsca na ustawkę, spróbuj gdzie indziej.", "No flat spot for a meetup here, try somewhere else.");
            next = g.now() + 2400;
            return;
        }
        at = best;
        until = g.now() + g.rules.arriveMinutes * 1200L;
        fighting = false;
        pot.clear();
        build();
        g.tellAll("USTAWKA! " + where() + ". Macie " + g.rules.arriveMinutes + " min. Każdy, kto przyjdzie, coś dostanie, a lepsza połowa wybiera crafting z drzewka.", "MEETUP! " + where() + ". You have " + g.rules.arriveMinutes + " min. Everyone who shows up gets something, the better half picks a crafting from the tree.");
        for (ServerPlayer p : g.online()) send(p);
    }

    private boolean flat(BlockPos p) {
        for (int x = -3; x <= 3; x++) for (int z = -3; z <= 3; z++) {
            BlockPos q = p.offset(x, 0, z);
            if (Math.abs(level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, q).getY() - p.getY()) > 2 || !level.getFluidState(q.below()).isEmpty()) return false;
            for (int y = 0; y < 5; y++) { BlockState s = level.getBlockState(q.above(y)); if (!s.isAir() && !s.canBeReplaced() && y > 2 || s.hasBlockEntity()) return false; }
        }
        return true;
    }

    private void put(int x, int y, int z, Block b) {
        BlockPos p = at.offset(x, y, z);
        old.putIfAbsent(p, level.getBlockState(p));
        level.setBlockAndUpdate(p, b.defaultBlockState());
        ours.put(p, level.getBlockState(p));
    }

    private void build() {
        for (int x = -3; x <= 3; x++) for (int z = -3; z <= 3; z++) {
            boolean edge = Math.abs(x) == 3 || Math.abs(z) == 3;
            for (int y = 1; y < 4; y++) put(x, y, z, Blocks.AIR);
            put(x, 0, z, edge ? Blocks.POLISHED_BLACKSTONE_BRICKS : Blocks.CONCRETE.pick(DyeColor.ORANGE));
        }
        for (int x : new int[]{-3, 3}) for (int z : new int[]{-3, 3}) { put(x, 1, z, Blocks.POLISHED_BLACKSTONE_BRICKS); put(x, 2, z, Blocks.POLISHED_BLACKSTONE_BRICKS); put(x, 3, z, Blocks.SEA_LANTERN); }
        put(0, 0, 0, Blocks.SEA_LANTERN);
        for (int x : new int[]{-2, 2}) put(x, 1, -3, Blocks.NOTE_BLOCK);
        put(0, 1, -3, Blocks.JUKEBOX);
    }

    /** Oddaje teren, ale tylko tam, gdzie nikt nic nie zmienił. */
    private void restore() {
        for (var e : List.copyOf(old.entrySet()).reversed()) if (level.getBlockState(e.getKey()).is(ours.get(e.getKey()).getBlock())) level.setBlockAndUpdate(e.getKey(), e.getValue());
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
            ServerPlayer p = g.player(o.who.get(i));
            PlayerData d = g.players.get(o.who.get(i));
            d.stats.meetups++;
            boolean top = k < half && o.total(i) > 0 && (n > 1 || o.result == 0);
            if (top && g.rules.tree()) d.picks++;
            if (p == null) continue;
            Random r = new Random();
            for (ItemStack s : List.of(new ItemStack(net.minecraft.world.item.Items.IRON_INGOT, 4 + r.nextInt(5)), new ItemStack(net.minecraft.world.item.Items.COAL, 8 + r.nextInt(9)), new ItemStack(net.minecraft.world.item.Items.BREAD, 4), new ItemStack(net.minecraft.world.item.Items.GOLD_INGOT, 1 + r.nextInt(4)))) Game.give(p, s);
            if (i == o.result) {
                Game.give(p, new ItemStack(net.minecraft.world.item.Items.DIAMOND, 2));
                int notes = (g.rules.notes() ? 1 : 0) + pot.values().stream().mapToInt(x -> x).sum();
                for (int j = 0; j < notes; j++) Game.give(p, Items.note(g.ui(p)));
            }
            if (top && g.rules.tree()) p.sendSystemMessage(Component.literal(g.tr(p, "♪ Masz darmowy wybór w drzewku: [K] Drzewko.", "♪ You have a free pick in the tree: [K] Tree.")).withStyle(ChatFormatting.GREEN));
        }
        if (o.result < 0) refund();
        pot.clear();
        over();
    }

    /** Kartka postawiona na ustawkę: zwycięzca zgarnia wszystkie. */
    boolean stake(ServerPlayer p, ItemStack s) {
        if (at == null || fighting || p.level() != level || !p.blockPosition().closerThan(at, NEAR)) return false;
        s.shrink(1);
        pot.merge(p.getUUID(), 1, Integer::sum);
        g.tellAll(Game.name(p) + " stawia Kartkę z rymami. Zwycięzca bierze wszystkie.", Game.name(p) + " puts up a rhyme note. The winner takes them all.");
        return true;
    }

    void hurry() { if (at == null) start(true); else if (!fighting) until = g.now() + 20; }
    void stop() { if (at != null) refund(); at = null; if (level != null) restore(); }
}
