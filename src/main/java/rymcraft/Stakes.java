package rymcraft;

import java.util.*;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.ai.attributes.*;
import net.minecraft.world.item.ItemStack;

/** Bitwy o serca albo przedmioty z ręki. Obaj muszą się zgodzić, a stawka czeka u sędziego do ogłoszenia wyniku. */
final class Stakes {
    static final int MAX = 3, WAIT = 30 * 20; // pół minuty na ewentualną zmianę wyniku
    private static final Identifier ID = Identifier.fromNamespaceAndPath("rymcraft", "hearts");
    private final Game g;
    Stakes(Game g) { this.g = g; }

    /** Ustawia graczowi tyle serc, ile wynika z jego wygranych i przegranych. */
    void hearts(ServerPlayer p) {
        AttributeInstance a = p.getAttribute(Attributes.MAX_HEALTH);
        int h = g.rules.stakes() ? g.data(p).hearts : 0;
        if (h == 0) a.removeModifier(ID); else a.addOrReplacePermanentModifier(new AttributeModifier(ID, h * 2, AttributeModifier.Operation.ADD_VALUE));
        if (p.getHealth() > p.getMaxHealth()) p.setHealth(p.getMaxHealth());
    }

    /** give = co stawia wyzywający, take = o co gra z drugiej strony: serce albo to, co gracz trzyma w ręce. */
    void challenge(ServerPlayer p, ServerPlayer o, boolean giveItem, boolean takeItem) {
        if (!g.rules.stakes()) { g.tell(p, "Bitwy o stawkę są wyłączone.", "Stake battles are off."); return; }
        if (o == null || o == p) { g.tell(p, "Wybierz innego gracza.", "Pick another player."); return; }
        for (ServerPlayer x : List.of(p, o)) { String[] no = g.notReady(x); if (no != null) { g.tell(p, no[0], no[1]); return; } }
        ItemStack mine = giveItem ? p.getMainHandItem().copy() : ItemStack.EMPTY, his = takeItem ? o.getMainHandItem().copy() : ItemStack.EMPTY;
        if (giveItem && mine.isEmpty()) { g.tell(p, "Weź do ręki to, co stawiasz.", "Hold the item you are putting up."); return; }
        if (takeItem && his.isEmpty()) { g.tell(p, Game.name(o) + " nic nie trzyma w ręce.", Game.name(o) + " isn't holding anything."); return; }
        if (!hearty(p, p, o, giveItem) || !hearty(p, o, p, takeItem)) return;
        String a = giveItem ? label(mine) : "", b = takeItem ? label(his) : "";
        BlockTypes.Type t = BlockTypes.of("stake", 1, "Stawka", "Stake", "serc krew honor stawk ryzyk heart blood honor stake risk", "totem_of_undying", "stawk");
        UUID pu = p.getUUID(), ou = o.getUUID();
        String pl = " stawia: " + (giveItem ? a : "serce") + ", chce: " + (takeItem ? b : "Twoje serce") + ".", en = " puts up " + (giveItem ? a : "a heart") + ", wants " + (takeItem ? b : "your heart") + ".";
        if (g.ask(p, o, t, pl, en, "Zwycięzca bierze wszystko.", "The winner takes it all.", () -> accept(pu, ou, t, mine, his))) g.tell(p, "Wyzwanie wysłane do: " + Game.name(o) + ".", "Challenge sent to " + Game.name(o) + ".");
    }

    /** Czy serce w ogóle da się przenieść: nikt nie schodzi poniżej -3 ani nie ma więcej niż +3. */
    private boolean hearty(ServerPlayer tell, ServerPlayer from, ServerPlayer to, boolean item) {
        if (item) return true;
        if (g.data(from).hearts <= -MAX) { g.tell(tell, Game.name(from) + " ma już -" + MAX + " serca, więcej nie można.", Game.name(from) + " already lost " + MAX + " hearts, that's the limit."); return false; }
        if (g.data(to).hearts >= MAX) { g.tell(tell, Game.name(to) + " ma już +" + MAX + " serca, więcej nie można.", Game.name(to) + " already has +" + MAX + " hearts, that's the limit."); return false; }
        return true;
    }

    private void accept(UUID pu, UUID ou, BlockTypes.Type t, ItemStack mine, ItemStack his) {
        ServerPlayer p = g.player(pu), o = g.player(ou);
        if (p == null || o == null) return;
        if (!holds(p, mine) || !holds(o, his)) { for (ServerPlayer x : List.of(p, o)) g.tell(x, "Ktoś nie trzyma już w ręce tego, co stawiał. Wyzwanie przepada.", "Someone is no longer holding their stake. The challenge is off."); return; }
        g.pair(pu, ou, t, Battle.Mode.STAKE, false, b -> {
            if (!mine.isEmpty()) p.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            if (!his.isEmpty()) o.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            b.undo = () -> { back(pu, mine); back(ou, his); };
            b.end = x -> {
                if (x.result < 0) { back(pu, mine); back(ou, his); return; }
                UUID win = x.who.get(x.result), lose = x.who.get(1 - x.result);
                back(win, mine);
                back(win, his);
                if ((x.result == 0 ? his : mine).isEmpty()) { // przegrany stawiał serce
                    g.players.get(lose).hearts--;
                    g.players.get(win).hearts++;
                    for (UUID u : x.who) if (g.player(u) != null) hearts(g.player(u));
                }
                g.tellAll(x.names.get(x.result) + " zgarnia stawkę.", x.names.get(x.result) + " takes the stake.");
            };
        });
    }
    /** Nazwa przedmiotu idzie jako klucz w znacznikach, żeby każdy zobaczył ją w swoim języku. */
    private static String label(ItemStack s) { return s.getCount() + "x " + (s.has(net.minecraft.core.component.DataComponents.CUSTOM_NAME) ? s.getHoverName().getString() : "\u0001" + s.getItem().getDescriptionId() + "\u0001"); }
    private static boolean holds(ServerPlayer p, ItemStack s) { return s.isEmpty() || ItemStack.matches(p.getMainHandItem(), s); }
    private void back(UUID u, ItemStack s) { ServerPlayer p = g.player(u); if (p != null && !s.isEmpty()) Game.give(p, s.copy()); }
}
