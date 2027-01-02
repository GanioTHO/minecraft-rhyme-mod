package rymcraft;

import java.util.*;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.*;

/** Respect, tytuły i ranking. Respectu nie traci się nigdy, a na drzewko idzie jego niewydana część. */
public final class Ranks {
    static final int[] LEVELS = {0, 25, 75, 150, 300, 500, 800};
    public static final String[] PL = {"Świeżak", "Uliczny grajek", "Raper z osiedla", "Freestylowiec", "Mistrz ceremonii", "Legenda sceny", "Król rymu"},
        EN = {"Rookie", "Street rapper", "Block MC", "Freestyler", "Master of ceremonies", "Scene legend", "King of rhyme"};
    private static final int WEAK = 40; // słabsza zwrotka nie daje Respectu

    private final Game g;
    Ranks(Game g) { this.g = g; }

    public static int level(int respect) { int l = 0; while (l + 1 < LEVELS.length && respect >= LEVELS[l + 1]) l++; return l; }
    public static String title(int level, String lang) { return (lang.equals("en") ? EN : PL)[level]; }
    /** Ile brakuje do następnego tytułu, 0 na szczycie. */
    public static int next(int respect) { int l = level(respect); return l + 1 == LEVELS.length ? 0 : LEVELS[l + 1] - respect; }

    /** Ile Respectu daje wygrana gracza i: najwięcej za ludzi, mniej za moby, trochę raz za typ bloku. */
    int gain(Outcome o, int i) { return base(o, i) * (o.firstBy == i ? g.rules.firstBonus : 1); }
    private int base(Outcome o, int i) {
        int total = o.total(i);
        if (total < WEAK) return 0;
        PlayerData me = g.players.get(o.who.get(i));
        double v = 0;
        if (o.mode == Battle.Mode.BLOCK && !o.before.get(i).unlocked && !o.before.get(i).paid) v += 2 + o.type.tier() * 2;
        if (o.who.size() == 1) return (int) Math.round(v + switch (o.mode) { case MOB -> 8 + (total - WEAK) / 10.0; case CHEST -> 5; case MEETUP -> 10; default -> 0; });
        List<Double> rivals = new ArrayList<>();
        for (UUID u : o.who) {
            if (u.equals(o.who.get(i))) continue;
            double one = 10 + (total - WEAK) / 4.0;
            if (g.players.get(u).stats.respect > me.stats.respect) one *= 1.5; // mocniejszy rywal
            rivals.add(one / (1 + me.beaten.getOrDefault(u.toString(), 0))); // za tego samego coraz mniej
        }
        rivals.sort(Comparator.reverseOrder());
        for (int k = 0; k < Math.min(3, rivals.size()); k++) v += rivals.get(k);
        return (int) Math.round(v);
    }

    private List<Map.Entry<UUID, PlayerData>> sorted() {
        return g.players.entrySet().stream().filter(e -> e.getValue().stats.respect > 0).sorted(Comparator.comparingInt(e -> -e.getValue().stats.respect)).toList();
    }

    /** Miejsce na podium 1..3 albo 0. */
    int top(UUID u) {
        if (!g.rules.ranks()) return 0;
        List<Map.Entry<UUID, PlayerData>> l = sorted();
        for (int i = 0; i < Math.min(3, l.size()); i++) if (l.get(i).getKey().equals(u)) return i + 1;
        return 0;
    }

    /** Ranking dla klienta: najlepsi i wszyscy, którzy są na serwerze (dla tytułów nad głową). */
    List<Object> table() {
        List<Object> r = new ArrayList<>();
        if (!g.rules.ranks()) return r;
        List<Map.Entry<UUID, PlayerData>> l = sorted();
        for (int i = 0; i < l.size(); i++) if (i < 10 || g.player(l.get(i).getKey()) != null) r.add(row(l.get(i).getKey(), l.get(i).getValue(), i < 3 ? i + 1 : 0));
        for (var p : g.online()) if (g.data(p).stats.respect == 0) r.add(row(p.getUUID(), g.data(p), 0));
        return r;
    }
    private static Object row(UUID u, PlayerData d, int top) { return Map.of("uuid", u.toString(), "name", d.name, "respect", d.stats.respect, "level", level(d.stats.respect), "top", top); }

    /** "Freestylowiec Nick TOP1", kolor tylko dla podium. color = nadpisuje kolor pierwszego miejsca, żeby mógł pulsować. */
    public static Component nick(Component base, int level, int top, String lang, int gold) {
        MutableComponent m = Component.empty().append(Component.literal(title(level, lang) + " ").withStyle(top == 0 ? ChatFormatting.GRAY : ChatFormatting.RESET)).append(base);
        if (top > 0) m.append(Component.literal(" TOP" + top).withStyle(ChatFormatting.BOLD));
        return top == 0 ? m : m.withStyle(s -> s.withColor(top == 1 ? gold : top == 2 ? 0x9DB8F2 : 0xFF8A63));
    }

    Component nick(net.minecraft.server.level.ServerPlayer p, Component base) {
        if (!g.rules.ranks()) return base;
        return nick(base, level(g.data(p).stats.respect), top(p.getUUID()), g.ui(p), 0xFFC83D);
    }
}
