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
