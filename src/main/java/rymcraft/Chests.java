package rymcraft;

import com.google.gson.Gson;
import com.mojang.serialization.Codec;
import java.util.*;
import net.fabricmc.fabric.api.attachment.v1.*;
import net.minecraft.ChatFormatting;
import net.minecraft.core.*;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.*;
import net.minecraft.sounds.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;

/** Skrzynki na hasło: właściciel zakłada próg własną zwrotką, a kto chce się dostać do środka, musi ją przebić. */
public final class Chests {
    static class Lock { String owner = "", name = ""; int need, paid; Set<String> in = new TreeSet<>(); }
    private static final Gson GSON = new Gson();
    private static final AttachmentType<Lock> LOCK = AttachmentRegistry.createPersistent(Identifier.fromNamespaceAndPath("rymcraft", "lock"), Codec.STRING.xmap(s -> GSON.fromJson(s, Lock.class), GSON::toJson));
    private static final BlockTypes.Type TYPE = BlockTypes.of("chest", 1, "Skrzynka", "Chest", "skrzyn skarb klucz zamek hasł łup złot chest loot key lock password treasure", "chest", "skrzyn skrzyń chest");

    static void init() {}
    private final Game g;
    Chests(Game g) { this.g = g; }

    /** Obie połówki podwójnej skrzynki albo jeden blok. */
    private static List<BlockEntity> parts(Level l, BlockPos p) {
        if (!(l.getBlockEntity(p) instanceof BlockEntity e) || !(e instanceof ChestBlockEntity || e instanceof BarrelBlockEntity || e instanceof ShulkerBoxBlockEntity)) return List.of();
        BlockState s = l.getBlockState(p);
        if (s.hasProperty(ChestBlock.TYPE) && s.getValue(ChestBlock.TYPE) != ChestType.SINGLE && l.getBlockEntity(p.relative(ChestBlock.getConnectedDirection(s))) instanceof ChestBlockEntity o) return List.of(e, o);
        return List.of(e);
    }
    private static Lock lock(Level l, BlockPos p) { for (BlockEntity e : parts(l, p)) { Lock k = e.getAttachedOrElse(LOCK, null); if (k != null) return k; } return null; }
    private static void set(Level l, BlockPos p, Lock k) { for (BlockEntity e : parts(l, p)) e.setAttached(LOCK, k); }

    /** Dla wybuchów i lejów: zamknięta skrzynka im nie ulega. */
    public static boolean locked(Level l, BlockPos p) { Game x = RhymeMod.game; return x != null && x.rules.chests() && !l.isClientSide() && lock(l, p) != null; }

    /** Czy gracz może otworzyć (albo rozbić) ten blok; gdy nie, mówi mu dlaczego. Zamkniętej skrzynki nie rozbije nikt, nawet właściciel. */
    boolean may(ServerPlayer p, BlockPos at, boolean breaking) {
        Lock k = g.rules.chests() && (breaking || !p.isCreative()) ? lock(p.level(), at) : null;
        boolean mine = k != null && (k.owner.equals(p.getUUID().toString()) || k.in.contains(p.getUUID().toString()));
        if (k == null || !breaking && mine) return true;
        p.sendOverlayMessage(Component.literal(mine ? g.tr(p, "Skrzynki na hasło nie da się rozbić. Hasło zdejmuje właściciel: [R]", "A password chest can't be broken. The owner removes the password: [R]")
            : g.tr(p, "Skrzynka na hasło, właściciel: " + k.name + ". Przebij " + k.need + " punktów: [R]", "Password chest owned by " + k.name + ". Beat " + k.need + " points: [R]")).withStyle(ChatFormatting.RED));
        return false;
    }

    private int cost() { return g.rules.ranks() ? g.rules.chestCost : 0; }

    /** Dane dla okna ustawień skrzynki. show = otwórz okno od razu, inaczej klient tylko dokłada przycisk nad skrzynką. */
    private void info(ServerPlayer p, BlockPos at, boolean show) {
        Lock k = lock(p.level(), at);
        PlayerData.Stats st = g.data(p).stats;
        List<Object> in = new ArrayList<>();
        if (k != null) for (String u : k.in) { PlayerData d = g.players.get(UUID.fromString(u)); in.add(Map.of("uuid", u, "name", d == null ? "?" : d.name)); }
        g.send(p, Msg.of("chest", "show", show, "x", at.getX(), "y", at.getY(), "z", at.getZ(), "locked", k != null, "mine", k == null || k.owner.equals(p.getUUID().toString()), "owner", k == null ? "" : k.name, "need", k == null ? 0 : k.need, "paid", k == null ? 0 : k.paid, "in", in, "cost", cost(), "free", st.respect - st.spent));
    }
    void opened(ServerPlayer p, BlockPos at) { if (g.rules.chests() && !p.isShiftKeyDown() && !parts(p.level(), at).isEmpty()) info(p, at, false); }

    /** R na skrzynce. false = to nie skrzynka. */
    boolean press(ServerPlayer p, BlockPos pos) {
        Level l = p.level();
        if (!g.rules.chests() || parts(l, pos).isEmpty()) return false;
        Lock k = lock(l, pos);
        BlockPos at = pos.immutable();
        String me = p.getUUID().toString();
        if (k == null || k.owner.equals(me)) { info(p, at, true); return true; }
        if (k.in.contains(me)) { g.tell(p, "Masz już dostęp do tej skrzynki.", "You can already open this chest."); return true; }
        String[] no = g.notReady(p);
        if (no != null) { g.tell(p, no[0], no[1]); return true; }
        g.solo(p, TYPE, Battle.Mode.CHEST, k.need, b -> b.end = o -> {
            Lock c = lock(l, at);
            if (o.result < 0 || c == null) return;
            Lock n = copy(c);
            n.in.add(me);
            PlayerData d = g.players.get(UUID.fromString(c.owner));
            if (c.paid > 0 && d != null) { // pierwszy, kto otworzy, zwraca właścicielowi koszt
                d.stats.spent -= c.paid;
                ServerPlayer x = g.player(UUID.fromString(c.owner));
                if (x != null) g.tell(x, o.names.getFirst() + " otwiera Twoją skrzynkę. Wraca " + c.paid + " Respectu.", o.names.getFirst() + " opened your chest. You get " + c.paid + " Respect back.");
            }
            n.paid = 0;
            set(l, at, n);
            g.save();
            l.playSound(null, at, SoundEvents.IRON_DOOR_OPEN, SoundSource.BLOCKS, 1, 1.4f);
        });
        return true;
    }
    private static Lock copy(Lock k) { return GSON.fromJson(GSON.toJson(k), Lock.class); }

    /** Zmiana z okna ustawień: set = załóż hasło, again = podbij próg, off = zdejmij, allow i deny = dostęp gracza. */
    void edit(ServerPlayer p, com.google.gson.JsonObject o) {
        BlockPos at = new BlockPos(o.get("x").getAsInt(), o.get("y").getAsInt(), o.get("z").getAsInt());
        Level l = p.level();
        if (!g.rules.chests() || !at.closerThan(p.blockPosition(), 8) || parts(l, at).isEmpty()) return;
        Lock k = lock(l, at);
        String me = p.getUUID().toString(), op = o.get("op").getAsString(), who = o.get("who").getAsString();
        if (k != null && !k.owner.equals(me)) return;
        switch (op) {
            case "set", "again" -> {
                if (op.equals("set") != (k == null)) return;
                String[] no = g.notReady(p);
                if (no != null) { g.tell(p, no[0], no[1]); return; }
                PlayerData.Stats st = g.data(p).stats;
                int cost = k == null ? cost() : 0;
                if (st.respect - st.spent < cost) { g.tell(p, "Hasło kosztuje " + cost + " Respectu, masz wolne " + (st.respect - st.spent) + ".", "A password costs " + cost + " Respect, you have " + (st.respect - st.spent) + " to spend."); return; }
                g.tell(p, k == null ? "Zakładasz hasło: Twój wynik będzie progiem dla innych." : "Podbijasz próg: liczy się tylko wynik lepszy niż " + k.need + ".", k == null ? "Setting a password: your score becomes the target for others." : "Raising the target: only a score above " + k.need + " counts.");
                g.solo(p, TYPE, Battle.Mode.LOCK, k == null ? 1 : Math.min(100, k.need + 1), b -> b.end = r -> locked(l, at, me, cost, r));
            }
            case "off" -> { if (k != null) { set(l, at, null); g.tell(p, "Hasło zdjęte, skrzynka jest otwarta dla wszystkich.", "Password removed, anyone can open the chest."); } }
            case "allow", "deny" -> {
                if (k == null || who.equals(me) || op.equals("allow") && g.player(UUID.fromString(who)) == null) return;
                Lock n = copy(k);
                if (op.equals("allow")) n.in.add(who); else n.in.remove(who);
                set(l, at, n);
                info(p, at, true);
            }
            default -> {}
        }
        g.sync(p);
    }

    private void locked(Level l, BlockPos at, String me, int cost, Outcome o) {
        Lock c = lock(l, at);
        if (o.result < 0 || parts(l, at).isEmpty() || c != null && !c.owner.equals(me)) return;
        Lock n = c == null ? new Lock() : copy(c);
        n.owner = me;
        n.name = o.names.getFirst();
        n.need = Math.max(n.need, o.total(0)); // próg nigdy nie spada
        if (c == null) { n.paid = cost; g.players.get(UUID.fromString(me)).stats.spent += cost; g.save(); }
        set(l, at, n);
        l.playSound(null, at, SoundEvents.IRON_DOOR_CLOSE, SoundSource.BLOCKS, 1, 1.4f);
        ServerPlayer x = g.player(UUID.fromString(me));
        if (x != null) g.tell(x, "Skrzynka zamknięta, próg " + n.need + "." + (c == null && cost > 0 ? " Kosztowało to " + cost + " Respectu, wróci, gdy ktoś ją otworzy." : "") + " [R] na niej otwiera ustawienia.", "Chest locked, target " + n.need + "." + (c == null && cost > 0 ? " It cost " + cost + " Respect, you get it back when someone opens it." : "") + " [R] on it opens its settings.");
    }

    void clear(ServerPlayer p) {
        if (p.pick(6, 1, false) instanceof net.minecraft.world.phys.BlockHitResult h && !parts(p.level(), h.getBlockPos()).isEmpty()) { set(p.level(), h.getBlockPos(), null); g.tell(p, "Hasło zdjęte.", "Password removed."); }
        else g.tell(p, "Spójrz najpierw na skrzynkę.", "Look at a chest first.");
    }
}
