package rymcraft;

import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.*;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** 20 ms głosu na żywo (16 kHz mono, µ-law). battle = numer bitwy, a at = miejsce od startu bitu, żeby głos u słuchacza trafił w bit; battle 0 = zwykła rozmowa. */
public record Voice(UUID who, int battle, int at, byte[] audio) implements CustomPacketPayload {
    public static final int FRAME = 320, MAX = FRAME * 2;
    public static final Type<Voice> TYPE = new Type<>(Identifier.fromNamespaceAndPath("rymcraft", "voice"));
    public static final StreamCodec<RegistryFriendlyByteBuf, Voice> CODEC = StreamCodec.composite(UUIDUtil.STREAM_CODEC, Voice::who, ByteBufCodecs.VAR_INT, Voice::battle, ByteBufCodecs.VAR_INT, Voice::at, ByteBufCodecs.byteArray(MAX), Voice::audio, Voice::new);
    @Override public Type<Voice> type() { return TYPE; }
}
