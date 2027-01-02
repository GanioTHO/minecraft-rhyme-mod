package rymcraft;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.*;
import net.fabricmc.fabric.api.event.player.*;
import net.fabricmc.fabric.api.networking.v1.*;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.minecraft.commands.*;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.server.level.*;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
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

    /** Komenda testowa z opcjonalnym graczem na końcu; bez niego dotyczy wpisującego. */
    private static LiteralArgumentBuilder<CommandSourceStack> who(LiteralArgumentBuilder<CommandSourceStack> c, String op, String id) {
        return c.executes(x -> { game.test(x.getSource().getPlayerOrException(), op, id, null); return 1; })
            .then(Commands.argument("gracz", EntityArgument.player()).executes(x -> { game.test(x.getSource().getPlayerOrException(), op, id, EntityArgument.getPlayer(x, "gracz")); return 1; }));
    }

    @Override public void onInitialize() {
        PayloadTypeRegistry.clientboundPlay().register(Msg.TYPE, Msg.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(Msg.TYPE, Msg.CODEC);
        PayloadTypeRegistry.clientboundPlay().registerLarge(Clip.TYPE, Clip.CODEC, Clip.MAX + 100);
        PayloadTypeRegistry.serverboundPlay().registerLarge(Clip.TYPE, Clip.CODEC, Clip.MAX + 100);
        Placed.init();
        ServerPlayNetworking.registerGlobalReceiver(Clip.TYPE, (c, ctx) -> { if (game != null) game.clip(ctx.player(), c); });
        ServerPlayNetworking.registerGlobalReceiver(Msg.TYPE, (m, ctx) -> { if (game != null) game.receive(ctx.player(), m); });

        ServerLifecycleEvents.SERVER_STARTED.register(s -> game = new Game(s));
        ServerLifecycleEvents.SERVER_STOPPING.register(s -> { if (game != null) game.save(); game = null; });
        ServerTickEvents.END_SERVER_TICK.register(s -> { if (game != null) game.tick(); });
        ServerPlayConnectionEvents.JOIN.register((h, sender, s) -> { if (game != null) game.sync(h.player); });
        ServerPlayConnectionEvents.DISCONNECT.register((h, s) -> { if (game != null) game.left(h.player); });

        AttackBlockCallback.EVENT.register((p, level, hand, pos, dir) -> {
            if (p instanceof ServerPlayer sp && game != null && !game.mayBreak(sp, level.getBlockState(pos), true)) return InteractionResult.FAIL;
            return InteractionResult.PASS;
        });
        PlayerBlockBreakEvents.BEFORE.register((level, p, pos, state, be) -> !(p instanceof ServerPlayer sp) || game == null || game.mayBreak(sp, state, false));
        PlayerBlockBreakEvents.AFTER.register((level, p, pos, state, be) -> { if (p instanceof ServerPlayer sp && game != null && level instanceof ServerLevel l) game.broken(sp, l, pos, state, be); });

        CommandRegistrationCallback.EVENT.register((d, access, env) -> {
            for (String n : new String[]{"rymuj", "rap"}) {
                var cmd = Commands.literal(n).executes(c -> { game.start(c.getSource().getPlayerOrException(), null); return 1; });
                for (String id : BlockTypes.ALL.keySet()) cmd.then(Commands.literal(id).executes(c -> { game.start(c.getSource().getPlayerOrException(), id); return 1; }));
                d.register(cmd);
            }
            for (String n : new String[]{"kontestuj", "contest"}) d.register(Commands.literal(n)
                .executes(c -> { game.contest(c.getSource().getPlayerOrException()); return 1; }));
            for (String n : new String[]{"rewanz", "rematch"}) d.register(Commands.literal(n)
                .executes(c -> { game.rematch(c.getSource().getPlayerOrException(), null); return 1; }));
            for (String n : new String[]{"wynik", "verdict"}) { // 1, 2... = numer zwycięzcy, 0 = nikt
                var cmd = Commands.literal(n);
                for (int i = 0; i <= 9; i++) { int r = i - 1; cmd.then(Commands.literal(String.valueOf(i)).executes(c -> { game.verdict(c.getSource().getPlayerOrException(), r); return 1; })); }
                d.register(cmd);
            }
            for (String n : new String[]{"rymtest", "raptest"}) { // tylko host i op, pilnuje tego Game.test
                var cmd = Commands.literal(n);
                String[][] ops = {{"odblokuj", "unlock"}, {"zablokuj", "lock"}, {"bitwa", "battle"}};
                for (String[] op : ops) {
                    var o = Commands.literal(n.equals("rymtest") ? op[0] : op[1]);
                    for (String id : BlockTypes.ALL.keySet()) o.then(who(Commands.literal(id), op[1], id));
                    if (!op[1].equals("battle")) o.then(who(Commands.literal(n.equals("rymtest") ? "wszystko" : "all"), op[1], "all"));
                    cmd.then(o);
                }
                cmd.then(who(Commands.literal("cooldown"), "cooldown", "all"));
                cmd.then(who(Commands.literal(n.equals("rymtest") ? "wygrywa" : "win"), "win", "all"));
                cmd.then(who(Commands.literal(n.equals("rymtest") ? "przerwij" : "cancel"), "cancel", "all"));
                d.register(cmd);
            }
        });
    }
}
