package rymcraft;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.*;
import net.fabricmc.fabric.api.event.player.*;
import net.fabricmc.fabric.api.networking.v1.*;
import net.minecraft.commands.Commands;
import net.minecraft.server.level.ServerPlayer;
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

    @Override public void onInitialize() {
        PayloadTypeRegistry.clientboundPlay().register(Msg.TYPE, Msg.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(Msg.TYPE, Msg.CODEC);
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

        CommandRegistrationCallback.EVENT.register((d, access, env) -> {
            for (String n : new String[]{"rymuj", "rap"}) {
                var cmd = Commands.literal(n).executes(c -> { game.start(c.getSource().getPlayerOrException(), null); return 1; });
                for (String id : BlockTypes.ALL.keySet()) cmd.then(Commands.literal(id).executes(c -> { game.start(c.getSource().getPlayerOrException(), id); return 1; }));
                d.register(cmd);
            }
            for (String n : new String[]{"kontestuj", "contest"}) d.register(Commands.literal(n)
                .executes(c -> { game.contest(c.getSource().getPlayerOrException()); return 1; }));
        });
    }
}
