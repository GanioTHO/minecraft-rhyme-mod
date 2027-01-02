package rymcraft;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.*;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** Nagranie jednej czwórki (plik .opus, 48 kHz mono), rozsyłane do wszystkich, żeby dało się odsłuchać cudze. */
public record Clip(int battle, int turn, byte[] audio) implements CustomPacketPayload {
    public static final int MAX = 600_000;
    public static final Type<Clip> TYPE = new Type<>(Identifier.fromNamespaceAndPath("rymcraft", "clip2"));
    public static final StreamCodec<RegistryFriendlyByteBuf, Clip> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Clip::battle, ByteBufCodecs.VAR_INT, Clip::turn, ByteBufCodecs.byteArray(MAX), Clip::audio, Clip::new);
    @Override public Type<Clip> type() { return TYPE; }
}
