package rymcraft;

import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import rymcraft.core.Judge;

/** Jedna trwająca bitwa: kto nawija, w jakiej kolejności i na jakim bicie. */
class Battle {
    /** O co gramy. BLOCK to także wymiary, LOCK = zakładanie hasła na swoją skrzynkę, CHEST = łamanie cudzej. */
    enum Mode { BLOCK, MOB, BOSS, MEETUP, CHEST, LOCK, STAKE }
    /** OPEN = można dołączyć, VS = ekran powitalny, TALK = nawija mob, THINK = wymyślanie, RAP = ktoś nawija, GAP = zmiana, JUDGE = czekamy na oceny. */
    enum Phase { OPEN, VS, TALK, THINK, RAP, GAP, JUDGE }

    /** Jedna czwórka jednego gracza. Tekst przychodzi później niż koniec nagrania, bo Whisper liczy w tle. */
    static class Turn {
        final int who, round;
        final CompletableFuture<Judge.Take> take = new CompletableFuture<>();
        CompletableFuture<Judge.Score> score;
        com.google.gson.JsonElement words, onsets; // czasy słów i sylab, do późniejszego strojenia oceny
        boolean hit; // boss: ta czwórka już zadziałała
        Turn(int who, int round) { this.who = who; this.round = round; }
    }

    final int no, seed;
    final BlockTypes.Type type;
    final Mode mode;
    final boolean rematch;
    boolean needWord, giveRhyme;
    final List<ServerPlayer> rappers = new ArrayList<>();
    final Set<UUID> rivals = new HashSet<>(); // kto może jeszcze dołączyć
    final Set<UUID> seen = new HashSet<>();   // kto ogląda z bliska
    final List<Turn> turns = new ArrayList<>();
    final Map<Integer, byte[]> clips = new HashMap<>(); // nagrania czwórek, czekają na koniec bitwy
    final Map<UUID, Integer> sheets = new HashMap<>(); // ile Pisanek kto zużył
    Phase phase = Phase.OPEN;
    int timer, turn = -1, beat, bpm, rounds = 1, forced = -1; // forced: zwycięzca narzucony narzędziem testowym
    boolean thought;    // czas na wymyślanie minął już w trakcie czekania na rywali
    int need;           // próg do przebicia w trybach poza blokami
    LivingEntity foe;   // mob albo boss naprzeciwko
    Consumer<Outcome> end = o -> {}; // co wynik zmienia w świecie (poza blokami)
    Runnable undo = () -> {};        // gdy bitwa nie dojdzie do końca

    Battle(int no, BlockTypes.Type type, Mode mode, boolean rematch, Rules r) {
        this.no = no;
        this.type = type;
        this.mode = mode;
        this.rematch = rematch;
        seed = new Random().nextInt(1 << 20);
        needWord = r.needWord && mode != Mode.BOSS && mode != Mode.MEETUP && mode != Mode.STAKE;
        giveRhyme = r.giveRhyme && mode != Mode.BOSS || mode == Mode.MEETUP;
    }

    int index(ServerPlayer p) { // po śmierci gracz to nowy obiekt, więc porównujemy UUID
        for (int i = 0; i < rappers.size(); i++) if (rappers.get(i).getUUID().equals(p.getUUID())) return i;
        return -1;
    }
    boolean has(ServerPlayer p) { return index(p) >= 0; }
    boolean duel() { return rappers.size() > 1 && mode != Mode.BOSS; }
    Turn now() { return turns.get(turn); }
}

/** Zakończona bitwa. Pamięta stan sprzed wyniku, więc wynik da się zmienić. */
class Outcome {
    int no, need, beat, bpm, seed, result; // result: numer zwycięzcy albo -1
    long at;
    BlockTypes.Type type;
    Battle.Mode mode;
    String foe = "";            // rodzaj moba naprzeciwko, gdy walka była z mobem
    boolean rematch, changed;
    boolean late;               // niezaliczona skrzynka: czeka na ewentualną zgodę graczy
    boolean paid;               // stawka albo nagroda wydana, wyniku nie da się już ruszyć
    Consumer<Outcome> end;
    final Set<UUID> sheet = new HashSet<>(); // kto miał całą zwrotkę z Pisanek, tego podane słowo nie obowiązuje
    final Set<UUID> seen = new HashSet<>();
    final List<UUID> who = new ArrayList<>();
    final List<String> names = new ArrayList<>();
    final List<com.google.gson.JsonObject> rows = new ArrayList<>();
    final List<PlayerData.State> before = new ArrayList<>();
    int[] respect;              // ile Respectu dał ten wynik każdemu graczowi
    int counted = -1;           // wynik, który jest teraz w statystykach
    int firstBy = -1;           // kto dzięki tej bitwie był pierwszy na serwerze
    boolean needWord, giveRhyme;
    int[] points;               // punkty każdej czwórki po karach
    final List<Battle.Turn> turns = new ArrayList<>();
    final List<Judge.Take> takes = new ArrayList<>();
    final List<Judge.Score> scores = new ArrayList<>();
    /** Propozycja zmiany, która czeka na zgodę wszystkich. */
    record Plan(String key, String pl, String en, Runnable run, Set<UUID> yes) {}
    Plan plan;
    int total(int i) { return rows.get(i).get("total").getAsInt(); }
}
