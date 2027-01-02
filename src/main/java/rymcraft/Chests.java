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
    static class Lock { String owner = "", name = ""; int need; Set<String> in = new TreeSet<>(); }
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

    /** Czy gracz może otworzyć (albo rozbić) ten blok; gdy nie, mówi mu dlaczego. */
    boolean may(ServerPlayer p, BlockPos at, boolean breaking) {
        Lock k = g.rules.chests() && !p.isCreative() ? lock(p.level(), at) : null;
        if (k == null || k.owner.equals(p.getUUID().toString()) || !breaking && k.in.contains(p.getUUID().toString())) return true;
        p.sendOverlayMessage(Component.literal(g.tr(p, "Skrzynka na hasło, właściciel: " + k.name + ". Przebij " + k.need + " punktów: [R]", "Password chest owned by " + k.name + ". Beat " + k.need + " points: [R]")).withStyle(ChatFormatting.RED));
        return false;
    }

    /** R na skrzynce. false = to nie skrzynka. */
    boolean press(ServerPlayer p, BlockPos pos) {
        Level l = p.level();
        if (!g.rules.chests() || parts(l, pos).isEmpty()) return false;
        Lock k = lock(l, pos);
        BlockPos at = pos.immutable();
        String me = p.getUUID().toString();
        if (k != null && k.owner.equals(me)) { // własna: R obniża próg, Shift+R zdejmuje hasło
            if (p.isShiftKeyDown()) { set(l, at, null); g.tell(p, "Hasło zdjęte, skrzynka jest otwarta dla wszystkich.", "Password removed, anyone can open the chest."); return true; }
            Lock n = GSON.fromJson(GSON.toJson(k), Lock.class);
            n.need = Math.max(10, k.need - 10);
            set(l, at, n);
            g.tell(p, "Próg skrzynki: " + n.need + ". Shift+R zdejmuje hasło.", "Chest target: " + n.need + ". Shift+R removes the password.");
            return true;
        }
        if (k != null && k.in.contains(me)) { g.tell(p, "Masz już dostęp do tej skrzynki.", "You can already open this chest."); return true; }
        String[] no = g.notReady(p);
        if (no != null) { g.tell(p, no[0], no[1]); return true; }
        if (k == null) {
            g.tell(p, "Zakładasz hasło: Twój wynik będzie progiem dla innych.", "Setting a password: your score becomes the target for others.");
            g.solo(p, TYPE, Battle.Mode.LOCK, 1, b -> b.end = o -> {
                if (o.result < 0 || lock(l, at) != null) return;
                Lock n = new Lock();
                n.owner = me;
                n.name = o.names.getFirst();
                n.need = o.total(0);
                set(l, at, n);
                l.playSound(null, at, SoundEvents.IRON_DOOR_CLOSE, SoundSource.BLOCKS, 1, 1.4f);
                ServerPlayer x = g.player(UUID.fromString(me));
                if (x != null) g.tell(x, "Skrzynka zamknięta, próg " + n.need + ". [R] na niej obniża próg, Shift+R zdejmuje hasło.", "Chest locked, target " + n.need + ". [R] on it lowers the target, Shift+R removes the password.");
            });
            return true;
        }
        g.solo(p, TYPE, Battle.Mode.CHEST, k.need, b -> b.end = o -> {
            Lock c = lock(l, at);
            if (o.result < 0 || c == null) return;
            Lock n = GSON.fromJson(GSON.toJson(c), Lock.class);
            n.in.add(me);
            set(l, at, n);
            l.playSound(null, at, SoundEvents.IRON_DOOR_OPEN, SoundSource.BLOCKS, 1, 1.4f);
        });
        return true;
    }

    void clear(ServerPlayer p) {
        if (p.pick(6, 1, false) instanceof net.minecraft.world.phys.BlockHitResult h && !parts(p.level(), h.getBlockPos()).isEmpty()) { set(p.level(), h.getBlockPos(), null); g.tell(p, "Hasło zdjęte.", "Password removed."); }
        else g.tell(p, "Spójrz najpierw na skrzynkę.", "Look at a chest first.");
    }
}
