package rymcraft;

import com.google.gson.*;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.*;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** Jedyny pakiet moda: mały JSON z polem "t" (rodzaj), w obie strony. */
public record Msg(String json) implements CustomPacketPayload {
    public static final Gson GSON = new Gson();
    public static final Type<Msg> TYPE = new Type<>(Identifier.fromNamespaceAndPath("rymcraft", "msg"));
    public static final StreamCodec<RegistryFriendlyByteBuf, Msg> CODEC = StreamCodec.composite(ByteBufCodecs.STRING_UTF8, Msg::json, Msg::new);

    @Override public Type<Msg> type() { return TYPE; }

    public JsonObject data() { return JsonParser.parseString(json).getAsJsonObject(); }

    /** Msg.of("perform", "bpm", 90, "name", "x") */
    public static Msg of(String t, Object... kv) {
        JsonObject o = new JsonObject();
        o.addProperty("t", t);
        for (int i = 0; i < kv.length; i += 2) o.add((String) kv[i], GSON.toJsonTree(kv[i + 1]));
        return new Msg(o.toString());
    }
}
