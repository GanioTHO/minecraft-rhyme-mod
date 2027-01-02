package rymcraft;

import java.util.*;

/** Zasady serwera. Zmieniane w grze i stosowane od razu, także do trwających cooldownów. */
public class Rules {
    public int[] threshold = {50, 60, 70, 85};
    public int[] cooldown = {60, 120, 180, 300}; // sekundy
    /** Cooldown po nieudanej próbie solo, w procentach tego po przegranej bitwie. */
    public int soloCooldown = 50;
    /** Numery bitów z Beats.ALL, z których losuje się bit na bitwę. Pusta = wszystkie. */
    public List<Integer> beats = new ArrayList<>();
    /** Tempo w BPM, 0 = takie, jakie ma wybrany bit. */
    public int tempo = 0;
    public int contestSeconds = 15;
    /** Czas na wymyślenie wersów, gdy skład jest już znany. */
    public int thinkSeconds = 10;
    /** Ile razy po 4 wersy nawija każdy gracz w pojedynku, na zmianę. Solo to zawsze jedna czwórka. */
    public int rounds = 2;
    /** Trzeba nawinąć nazwę bloku, o który się walczy. */
    public boolean needWord = true;
    /** Mod podaje słowo, które trzeba wpleść w czwórkę. */
    public boolean giveRhyme = false;
    /** Ollama na komputerze hosta: ocenia sens i punchline, gdy działa. Pusty model = pierwszy zainstalowany. */
    public String ollamaUrl = "http://localhost:11434";
    public String ollamaModel = "";

    /** Surowość oceny: 0 łagodna, 1 normalna, 2 surowa. */
    public int strict = 1;
    /** Język rapu całego serwera: rozpoznawanie, ocena i słowa do nawinięcia. */
    public String lang = "pl";
    /** Globalne udostępnianie nawijek: nagrania i teksty każdego trafiają do historii innych. Wyłączone = każdy decyduje sam. */
    public boolean shareAll = true;
    /** Tryb prosty: same bloki i luźne bitwy, wszystko poniżej wyłączone. */
    public boolean simple = false;
    public boolean gates = true, bosses = true, mobs = true, creeper = true, meetups = true, chests = true, stakes = true, notes = true, ranks = true, tree = true;
    /** Głos w grze. Bez tego słychać tylko bity. */
    public boolean voice = true;
    /** Z ilu bloków słychać i widać cudze bitwy oraz rozmowy. */
    public int range = 48;
    /** Ile razy więcej Respectu za coś zrobionego jako pierwszy na serwerze: typ bloku, rodzaj moba, boss. 1 = bez bonusu. */
    public int firstBonus = 2;
    /** Ile pół serc zabiera atak bossa na arenie. 0 = boss tylko nawija. */
    public int bossDamage = 4;
    /** Ile Respectu kosztuje założenie hasła na skrzynkę. Wraca, gdy ktoś ją otworzy. */
    public int chestCost = 10;
    public int bossNeed = 50, mobNeed = 50, mobChance = 3, meetupMinutes = 35, arriveMinutes = 5;

    public boolean gates() { return gates && !simple; }
    public boolean bosses() { return bosses && !simple; }
    public boolean mobs() { return mobs && !simple; }
    public boolean creeper() { return creeper && !simple; }
    public boolean meetups() { return meetups && !simple; }
    public boolean chests() { return chests && !simple; }
    public boolean stakes() { return stakes && !simple; }
    public boolean notes() { return notes && !simple; }
    public boolean ranks() { return ranks && !simple; }
    public boolean tree() { return tree && ranks && !simple; }

    /** Gotowe zestawy: 0 łatwy, 1 normalny, 2 hardkor. Reszty zasad nie rusza. */
    public void preset(int p) {
        threshold = new int[][]{{35, 45, 55, 70}, {50, 60, 70, 85}, {60, 70, 80, 92}}[p].clone();
        cooldown = new int[][]{{30, 60, 90, 150}, {60, 120, 180, 300}, {120, 180, 240, 300}}[p].clone();
        contestSeconds = new int[]{20, 15, 10}[p];
    }

    /** Losowy bit z puli. */
    public int pickBeat() { int n = new Random().nextInt(beats.isEmpty() ? rymcraft.core.Beats.ALL.size() : beats.size()); return beats.isEmpty() ? n : beats.get(n); }

    void clamp() {
        Rules d = new Rules();
        if (threshold == null || threshold.length != 4) threshold = d.threshold;
        if (cooldown == null || cooldown.length != 4) cooldown = d.cooldown;
        for (int i = 0; i < 4; i++) {
            threshold[i] = Math.clamp(threshold[i], 0, 100);
            cooldown[i] = Math.clamp(cooldown[i], 0, 900);
        }
        beats = beats == null ? new ArrayList<>() : new ArrayList<>(beats.stream().filter(b -> b != null && b >= 0 && b < rymcraft.core.Beats.ALL.size()).distinct().sorted().toList());
        tempo = tempo <= 0 ? 0 : Math.clamp(tempo, 60, 140);
        rounds = Math.clamp(rounds, 1, 4);
        contestSeconds = Math.clamp(contestSeconds, 5, 60);
        thinkSeconds = Math.clamp(thinkSeconds, 3, 60);
        soloCooldown = Math.clamp(soloCooldown, 0, 200);
        strict = Math.clamp(strict, 0, 2);
        if (!"en".equals(lang)) lang = "pl";
        range = Math.clamp(range, 16, 256);
        firstBonus = Math.clamp(firstBonus, 1, 5);
        bossDamage = Math.clamp(bossDamage, 0, 20);
        chestCost = Math.clamp(chestCost, 0, 100);
        bossNeed = Math.clamp(bossNeed, 10, 90);
        mobNeed = Math.clamp(mobNeed, 10, 90);
        mobChance = Math.clamp(mobChance, 0, 100);
        meetupMinutes = Math.clamp(meetupMinutes, 5, 120);
        arriveMinutes = Math.clamp(arriveMinutes, 1, 15);
        if (ollamaUrl == null) ollamaUrl = d.ollamaUrl;
        if (ollamaModel == null) ollamaModel = "";
    }
}
