package rymcraft.core;

import java.util.*;

/** Ocena bez żadnego modelu: rymy w całej zwrotce i flow. Sens i punchline ocenia tylko lokalny model (LocalAi), a bez niego nie wchodzą do wyniku. */
public final class Judge {
    /** Nagranie: tekst + czasy sylab (sekundy od pierwszego taktu po odliczaniu). */
    public record Take(String text, String lang, double[] onsets, int bpm, int bars) {
        public double barSec() { return 240.0 / bpm; }
    }

    /** sense i punch = -1, gdy nie ma lokalnego modelu. marks = numer rymu dla każdego słowa każdego wersu (-1 = bez rymu), do kolorowania. */
    public record Score(int total, int rhymes, int flow, int sense, int punch, String comment, List<String> lines, int[][] marks) {}

    public static Score judge(Take t, Collection<String> topic) {
        List<Phonetics.Word> w = Phonetics.words(t.text, t.lang);
        boolean en = t.lang.equals("en");
        if (w.size() < 2 * t.bars) return new Score(0, 0, 0, -1, -1,
            en ? "That was not enough words for a verse." : "Za mało słów jak na zwrotkę.", w.isEmpty() ? List.of() : List.of(t.text.trim()), new int[][]{{}});
        Verse v = split(w, t);
        List<String> txt = new ArrayList<>();
        for (int i = 0; i < v.cut.length - 1; i++) txt.add(String.join(" ", w.subList(v.cut[i], v.cut[i + 1]).stream().map(Phonetics.Word::text).toList()));
        int r = v.score(), f = flow(t), total = (int) Math.round(0.65 * r + 0.35 * f);
        total = Math.min(total, Math.min(25 + 2 * r, 30 + 2 * sense(w, t, topic))); // bez rymów nie ma bloku, a losowa lista słów to też nie zwrotka
        String c = v.best == null ? (en ? "No clear rhymes." : "Brak wyraźnych rymów.")
            : (en ? "Best rhyme: " : "Najlepszy rym: ") + w.get(v.best[0]).text() + " / " + w.get(v.best[1]).text();
        return new Score(total, r, f, -1, -1, c, txt, v.marks());
    }

    /** Ten sam wynik bez ocen modelu (gdy model ocenił tylko jedną zwrotkę z dwóch). */
    public static Score withoutAi(Score s) {
        return s.total == 0 ? s : new Score((int) Math.min(25 + 2 * s.rhymes, Math.round(0.65 * s.rhymes + 0.35 * s.flow)), s.rhymes, s.flow, -1, -1, s.comment, s.lines, s.marks);
    }

    /** Z modelem wagi to 35/25/20/20. */
    public static Score withAi(Score s, int sense, int punch, String comment) {
        if (s.total == 0) return s;
        int total = (int) Math.min(Math.min(25 + 2 * s.rhymes, 30 + 2 * sense), Math.round((35 * s.rhymes + 25 * s.flow + 20 * sense + 20 * punch) / 100.0));
        return new Score(total, s.rhymes, s.flow, sense, punch, comment.isBlank() ? s.comment : comment, s.lines, s.marks);
    }

    /** Surowość: 0 łagodna, 1 normalna, 2 surowa. Zmienia tylko wynik łączny, kolejność zwrotek zostaje ta sama. */
    public static int strict(int total, int level) { return (int) Math.round(100 * Math.pow(total / 100.0, level == 0 ? 0.75 : level == 2 ? 1.35 : 1)); }

    // ---- podział na wersy i rymy ----

    /** Słowa, na których wers się nie kończy, bo ciągną następne. */
    private static final Set<String> OPEN = new HashSet<>(Arrays.asList("i a że w z ze na do po od za o u ale bo oraz przez pod nad dla bez żeby gdzie the an and of to in on my your with for i'm you're at from".split(" ")));
    /** Jak daleko od siebie mogą stać rymujące się wersy. */
    private static final int REACH = 3;

    /** Gotowy układ: granice wersów i rymy między słowami. */
    private static final class Verse {
        final List<Phonetics.Word> w;
        final int[] cut;
        final double[][] memo;
        int[] best;
        Verse(List<Phonetics.Word> w, int[] cut, double[][] memo) { this.w = w; this.cut = cut; this.memo = memo; }

        int[] group() {
            int[] g = new int[w.size()];
            Arrays.fill(g, -1);
            return g;
        }

        /** Rym między końcami wersów kończących się na słowach a i b: luźne wtrącenia na końcu ("tak", "yo") się pomija. */
        double ends(int a, int b) { return end(w, memo, a, b); }

        private double internal;
        private int[] groups;

        int score() {
            int k = cut.length - 1, next = 0;
            groups = group();
            double ends = 0, top = 0;
            for (int i = 0; i < k; i++) {
                double m = 0;
                int from = -1;
                for (int j = Math.max(0, i - REACH); j < Math.min(k, i + REACH + 1); j++) if (j != i) {
                    double v = ends(cut[i + 1] - 1, cut[j + 1] - 1);
                    if (v > m) { m = v; from = j; }
                }
                boolean again = false; // w kółko to samo słowo na końcu
                for (int j = 0; j < i; j++) again |= w.get(cut[j + 1] - 1).ph().equals(w.get(cut[i + 1] - 1).ph());
                ends += again ? m * 0.3 : m;
                if (m < 0.3) continue;
                int[] p = pair(w, memo, cut[i + 1] - 1, cut[from + 1] - 1);
                next = join(p[0], p[1], next);
                if (m > top) { top = m; best = p[0] < p[1] ? p : new int[]{p[1], p[0]}; }
            }
            // rymy wewnętrzne: słowa w tym samym lub sąsiednim wersie, poza parą końcówek
            boolean[] used = new boolean[w.size()];
            for (int i = 0; i < k; i++) for (int a = cut[i]; a < cut[i + 1]; a++) {
                if (used[a]) continue;
                int at = -1;
                double m = 0.5;
                for (int b = a + 1; b < cut[Math.min(k, i + 2)]; b++) {
                    if (groups[a] >= 0 && groups[a] == groups[b]) continue;
                    double v = word(w, memo, a, b, true);
                    if (v > m) { m = v; at = b; }
                }
                if (at < 0) continue;
                used[a] = used[at] = true;
                internal += m;
                next = join(a, at, next);
                if (m > top + 0.1) { top = m; best = new int[]{a, at}; }
            }
            return (int) Math.round(100 * clamp(0.78 * ends / k + Math.min(0.3, 0.3 * internal / k)));
        }

        private int join(int a, int b, int next) {
            int g = groups[a] >= 0 ? groups[a] : groups[b] >= 0 ? groups[b] : next++;
            groups[a] = groups[b] = g;
            return next;
        }

        int[][] marks() {
            int[][] r = new int[cut.length - 1][];
            for (int i = 0; i < r.length; i++) r[i] = Arrays.copyOfRange(groups, cut[i], cut[i + 1]);
            return r;
        }
    }

    /** Siła rymu dwóch słów na podanych miejscach, razem z tym, co stoi przed nimi. */
    private static double word(List<Phonetics.Word> w, double[][] memo, int a, int b, boolean inside) {
        int x = Math.min(a, b), y = Math.max(a, b);
        if (Double.isNaN(memo[x][y])) memo[x][y] = Phonetics.value(w.subList(Math.max(0, x - 3), x + 1), w.subList(Math.max(x + 1, y - 3), y + 1), false);
        return inside && memo[x][y] > 0 ? Phonetics.value(List.of(w.get(x)), List.of(w.get(y)), true) : memo[x][y];
    }

    /** Które słowa naprawdę się rymują na końcach wersów: ostatnie albo te przed wtrąceniem. */
    private static int[] pair(List<Phonetics.Word> w, double[][] memo, int a, int b) {
        int[] r = {a, b};
        double m = -1;
        for (int i = 0; i < 3 && a - i >= 0 && (i == 0 || Phonetics.loose(w.get(a - i + 1))); i++)
            for (int j = 0; j < 3 && b - j >= 0 && (j == 0 || Phonetics.loose(w.get(b - j + 1))); j++) {
                if (a - i == b - j) continue;
                double v = word(w, memo, a - i, b - j, false) - 0.04 * (i + j);
                if (v > m) { m = v; r = new int[]{a - i, b - j}; }
            }
        return r;
    }
    private static double end(List<Phonetics.Word> w, double[][] memo, int a, int b) { int[] p = pair(w, memo, a, b); return word(w, memo, p[0], p[1], false); }

    /** Sprawdza wiele podziałów i bierze ten, który najlepiej pasuje do rymów, oddechów i taktów. Wersów może być od jednego mniej niż taktów do dwóch na takt. */
    private static Verse split(List<Phonetics.Word> w, Take t) {
        int n = w.size();
        double bar = t.barSec();
        double[][] time = times(w, t);
        double[] end = time[0], gap = time[1];
        double[][] memo = new double[n][n];
        for (double[] m : memo) Arrays.fill(m, Double.NaN);
        record Cut(Cut prev, int at, int lines, double[] m, double v) {
            double mean(double extra) { double s = v; for (double x : m) s += x; return s / lines + extra; }
        }
        List<Cut> all = new ArrayList<>(List.of(new Cut(null, 0, 0, new double[0], 0)));
        Cut top = null;
        double topV = -1e9;
        for (int k = 1; k <= 2 * t.bars; k++) {
            List<Cut> next = new ArrayList<>();
            for (Cut c : all) {
                int syl = 0;
                for (int e = c.at; e < n; e++) {
                    syl += w.get(e).syllables();
                    double from = c.at == 0 ? 0 : end[c.at - 1], len = end[e] - from;
                    if (syl < 3 || len < bar * 0.3) continue;
                    boolean last = e == n - 1;
                    if (len > bar * 1.8 && !last) break;
                    if (!last && (w.get(e).syllables() == 0 || OPEN.contains(w.get(e).text()))) continue;
                    double off = end[e] / bar, half = Math.abs(off * 2 - Math.round(off * 2)) / 2, v = 0.3 * gap[e];
                    v -= last ? 0.5 * Math.max(0, len / bar - 1.2) : 0.8 * Math.min(Math.abs(off - Math.round(off)), half + 0.12);
                    if (!last && Phonetics.loose(w.get(e))) v -= 0.2; // wtrącenie lepiej wygląda na początku następnego wersu
                    double[] m = Arrays.copyOf(c.m, k);
                    int j = k - 2;
                    for (Cut p = c; p.at > 0 && j >= k - 1 - REACH; p = p.prev, j--) {
                        double s = end(w, memo, p.at - 1, e);
                        m[j] = Math.max(m[j], s);
                        m[k - 1] = Math.max(m[k - 1], s);
                    }
                    Cut x = new Cut(c, e + 1, k, m, c.v + v);
                    if (last) {
                        double s = x.mean(k < t.bars - 1 ? -0.3 : -0.05 * Math.abs(k - t.bars));
                        if (s > topV) { topV = s; top = x; }
                    } else next.add(x);
                }
            }
            next.sort(Comparator.comparingDouble(x -> -x.mean(0)));
            all = next.size() > 400 ? next.subList(0, 400) : next;
        }
        if (top == null) return new Verse(w, new int[]{0, n}, memo);
        int[] cut = new int[top.lines + 1];
        int i = top.lines;
        for (Cut c = top; c != null; c = c.prev) cut[i--] = c.at;
        return new Verse(w, cut, memo);
    }

    /** Dla każdego słowa: kiedy się kończy i jak długa jest po nim przerwa (0..1). Sylaby tekstu rozkładamy po sylabach wykrytych w nagraniu. */
    private static double[][] times(List<Phonetics.Word> w, Take t) {
        int n = w.size();
        double[] end = new double[n], gap = new double[n], o = t.onsets;
        int tot = Math.max(1, w.stream().mapToInt(Phonetics.Word::syllables).sum()), cum = 0;
        double[] d = new double[Math.max(0, o.length - 1)];
        for (int i = 0; i < d.length; i++) d[i] = o[i + 1] - o[i];
        double[] sorted = d.clone();
        Arrays.sort(sorted);
        double mid = d.length == 0 ? 1 : Math.max(0.1, sorted[d.length / 2]);
        for (int i = 0; i < n; i++) {
            cum += w.get(i).syllables();
            if (o.length < 2) { end[i] = cum * t.bars * t.barSec() / tot; continue; }
            double p = Math.max(0, (double) cum / tot * o.length - 0.5);
            int j = (int) Math.min(p, o.length - 1);
            end[i] = j + 1 < o.length ? o[j] + (p - j) * (o[j + 1] - o[j]) : o[j];
            for (int q = 0; q < d.length; q++) // przerwa może wypaść sylabę lub dwie obok, bo liczba wykrytych sylab nigdy nie zgadza się co do jednej
                gap[i] = Math.max(gap[i], clamp(d[q] / mid / 2 - 0.5) * Math.max(0, 1 - Math.abs(p - q - 0.5) / 2.5));
        }
        return new double[][]{end, gap};
    }

    // ---- flow ----

    static int flow(Take t) {
        double[] o = Arrays.stream(t.onsets).filter(x -> x > -0.3 && x < t.bars * t.barSec() + 0.6).toArray();
        if (o.length < 2 * t.bars) return 0;
        double beat = 60.0 / t.bpm;
        // stałe opóźnienie mikrofonu nie szkodzi: liczy się skupienie wokół siatki, nie samo przesunięcie
        double lock = Math.max(grid(o, beat / 4), Math.max(grid(o, beat / 3), 0.9 * grid(o, beat / 2)));
        double noise = 1 / Math.sqrt(o.length);
        double timing = clamp((lock - noise) / (0.6 - noise));
        double[] per = new double[t.bars];
        for (double x : o) per[(int) Math.max(0, Math.min(t.bars - 1, x / t.barSec()))]++;
        double mean = (double) o.length / t.bars, var = 0, density = 0;
        int covered = 0;
        for (double p : per) {
            var += (p - mean) * (p - mean) / t.bars;
            density += clamp(p / 8) / t.bars;
            if (p >= 3) covered++;
        }
        double even = clamp(1.25 - Math.sqrt(var) / mean * 1.5);
        return (int) Math.round(50 * timing + 25 * density + 15 * even + 10.0 * covered / t.bars);
    }

    private static double grid(double[] o, double step) {
        double c = 0, s = 0;
        for (double x : o) { c += Math.cos(2 * Math.PI * x / step); s += Math.sin(2 * Math.PI * x / step); }
        return Math.hypot(c, s) / o.length;
    }

    // ---- czy to w ogóle są zdania i czy na temat: tylko ogranicza wynik, nigdy go nie podnosi ----

    private static final Set<String> GLUE = new HashSet<>(Arrays.asList(("i a w z na do to się nie ja ty mi cię mnie mną ze za po od o u że co jak bo więc ale już mam masz jest są tu tam mój moja moje twój twoja twoje ten ta te "
        + "gdy kiedy przez dla pod przed nad bez czy tylko jestem go ich jej mu "
        + "the a an and i you my your me it's it is in on to of for with that this but so i'm you're we they he she no not don't when while at from like got be are was").split(" ")));

    static int sense(List<Phonetics.Word> w, Take t, Collection<String> topic) {
        Set<String> uniq = new HashSet<>();
        Set<String> hits = new HashSet<>();
        for (var x : w) {
            uniq.add(x.text());
            for (String k : topic) if (x.text().startsWith(k)) hits.add(k);
        }
        double variety = clamp(((double) uniq.size() / w.size() - 0.3) / 0.5);
        // zdania mają spójniki, zaimki i przyimki, a lista przypadkowych słów nie
        String[] raw = t.text.toLowerCase(Locale.ROOT).split("[^\\p{L}']+");
        double glue = Arrays.stream(raw).filter(GLUE::contains).count() / (double) raw.length;
        return (int) Math.round((Math.min(50, hits.size() * 25) + 30 * variety + 20 * clamp(w.size() / (6.0 * t.bars))) * clamp(glue / 0.12));
    }

    static double clamp(double x) { return Math.max(0, Math.min(1, x)); }
}
