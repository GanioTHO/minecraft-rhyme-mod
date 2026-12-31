package rymcraft.core;

import java.util.*;

/** Deterministyczna ocena: rymy, flow i prosty sens. Punchline ocenia tylko lokalny model (LocalAi). */
public final class Judge {
    /** Nagranie: tekst + czasy sylab (sekundy od pierwszego taktu po odliczaniu). */
    public record Take(String text, String lang, double[] onsets, int bpm, int bars) {
        public double barSec() { return 240.0 / bpm; }
    }

    /** punch = -1, gdy nie ma lokalnego modelu. */
    public record Score(int total, int rhymes, int flow, int sense, int punch, String comment, List<String> lines) {}

    public static Score judge(Take t, Collection<String> topic) {
        List<Phonetics.Word> w = Phonetics.words(t.text, t.lang);
        if (w.size() < 2 * t.bars) return new Score(0, 0, 0, 0, -1,
            t.lang.equals("en") ? "That was not enough words for a verse." : "Za mało słów jak na zwrotkę.", w.isEmpty() ? List.of() : List.of(t.text.trim()));
        List<List<Phonetics.Word>> lines = split(w, t);
        String[] best = {""};
        int r = rhymes(lines, best), f = flow(t), s = sense(w, topic, t.bars);
        List<String> txt = new ArrayList<>();
        for (var l : lines) txt.add(String.join(" ", l.stream().map(Phonetics.Word::text).toList()));
        String c = best[0].isEmpty() ? (t.lang.equals("en") ? "No clear rhymes at the line ends." : "Brak wyraźnych rymów na końcach wersów.")
            : (t.lang.equals("en") ? "Best rhyme: " : "Najlepszy rym: ") + best[0];
        return new Score(total(r, f, s, -1), r, f, s, -1, c, txt);
    }

    public static Score withAi(Score s, int sense, int punch, String comment) {
        if (s.total == 0) return s;
        return new Score(total(s.rhymes, s.flow, sense, punch), s.rhymes, s.flow, sense, punch, comment.isBlank() ? s.comment : comment, s.lines);
    }

    /** Wagi 35/25/20/20; bez modelu punchline odpada, a reszta jest przeskalowana do 100. Bez rymów nie ma bloku: słabe rymy ograniczają wynik. */
    public static int total(int r, int f, int s, int p) {
        return (int) Math.min(10 + 2 * r, Math.round(p < 0 ? (35 * r + 25 * f + 20 * s) / 80.0 : (35 * r + 25 * f + 20 * s + 20 * p) / 100.0));
    }

    // ---- podział na wersy ----

    static List<List<Phonetics.Word>> split(List<Phonetics.Word> w, Take t) {
        int n = w.size(), k = t.bars;
        // koniec każdego słowa w czasie: kolejne sylaby tekstu rozłożone po wykrytych sylabach w nagraniu
        double[] end = new double[n];
        int tot = Math.max(1, w.stream().mapToInt(Phonetics.Word::syllables).sum()), cum = 0;
        double[] o = t.onsets;
        for (int i = 0; i < n; i++) {
            cum += w.get(i).syllables();
            if (o.length < 2) end[i] = cum * k * t.barSec() / tot;
            else {
                double p = Math.max(0, (double) cum / tot * o.length - 0.5);
                int j = (int) Math.min(p, o.length - 1);
                end[i] = j + 1 < o.length ? o[j] + (p - j) * (o[j + 1] - o[j]) : o[j];
            }
        }
        // kandydaci na koniec wersu blisko granicy taktu, wybieramy układ z najlepszymi rymami
        int[] cut = new int[k + 1];
        cut[k] = n;
        double[] bestV = {-1};
        int[][] best = {null};
        search(w, end, t, cut, 1, bestV, best);
        List<List<Phonetics.Word>> out = new ArrayList<>();
        for (int i = 0; i < k; i++) out.add(w.subList(best[0][i], best[0][i + 1]));
        return out;
    }

    private static void search(List<Phonetics.Word> w, double[] end, Take t, int[] cut, int i, double[] bestV, int[][] best) {
        int k = t.bars, n = w.size();
        if (i == k) {
            double v = 0;
            for (int a = 0; a < k; a++) {
                double m = 0;
                for (int b = 0; b < k; b++) if (a != b) {
                    var r = Phonetics.rhyme(w.subList(cut[a], cut[a + 1]), w.subList(cut[b], cut[b + 1]));
                    m = Math.max(m, r.strength() < 0.7 ? 0 : r.strength());
                }
                v += m;
                if (a > 0) v -= 0.6 * Math.abs(end[cut[a] - 1] - a * t.barSec()) / t.barSec();
            }
            if (v > bestV[0] || best[0] == null) { bestV[0] = v; best[0] = cut.clone(); }
            return;
        }
        double target = i * t.barSec();
        List<Integer> c = new ArrayList<>();
        for (int j = cut[i - 1] + 1; j <= n - (k - i); j++) c.add(j);
        c.sort(Comparator.comparingDouble(j -> Math.abs(end[j - 1] - target)));
        for (int j : c.subList(0, Math.min(6, c.size()))) { cut[i] = j; search(w, end, t, cut, i + 1, bestV, best); }
    }

    // ---- rymy ----

    static int rhymes(List<List<Phonetics.Word>> lines, String[] bestPair) {
        double ends = 0, multi = 0, top = 0;
        for (int a = 0; a < lines.size(); a++) {
            double m = 0;
            int syl = 0;
            for (int b = 0; b < lines.size(); b++) if (a != b) {
                var r = Phonetics.rhyme(lines.get(a), lines.get(b));
                double s = r.strength() < 0.7 ? 0 : r.strength();
                if (s > m || s == m && r.syllables() > syl) { m = s; syl = r.syllables(); }
                if (s + r.syllables() * 0.1 > top && s > 0) {
                    top = s + r.syllables() * 0.1;
                    bestPair[0] = lines.get(Math.min(a, b)).getLast().text() + " / " + lines.get(Math.max(a, b)).getLast().text();
                }
            }
            ends += m;
            multi += m > 0 ? Math.min(1, Math.max(0, syl - 1) / 2.0) : 0;
        }
        // rymy wewnętrzne: słowo w środku rymuje się z innym w tym samym lub sąsiednim wersie
        int internal = 0;
        for (int a = 0; a < lines.size(); a++) {
            List<Phonetics.Word> l = new ArrayList<>(lines.get(a));
            if (a + 1 < lines.size()) l.addAll(lines.get(a + 1));
            int inner = lines.get(a).size() - 1;
            for (int i = 0; i < inner; i++) {
                if (l.get(i).syllables() < 2) continue;
                for (int j = i + 1; j < l.size(); j++)
                    if (l.get(j).syllables() >= 2 && Phonetics.rhyme(List.of(l.get(i)), List.of(l.get(j))).strength() >= 0.85) { internal++; break; }
            }
        }
        double n = lines.size();
        return (int) Math.round(Math.min(100, 70 * ends / n + 20 * multi / n + Math.min(20, internal * 7)));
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

    // ---- sens bez modelu: czy jest na temat i czy nie w kółko to samo ----

    static int sense(List<Phonetics.Word> w, Collection<String> topic, int bars) {
        Set<String> uniq = new HashSet<>();
        Set<String> hits = new HashSet<>();
        for (var x : w) {
            uniq.add(x.text());
            for (String k : topic) if (x.text().startsWith(k)) hits.add(k);
        }
        double variety = clamp(((double) uniq.size() / w.size() - 0.3) / 0.5);
        return (int) Math.round(Math.min(50, hits.size() * 25) + 30 * variety + 20 * clamp(w.size() / (6.0 * bars)));
    }

    static double clamp(double x) { return Math.max(0, Math.min(1, x)); }
}
