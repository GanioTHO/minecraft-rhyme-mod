package rymcraft.client;

import com.google.gson.*;
import java.util.*;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.*;
import net.minecraft.network.chat.Component;
import rymcraft.Msg;
import static rymcraft.client.RhymeClient.*;
import static rymcraft.client.Ui.*;

/** Ustawienia skrzynki na hasło: próg, kto ma dostęp, zakładanie i zdejmowanie hasła. */
final class ChestScreen extends PanelScreen {
    private static JsonObject info;
    private static long at;
    private static Screen over; // okno skrzynki, nad którym jest nasz przycisk
    private int pick;

    private ChestScreen() { super("Rhyme chest"); }

    static void receive(JsonObject o) {
        info = o;
        at = System.nanoTime();
        over = null;
        Minecraft mc = Minecraft.getInstance();
        if (!o.get("show").getAsBoolean()) return;
        if (mc.gui.screen() instanceof ChestScreen s) s.rebuild(); else mc.gui.setScreen(new ChestScreen());
    }

    /** Przycisk nad otwartą skrzynką. */
    static void attach(Screen s) {
        if (!(s instanceof ContainerScreen || s instanceof ShulkerBoxScreen) || info == null || s != over && System.nanoTime() - at > 2_000_000_000L || !info.get("mine").getAsBoolean()) return;
        over = s;
        int high = s instanceof ContainerScreen c ? 114 + c.getMenu().getRowCount() * 18 : 166, x = (s.width - 176) / 2, y = (s.height - high) / 2 - 20;
        Screens.getWidgets(s).add(Button.builder(Component.literal(info.get("locked").getAsBoolean() ? tr("Hasło: próg ", "Password: target ") + info.get("need").getAsInt() : tr("Hasło na rymy...", "Rhyme password...")), b -> {
            Minecraft mc = Minecraft.getInstance();
            mc.player.closeContainer();
            mc.gui.setScreen(new ChestScreen());
        }).bounds(x + 56, Math.max(2, y), 120, 18).build());
    }

    private static void op(String op, String who) { send(Msg.of("chest", "op", op, "x", info.get("x").getAsInt(), "y", info.get("y").getAsInt(), "z", info.get("z").getAsInt(), "who", who)); }

    @Override protected void init() {
        begin();
        frame(300, info.get("locked").getAsBoolean() ? 184 : 122);
        int l = x0 + 8, wide = w - 16, half = (wide - 4) / 2;
        boolean locked = info.get("locked").getAsBoolean();
        int cost = info.get("cost").getAsInt(), free = info.get("free").getAsInt();
        if (!locked) {
            tip("Nawijasz czwórkę, a jej wynik zostaje progiem dla innych. Koszt wraca, gdy ktoś otworzy skrzynkę.", "You rap one verse and its score becomes the target for others. The cost comes back when someone opens the chest.");
            button(l, top + 92, wide, () -> tr("Załóż hasło: nawiń czwórkę", "Set a password: rap a verse") + (cost > 0 ? " (" + cost + " Respect)" : ""), () -> { onClose(); op("set", ""); }).active = free >= cost;
        } else {
            tip("Nawijasz jeszcze raz. Liczy się tylko lepszy wynik, próg nigdy nie spada. Nic nie kosztuje.", "Rap again. Only a better score counts, the target never drops. It is free.");
            button(l, top + 50, half, () -> tr("Podbij próg", "Raise the target"), () -> { onClose(); op("again", ""); });
            tip("Każdy będzie mógł otworzyć i rozbić skrzynkę. Zapłacony Respect nie wraca.", "Anyone will be able to open and break the chest. The Respect you paid is not returned.");
            button(l + half + 4, top + 50, half, () -> tr("Zdejmij hasło", "Remove the password"), () -> { onClose(); op("off", ""); });
            Set<String> in = new HashSet<>();
            info.getAsJsonArray("in").forEach(e -> in.add(e.getAsJsonObject().get("uuid").getAsString()));
            List<String> names = new ArrayList<>(), ids = new ArrayList<>();
            minecraft.getConnection().getOnlinePlayers().stream().filter(p -> !in.contains(p.getProfile().id().toString()) && !me(p.getProfile().id().toString())).sorted(Comparator.comparing(p -> p.getProfile().name())).forEach(p -> { names.add(p.getProfile().name()); ids.add(p.getProfile().id().toString()); });
            pick = Math.clamp(pick, 0, Math.max(0, names.size() - 1));
            tip("Wpuszcza gracza bez nawijania.", "Lets a player in without rapping.");
            select(l, top + 72, half, tr("Gracz: ", "Player: "), names, List.of(pick), false, i -> pick = i).active = !names.isEmpty();
            tip("Daje wybranemu graczowi dostęp do skrzynki.", "Gives the chosen player access to the chest.");
            button(l + half + 4, top + 72, half, () -> tr("Daj dostęp", "Give access"), () -> op("allow", ids.get(pick))).active = !names.isEmpty();
            int i = 0;
            for (JsonElement e : info.getAsJsonArray("in")) {
                if (i == 8) break;
                tip("Zabiera dostęp. Żeby wejść, gracz musi znowu przebić próg.", "Takes access away. To get in, the player has to beat the target again.");
                button(l + i % 2 * (half + 4) + half - 16, top + 108 + i / 2 * 17, 16, () -> "x", () -> op("deny", e.getAsJsonObject().get("uuid").getAsString()));
                i++;
            }
        }
        finish();
    }

    @Override protected void body(GuiGraphicsExtractor g) {
        int l = x0 + 8, wide = w - 16, half = (wide - 4) / 2;
        boolean locked = info.get("locked").getAsBoolean();
        big(g, "minecraft:chest", l, top + 8, 2);
        text(g, font, locked ? tr("Zamknięta Twoją zwrotką", "Locked with your verse") : tr("Skrzynka bez hasła", "A chest with no password"), l + 42, top + 11, TEXT);
        text(g, font, locked ? tr("Próg do przebicia: ", "Target to beat: ") + info.get("need").getAsInt() : tr("Otworzy ją każdy.", "Anyone can open it."), l + 42, top + 23, ACC);
        if (locked && info.get("paid").getAsInt() > 0) text(g, font, tr("Gdy ktoś ją otworzy, wraca ", "When someone opens it you get ") + info.get("paid").getAsInt() + tr(" Respectu", " Respect back"), l + 42, top + 35, DIM);
        if (!locked) {
            int y = top + 48;
            for (String s : wrap(font, tr("Zamkniętej skrzynki nie da się rozbić ani wysadzić. Kto chce ją otworzyć, musi przebić Twój wynik.", "A locked chest can't be broken or blown up. To open it others must beat your score."), wide)) { text(g, font, s, l, y, DIM); y += 10; }
            text(g, font, tr("Wolny Respect: ", "Respect to spend: ") + info.get("free").getAsInt(), l, top + 78, info.get("free").getAsInt() >= info.get("cost").getAsInt() ? GREEN : RED);
            return;
        }
        text(g, font, info.getAsJsonArray("in").isEmpty() ? tr("Nikt poza Tobą nie ma dostępu.", "Nobody but you has access.") : tr("Mają dostęp:", "Have access:"), l, top + 96, DIM);
        int i = 0;
        for (JsonElement e : info.getAsJsonArray("in")) {
            if (i == 8) break;
            JsonObject o = e.getAsJsonObject();
            int x = l + i % 2 * (half + 4), y = top + 110 + i / 2 * 17;
            face(g, o.get("uuid").getAsString(), x + 2, y, 12, FILL);
            text(g, font, cut(font, o.get("name").getAsString(), half - 40), x + 19, y + 2, TEXT);
            i++;
        }
    }
    @Override public boolean isPauseScreen() { return false; }
}
