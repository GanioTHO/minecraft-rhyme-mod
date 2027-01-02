package rymcraft;

import java.util.*;

/** Zapisany stan gracza w świecie. */
public class PlayerData {
    /** Jeden typ bloku u jednego gracza. */
    static class State {
        boolean unlocked, contested; // contested: był już pojedynek o ten typ, potem tylko solo
        boolean solo;                // ostatnia porażka była solo, więc cooldown jest krótszy
        boolean x2, cd2;             // obroniony w rewanżu = podwójny drop; przegrany rewanż = podwójny cooldown
        Long lostAt;                 // czas świata przegranej; cooldown liczony z bieżących zasad
        int fails;                   // nieudane próby solo, każda obniża próg o 10%
        boolean paid;                // Respect za ten typ już wpadł
        String lostTo;               // UUID zwycięzcy, któremu można rzucić rewanż

        State copy() {
            State s = new State();
            s.unlocked = unlocked; s.contested = contested; s.x2 = x2; s.cd2 = cd2; s.lostAt = lostAt; s.fails = fails; s.lostTo = lostTo; s.paid = paid; s.solo = solo;
            return s;
        }
        void unlock() { unlocked = true; lostAt = null; cd2 = solo = false; lostTo = null; }
    }

    public static class Stats {
        public int duels, duelWins, solos, soloWins, verses, best;
        public long sum;
        public String bestBlock = "";
        public List<String> bestLines = List.of();
        /** Respect zebrany przez całą grę i ta część, która poszła na drzewko. Ranking patrzy tylko na zebrany. */
        public int respect, spent;
        public int mobs, bosses, meetups;
    }

    private static final State NONE = new State();

    String name = "";
    Map<String, State> types = new TreeMap<>();
    Stats stats = new Stats();
    boolean admin;
    /** Nie udostępnia nawijek. Działa tylko, gdy serwer zostawia ten wybór graczom. */
    boolean noShare;
    /** Kiedy gracz wszedł na serwer pierwszy raz; starszych bitew nie widzi. */
    long joined;
    /** Ile razy pokonany został dany gracz; każda kolejna wygrana z nim daje mniej Respectu. */
    Map<String, Integer> beaten = new TreeMap<>();
    /** Ile razy gracz pokonał danego bossa; każdy kolejny raz daje mniej Respectu. */
    Map<String, Integer> slain = new TreeMap<>();
    /** Skąd gracz trafił na arenę bossa; puste poza walką. */
    Arena.Home home;
    /** Odblokowane pola drzewka i darmowe wybory z ustawek. */
    Set<String> tree = new TreeSet<>();
    int picks;
    /** Serca zdobyte (+) albo stracone (-) w bitwach o stawkę. */
    int hearts;
    /** Typy, które ten gracz zdobył jako pierwszy na serwerze. */
    Set<String> firsts = new TreeSet<>();
    // zapis z wersji do 0.3.0, przenoszony przy wczytaniu
    private Set<String> unlocked, contested;
    private Map<String, Long> lostAt;
    private Map<String, Integer> fails;

    State at(String id) { return types.computeIfAbsent(id, k -> new State()); }
    State peek(String id) { return types.getOrDefault(id, NONE); }

    void migrate() {
        if (joined == 0) joined = 1; // grał tu przed 0.5.0
        if (unlocked != null) for (String id : unlocked) at(id).unlocked = true;
        if (contested != null) for (String id : contested) at(id).contested = true;
        if (lostAt != null) lostAt.forEach((id, t) -> at(id).lostAt = t);
        if (fails != null) fails.forEach((id, n) -> at(id).fails = n);
        unlocked = contested = null;
        lostAt = null;
        fails = null;
    }
}
