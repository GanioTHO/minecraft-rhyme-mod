package rymcraft;

import java.util.*;
import java.util.concurrent.CompletableFuture;
import net.minecraft.server.level.ServerPlayer;
import rymcraft.core.Judge;

/** Jedna trwająca bitwa: kto nawija, w jakiej kolejności i na jakim bicie. */
class Battle {
    /** OPEN = można dołączyć, VS = ekran powitalny, THINK = wymyślanie, RAP = ktoś nawija, GAP = zmiana, JUDGE = czekamy na oceny. */
    enum Phase { OPEN, VS, THINK, RAP, GAP, JUDGE }

    /** Jedna czwórka jednego gracza. Tekst przychodzi później niż koniec nagrania, bo Whisper liczy w tle. */
    static class Turn {
        final int who, round;
        final CompletableFuture<Judge.Take> take = new CompletableFuture<>();
        CompletableFuture<Judge.Score> score;
        Turn(int who, int round) { this.who = who; this.round = round; }
    }

    final int no, seed;
    final BlockTypes.Type type;
    final boolean rematch, needWord, giveRhyme;
    final List<ServerPlayer> rappers = new ArrayList<>();
    final Set<UUID> rivals = new HashSet<>(); // kto może jeszcze dołączyć
    final List<Turn> turns = new ArrayList<>();
    Phase phase = Phase.OPEN;
    int timer, turn = -1, beat, bpm, rounds = 1, forced = -1; // forced: zwycięzca narzucony narzędziem testowym

    Battle(int no, BlockTypes.Type type, boolean rematch, Rules r) {
        this.no = no;
        this.type = type;
        this.rematch = rematch;
        seed = new Random().nextInt(1 << 20);
        needWord = r.needWord;
        giveRhyme = r.giveRhyme;
    }

    int index(ServerPlayer p) { // po śmierci gracz to nowy obiekt, więc porównujemy UUID
        for (int i = 0; i < rappers.size(); i++) if (rappers.get(i).getUUID().equals(p.getUUID())) return i;
        return -1;
    }
    boolean has(ServerPlayer p) { return index(p) >= 0; }
    Turn now() { return turns.get(turn); }
}

/** Zakończona bitwa. Pamięta stan sprzed wyniku, więc wynik da się zmienić ręcznie. */
class Outcome {
    int no, need, beat, bpm, seed, result; // result: numer zwycięzcy albo -1
    long at;
    BlockTypes.Type type;
    boolean rematch, changed;
    final List<UUID> who = new ArrayList<>();
    final List<String> names = new ArrayList<>();
    final List<com.google.gson.JsonObject> rows = new ArrayList<>();
    final List<PlayerData.State> before = new ArrayList<>();
    final List<PlayerData.Stats> stats = new ArrayList<>();
    final Map<UUID, Integer> votes = new HashMap<>(); // kto za jaką zmianą
}
