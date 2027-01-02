package rymcraft;

import java.util.*;

/** Zapisany stan gracza w świecie. */
public class PlayerData {
    /** Jeden typ bloku u jednego gracza. */
    static class State {
        boolean unlocked, contested; // contested: był już pojedynek o ten typ, potem tylko solo
        boolean x2, cd2;             // obroniony w rewanżu = podwójny drop; przegrany rewanż = podwójny cooldown
        Long lostAt;                 // czas świata przegranej; cooldown liczony z bieżących zasad
        int fails;                   // nieudane próby solo, każda obniża próg o 10%
        String lostTo;               // UUID zwycięzcy, któremu można rzucić rewanż

        State copy() {
            State s = new State();
            s.unlocked = unlocked; s.contested = contested; s.x2 = x2; s.cd2 = cd2; s.lostAt = lostAt; s.fails = fails; s.lostTo = lostTo;
            return s;
        }
        void unlock() { unlocked = true; lostAt = null; cd2 = false; lostTo = null; }
    }

    public static class Stats {
        public int duels, duelWins, solos, soloWins, verses, best;
        public long sum;
        public String bestBlock = "";
        public List<String> bestLines = List.of();

        Stats copy() {
            Stats s = new Stats();
            s.duels = duels; s.duelWins = duelWins; s.solos = solos; s.soloWins = soloWins; s.verses = verses; s.best = best; s.sum = sum; s.bestBlock = bestBlock; s.bestLines = bestLines;
            return s;
        }
    }

    private static final State NONE = new State();

    String name = "";
    Map<String, State> types = new TreeMap<>();
    Stats stats = new Stats();
    // zapis z wersji do 0.3.0, przenoszony przy wczytaniu
    private Set<String> unlocked, contested;
    private Map<String, Long> lostAt;
    private Map<String, Integer> fails;

    State at(String id) { return types.computeIfAbsent(id, k -> new State()); }
    State peek(String id) { return types.getOrDefault(id, NONE); }

    void migrate() {
        if (unlocked != null) for (String id : unlocked) at(id).unlocked = true;
        if (contested != null) for (String id : contested) at(id).contested = true;
        if (lostAt != null) lostAt.forEach((id, t) -> at(id).lostAt = t);
        if (fails != null) fails.forEach((id, n) -> at(id).fails = n);
        unlocked = contested = null;
        lostAt = null;
        fails = null;
    }
}
