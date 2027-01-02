package rymcraft.core;

import java.util.*;

/** Słowa, które gracz musi nawinąć: nazwa bloku (w dowolnej odmianie) i rym podany przez moda. */
public final class Words {
    private static final String[] PL = ("korona strona droga głowa mowa siła chwila ekipa ściana rana kasa klasa trasa rada zdrada para wiara kara skała chwała godzina maszyna drużyna lina mina "
        + "muzyka technika panika ulica tablica granica szkoła rola kontrola fala skala wojna forma norma moda woda przygoda sztuka nauka hałas pałac talent moment cement").split(" ");
    private static final String[] EN = ("night light fight gold cold flow show game name fame flame time crime brain chain pain rain street beat heat ground sound crown town hand land plan stone throne zone "
        + "mine line shine fire wire deep sleep king ring ice dice place race face").split(" ");

    /** n-ty rym z losowania; kolejne n dają różne słowa. */
    public static String hint(String lang, int n) {
        String[] w = lang.equals("en") ? EN : PL;
        return w[Math.floorMod(n, w.length)];
    }

    /** Czy w tekście padło słowo zaczynające się od któregoś z początków ("dąb", "dęb")? Wybacza drobne błędy rozpoznawania. */
    public static boolean says(String text, String lang, Collection<String> stems) { return find(text, lang, stems, false); }

    /** To samo dla całego słowa: "korona" zaliczy też "koronę", ale "raz" nie zaliczy "razem". */
    public static boolean saysWhole(String text, String lang, String word) { return find(text, lang, List.of(word), true); }

    private static final String[] VOCAB_PL = "blok dąb brzoza świerk drewno kamień diament żelazo złoto węgiel redstone kilof siekiera creeper zombie szkielet enderman lawa skrzynka nether portal".split(" "),
        VOCAB_EN = "block oak birch spruce wood stone diamond iron gold coal redstone pickaxe creeper zombie skeleton enderman lava chest nether portal".split(" ");

    /** Zamienia słowa usłyszane "prawie dobrze" na słowa z gry: "blog" na "blok", "diamet" na "diament". Tylko gdy brzmią tak samo albo brakuje jednej spółgłoski w długim słowie. */
    public static String tidy(String text, String lang, String... extra) {
        List<String> v = new ArrayList<>(Arrays.asList(lang.equals("en") ? VOCAB_EN : VOCAB_PL));
        for (String e : extra) for (String x : e.toLowerCase(Locale.ROOT).split("[^\\p{L}]+")) if (x.length() > 2) v.add(x);
        StringBuilder b = new StringBuilder();
        for (String w : text.split("(?<=[^\\p{L}])|(?=[^\\p{L}])")) {
            String low = w.toLowerCase(Locale.ROOT), to = w;
            if (low.length() > 2 && !v.contains(low)) for (String x : v) {
                String p = sound(low, lang), q = sound(x, lang);
                if (p.equals(q) || p.length() >= 6 && q.length() >= 6 && vowels(p).equals(vowels(q)) && distance(p, q) == 1) { to = x; break; }
            }
            b.append(to);
        }
        return b.toString();
    }
    public static int syllables(String text, String lang) { return Phonetics.words(text, lang).stream().mapToInt(Phonetics.Word::syllables).sum(); }

    /** Ucina zapętlony tekst: fraza, która wraca zaraz po sobie, zostaje raz. Dopóki sylab nie jest najwyżej max. */
    public static String unloop(String text, String lang, int max) {
        List<String> w = new ArrayList<>(List.of(text.trim().split("\\s+")));
        while (syllables(String.join(" ", w), lang) > max) {
            int from = -1, to = 0;
            for (int n = w.size() / 2; n > 0 && from < 0; n--) for (int gap = 0; gap <= (n > 4 ? 2 : 0) && from < 0; gap++) // długa fraza może wrócić po krótkim wtrąceniu
                for (int i = 0; i + 2 * n + gap <= w.size(); i++) if (same(w.subList(i, i + n), w.subList(i + n + gap, i + 2 * n + gap))) { from = i + n; to = i + 2 * n + gap; break; }
            if (from < 0) break;
            w.subList(from, to).clear();
        }
        return String.join(" ", w);
    }
    private static boolean same(List<String> a, List<String> b) {
        for (int i = 0; i < a.size(); i++) if (!a.get(i).replaceAll("[^\\p{L}]", "").equalsIgnoreCase(b.get(i).replaceAll("[^\\p{L}]", ""))) return false;
        return true;
    }
    private static String vowels(String ph) { return ph.replaceAll("[^" + Phonetics.VOWELS + "]", ""); }

    private static boolean find(String text, String lang, Collection<String> words, boolean whole) {
        String[] t = text.toLowerCase(Locale.ROOT).split("[^\\p{L}]+");
        for (int i = 0; i < t.length; i++) {
            if (t[i].isEmpty()) continue;
            for (String w : words) {
                if (w.endsWith("$")) { if (t[i].equals(w.substring(0, w.length() - 1))) return true; continue; }
                if (match(t[i], w, lang, whole) || i + 1 < t.length && w.length() > 5 && match(t[i] + t[i + 1], w, lang, whole)) return true; // "red stone"
            }
        }
        return false;
    }

    private static boolean match(String heard, String want, String lang, boolean whole) {
        if (whole ? heard.equals(want) : heard.startsWith(want)) return true;
        String a = sound(heard, lang), b = sound(want, lang);
        int slack = b.length() >= 7 ? 2 : b.length() >= 5 ? 1 : 0;
        if (whole) return distance(a, b) <= Math.min(1, slack);
        for (int n = b.length() - slack; n <= b.length() + slack; n++) if (n > 0 && n <= a.length() && distance(a.substring(0, n), b) <= slack) return true;
        return false;
    }

    /** Zapis po brzmieniu bez różnicy dźwięczna/bezdźwięczna, bo tu Whisper myli się najczęściej. */
    private static String sound(String w, String lang) {
        StringBuilder s = new StringBuilder((lang.equals("en") ? Phonetics.english(w) : Phonetics.polish(w)).ph());
        for (int i = 0; i < s.length(); i++) { int k = "bdgvzZGJDQ".indexOf(s.charAt(i)); if (k >= 0) s.setCharAt(i, "ptkfsSXCTc".charAt(k)); }
        return s.toString();
    }

    private static int distance(String a, String b) {
        int[] d = new int[b.length() + 1];
        for (int j = 0; j < d.length; j++) d[j] = j;
        for (int i = 1; i <= a.length(); i++) {
            int prev = d[0]++;
            for (int j = 1; j < d.length; j++) {
                int c = Math.min(Math.min(d[j], d[j - 1]) + 1, prev + (a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1));
                prev = d[j];
                d[j] = c;
            }
        }
        return d[b.length()];
    }
}
