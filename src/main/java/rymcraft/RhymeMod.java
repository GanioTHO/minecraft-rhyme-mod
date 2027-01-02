package rymcraft;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.entity.event.v1.*;
import net.fabricmc.fabric.api.event.lifecycle.v1.*;
import net.fabricmc.fabric.api.event.player.*;
import net.fabricmc.fabric.api.networking.v1.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import java.util.function.Predicate;
import org.slf4j.*;

public class RhymeMod implements ModInitializer {
    public static final Logger LOG = LoggerFactory.getLogger("rymcraft");
    /** Istnieje tylko, gdy działa serwer (także ten wbudowany w singla/LAN). */
    public static volatile Game game;

    /** U gracza ustawiane przez klienta: czy ten blok jest dla niego zablokowany. */
    public static Predicate<BlockState> clientLocked = s -> false;

    public static boolean locked(Player p, BlockState s) {
        if (p.isCreative()) return false;
        if (p instanceof ServerPlayer sp) { Game g = game; return g != null && !g.mayBreak(sp, s, false); }
        return clientLocked.test(s);
    }

    /** Dopisek z tytułem do nicku u klienta; na serwerze liczy go Ranks. */
    public static java.util.function.BiFunction<Player, Component, Component> clientNick = (p, c) -> c;
    public static Component nick(Player p, Component c) {
        if (p instanceof ServerPlayer sp) { Game g = game; return g == null || sp.connection == null ? c : g.ranks.nick(sp, c); }
        return clientNick.apply(p, c);
    }

    public static void aggro(net.minecraft.world.entity.Mob m, ServerPlayer p) { game.mobs.aggro(m, p); }
    public static boolean inTree(ItemStack s) { return game != null && game.tree.has(s); }
    public static boolean mayCraft(ServerPlayer p, ItemStack s) { return game == null || game.tree.mayCraft(p, s); }

    @Override public void onInitialize() {
        PayloadTypeRegistry.clientboundPlay().register(Msg.TYPE, Msg.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(Msg.TYPE, Msg.CODEC);
        PayloadTypeRegistry.clientboundPlay().registerLarge(Clip.TYPE, Clip.CODEC, Clip.MAX + 100);
        PayloadTypeRegistry.serverboundPlay().registerLarge(Clip.TYPE, Clip.CODEC, Clip.MAX + 100);
        PayloadTypeRegistry.clientboundPlay().register(Voice.TYPE, Voice.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(Voice.TYPE, Voice.CODEC);
        Placed.init();
        Chests.init();
        ServerPlayNetworking.registerGlobalReceiver(Voice.TYPE, (v, ctx) -> { if (game != null) game.voice(ctx.player(), v); });
        ServerPlayNetworking.registerGlobalReceiver(Clip.TYPE, (c, ctx) -> { if (game != null) game.clip(ctx.player(), c); });
        ServerPlayNetworking.registerGlobalReceiver(Msg.TYPE, (m, ctx) -> { if (game != null) game.receive(ctx.player(), m); });

        ServerLifecycleEvents.SERVER_STARTED.register(s -> game = new Game(s));
        ServerLifecycleEvents.SERVER_STOPPING.register(s -> { if (game != null) game.stop(); game = null; });
        ServerTickEvents.END_SERVER_TICK.register(s -> { if (game != null) game.tick(); });
        ServerPlayConnectionEvents.JOIN.register((h, sender, s) -> { if (game != null) game.joined(h.player); });
        ServerPlayConnectionEvents.DISCONNECT.register((h, s) -> { if (game != null) game.left(h.player); });

        AttackBlockCallback.EVENT.register((p, level, hand, pos, dir) -> {
            if (p instanceof ServerPlayer sp && game != null && (!game.meetups.may(sp, pos) || !game.mayBreak(sp, level.getBlockState(pos), true) || !game.chests.may(sp, pos, true))) return InteractionResult.FAIL;
            return InteractionResult.PASS;
        });
        PlayerBlockBreakEvents.BEFORE.register((level, p, pos, state, be) -> !(p instanceof ServerPlayer sp) || game == null || game.meetups.may(sp, pos) && game.mayBreak(sp, state, false) && game.chests.may(sp, pos, true));
        PlayerBlockBreakEvents.AFTER.register((level, p, pos, state, be) -> { if (p instanceof ServerPlayer sp && game != null && level instanceof ServerLevel l) game.broken(sp, l, pos, state, be); });

        ServerLivingEntityEvents.ALLOW_DAMAGE.register((e, src, v) -> game == null || (e instanceof Player w ? game.meetups.mayHurt(w, src) && game.bosses.mayHurt(e, src) : game.mobs.mayHurt(e, src)));
        ServerLivingEntityEvents.ALLOW_DEATH.register((e, src, v) -> game == null || !(e instanceof ServerPlayer p) || game.bosses.mayDie(p));
        ServerPlayerEvents.AFTER_RESPAWN.register((old, p, alive) -> { if (game != null) game.stakes.hearts(p); });
        ServerEntityEvents.ENTITY_LOAD.register((e, l) -> { if (game != null) { game.mobs.loaded(e); game.bosses.loaded(e); } });
        ServerEntityLevelChangeEvents.AFTER_PLAYER_CHANGE_LEVEL.register((p, from, to) -> {
            if (game != null) game.run.event(to.dimension() == Level.NETHER ? "dim:nether" : to.dimension() == Level.END ? "dim:end" : "", Game.name(p));
        });
        UseBlockCallback.EVENT.register((p, l, hand, hit) -> {
            boolean creeper = Items.kind(p.getItemInHand(hand)).equals(Items.CREEPER);
            if (!(p instanceof ServerPlayer sp)) return creeper ? InteractionResult.SUCCESS : InteractionResult.PASS; // głowy nie stawiamy
            if (game == null) return InteractionResult.PASS;
            if (creeper) return use(sp, p.getItemInHand(hand));
            if (!game.meetups.may(sp, hit.getBlockPos()) || !game.meetups.may(sp, hit.getBlockPos().relative(hit.getDirection()))) { sp.inventoryMenu.sendAllDataToRemote(); return InteractionResult.FAIL; }
            if (!game.chests.may(sp, hit.getBlockPos(), false)) return InteractionResult.FAIL;
            game.chests.opened(sp, hit.getBlockPos());
            return InteractionResult.PASS;
        });
        UseItemCallback.EVENT.register((p, l, hand) -> {
            if (p instanceof ServerPlayer sp && game != null && p.getItemInHand(hand).getItem() instanceof BucketItem && p.pick(6, 1, false) instanceof BlockHitResult h && (!game.meetups.may(sp, h.getBlockPos()) || !game.meetups.may(sp, h.getBlockPos().relative(h.getDirection())))) {
                sp.inventoryMenu.sendAllDataToRemote();
                return InteractionResult.FAIL;
            }
            if (Items.kind(p.getItemInHand(hand)).isEmpty()) return InteractionResult.PASS;
            return p instanceof ServerPlayer sp && game != null ? use(sp, p.getItemInHand(hand)) : InteractionResult.SUCCESS;
        });
    }

    private static InteractionResult use(ServerPlayer p, ItemStack s) {
        if (!game.mobs.throwIt(p, s) && Items.kind(s).equals(Items.NOTE)) game.note(p, s);
        p.inventoryMenu.sendAllDataToRemote(); // klient mógł sam przewidzieć coś innego
        return InteractionResult.SUCCESS_SERVER;
    }
}
