package rymcraft;

import com.mojang.serialization.Codec;
import java.util.*;
import net.fabricmc.fabric.api.attachment.v1.*;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;

/** Pozycje bloków postawionych przez graczy, zapisywane razem z chunkiem. Tylko typy z BlockTypes. */
public final class Placed {
    private static final AttachmentType<Set<Integer>> SET = AttachmentRegistry.createPersistent(Identifier.fromNamespaceAndPath("rymcraft", "placed"),
        Codec.INT.listOf().<Set<Integer>>xmap(HashSet::new, ArrayList::new));

    static void init() {}

    private static int key(BlockPos p) { return p.getX() & 15 | (p.getZ() & 15) << 4 | (p.getY() + 2048) << 8; }

    public static void add(ServerLevel l, BlockPos p, BlockState s) {
        if (BlockTypes.of(s) == null) return;
        LevelChunk c = l.getChunkAt(p);
        Set<Integer> v = c.getAttachedOrElse(SET, null);
        if (v == null) v = new HashSet<>();
        v.add(key(p));
        c.setAttached(SET, v); // samo dodanie do zbioru nie oznaczyłoby chunka do zapisu
    }

    static boolean has(ServerLevel l, BlockPos p) {
        Set<Integer> v = l.getChunkAt(p).getAttachedOrElse(SET, null);
        return v != null && v.contains(key(p));
    }

    /** Zapomina blok i mówi, czy był postawiony ręcznie. */
    static boolean remove(ServerLevel l, BlockPos p) {
        LevelChunk c = l.getChunkAt(p);
        Set<Integer> v = c.getAttachedOrElse(SET, null);
        if (v == null || !v.remove(key(p))) return false;
        c.setAttached(SET, v.isEmpty() ? null : v);
        return true;
    }
}
