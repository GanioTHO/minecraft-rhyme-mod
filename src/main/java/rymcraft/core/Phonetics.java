package rymcraft.core;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.GZIPInputStream;

/** Zamienia słowa na uproszczony zapis fonetyczny (1 znak = 1 głoska), żeby rymy oceniać po brzmieniu. */
public final class Phonetics {
    /** Samogłoski: polskie aeiouy + angielskie A(AA) V(AH) O(AO) E(AE) W(AW) Y(AY) 3(ER) 4(EY) I(IH) 6(OW) 7(OY) U(UH) */
    static final String VOWELS = "aeiouyAVOEWY34I67U";
    private static final Map<String, String> ARPA = new HashMap<>();
    private static volatile Map<String, String> dict;

    static {
        String[] t = ("AA A AH V AO O AE E AW W AY Y ER 3 EH e EY 4 IH I IY i OW 6 OY 7 UH U UW u "
            + "B b CH C D d DH v F f G g HH h JH J K k L l M m N n NG n P p R r S s SH S T t TH f V v W w Y j Z z ZH Z").split(" ");
        for (int i = 0; i < t.length; i += 2) ARPA.put(t[i], t[i + 1]);
    }

    /** ph = głoski, stress = indeks samogłoski, od której liczy się rym. */
    public record Word(String text, String ph, int stress, boolean pl) {
        public int syllables() { return (int) ph.chars().filter(c -> isVowel((char) c)).count(); }
    }

    static boolean isVowel(char c) { return VOWELS.indexOf(c) >= 0; }

    public static List<Word> words(String text, String lang) {
        List<Word> out = new ArrayList<>();
        for (String w : text.toLowerCase(Locale.ROOT).replace('’', '\'').split("[^\\p{L}\\p{N}']+")) {
            w = w.replaceAll("^'+|'+$", "");
            if (w.isEmpty()) continue;
            Word x = lang.equals("en") ? english(w) : polish(w);
            // "w", "z" itp. nie mają sylaby: doklejamy do następnych słów przez samo ph
            if (!x.ph.isEmpty()) out.add(x);
        }
        return out;
    }

    static Word polish(String w) {
        String s = w;
        String[][] rules = {
            {"dzi(?=[aeouyąęó])", "D"}, {"dzi", "Di"}, {"dź", "D"}, {"dż", "J"}, {"drz", "dż"},
            {"ch", "h"}, {"cz", "C"}, {"sz", "S"}, {"rz", "Z"}, {"ż", "Z"}, {"dz", "Q"},
            {"ci(?=[aeouyąęó])", "T"}, {"ci", "Ti"}, {"ć", "T"},
            {"si(?=[aeouyąęó])", "X"}, {"si", "Xi"}, {"ś", "X"},
            {"zi(?=[aeouyąęó])", "G"}, {"zi", "Gi"}, {"ź", "G"},
            {"ni(?=[aeouyąęó])", "N"}, {"ń", "N"}, {"i(?=[aeouyąęó])", "j"},
            {"ó", "u"}, {"ł", "w#"}, {"w(?!#)", "v"}, {"w#", "w"},
            {"ę$", "e"}, {"ą$", "oM"}, {"ą(?=[lw])", "o"}, {"ę(?=[lw])", "e"}, {"ą(?=[pb])", "om"}, {"ę(?=[pb])", "em"},
            {"ą", "on"}, {"ę", "en"}, {"x", "ks"}, {"qu", "kv"}, {"q", "k"}};
        for (String[] r : rules) s = s.replaceAll(r[0], r[1]);
        StringBuilder b = new StringBuilder(s.replaceAll("[^a-zA-Z]", ""));
        String voiced = "bdgvzZGJDQ", voiceless = "ptkfsSXCTc";
        // ubezdźwięcznienie na końcu słowa i przed bezdźwięczną, oraz v/Z po bezdźwięcznej
        for (int i = b.length() - 1; i >= 0; i--) {
            int k = voiced.indexOf(b.charAt(i));
            if (k < 0) continue;
            boolean end = i == b.length() - 1 && b.length() > 1;
            boolean before = i + 1 < b.length() && voiceless.indexOf(b.charAt(i + 1)) >= 0;
            boolean after = i > 0 && "vZ".indexOf(b.charAt(i)) >= 0 && (voiceless + "h").indexOf(b.charAt(i - 1)) >= 0;
            if (end || before || after) b.setCharAt(i, voiceless.charAt(k));
        }
        String ph = b.toString();
        List<Integer> v = vowels(ph);
        if (v.size() == 1 && ph.length() <= 2 && isVowel(ph.charAt(ph.length() - 1))) return new Word(w, ph, -1, true); // "o", "po", "na": za słabe na rym
        return new Word(w, ph, v.isEmpty() ? 0 : v.get(Math.max(0, v.size() - 2)), true);
    }

    static Word english(String w) {
        String p = dict().get(w);
        if (p == null && w.endsWith("in'")) p = dict().get(w.substring(0, w.length() - 1) + "g");
        if (p == null && w.endsWith("'s")) p = dict().get(w.substring(0, w.length() - 2));
        if (p == null) { // spoza słownika: zgrubnie z pisowni
            String s = w.replaceAll("[^a-z]", "").replaceAll("(?<=[^aeiou])e$", "").replace("igh", "Y").replace("ee", "i").replace("ea", "i")
                .replace("oo", "u").replace("ou", "W").replace("ai", "4").replace("ay", "4").replace("ck", "k").replace("ch", "C")
                .replace("sh", "S").replace("th", "f").replace("ph", "f").replace("ng", "n").replace("c", "k").replace("q", "k").replace("x", "ks");
            List<Integer> v = vowels(s);
            return new Word(w, s, v.isEmpty() ? 0 : v.get(Math.max(0, v.size() - 2)), false);
        }
        StringBuilder b = new StringBuilder();
        int stress = -1;
        for (String t : p.split(" ")) {
            char last = t.charAt(t.length() - 1);
            if (Character.isDigit(last)) {
                if (last != '0') stress = b.length();
                t = t.substring(0, t.length() - 1);
            }
            b.append(ARPA.getOrDefault(t, ""));
        }
        List<Integer> v = vowels(b.toString());
        if (stress < 0) stress = v.isEmpty() ? 0 : v.get(v.size() - 1);
        if (b.length() == 1) stress = -1; // "I", "a": za słabe na rym
        return new Word(w, b.toString(), stress, false);
    }

    static List<Integer> vowels(String ph) {
        List<Integer> r = new ArrayList<>();
        for (int i = 0; i < ph.length(); i++) if (isVowel(ph.charAt(i))) r.add(i);
        return r;
    }

    private static Map<String, String> dict() {
        if (dict == null) synchronized (Phonetics.class) {
            if (dict == null) {
                Map<String, String> m = new HashMap<>(200_000);
                try (BufferedReader r = new BufferedReader(new InputStreamReader(new GZIPInputStream(
                        Objects.requireNonNull(Phonetics.class.getResourceAsStream("/cmudict.gz"))), StandardCharsets.UTF_8))) {
                    for (String l; (l = r.readLine()) != null; ) {
                        int c = l.indexOf(" #");
                        if (c >= 0) l = l.substring(0, c);
                        int i = l.indexOf(' ');
                        if (i > 0 && l.indexOf('(') < 0) m.put(l.substring(0, i), l.substring(i + 1).trim());
                    }
                } catch (IOException e) { throw new UncheckedIOException(e); }
                dict = m;
            }
        }
        return dict;
    }

    // ---- podobieństwo końcówek ----

    /** Sylaby od końca: [samogłoska, spółgłoski po niej]. */
    private static List<String[]> units(String ph) {
        List<String[]> r = new ArrayList<>();
        int end = ph.length();
        for (int i = ph.length() - 1; i >= 0; i--)
            if (isVowel(ph.charAt(i))) { r.add(new String[]{ph.substring(i, i + 1), ph.substring(i + 1, end)}); end = i; }
        return r;
    }

    private static final String[] VG = {"aAVE", "oO6U", "uU", "iIy", "eE4", "3V", "Y7", "W"};
    private static final String[] CG = {"mnNM", "ptk", "bdg", "fsSXh", "vzZG", "CTc", "JDQ", "lrwj"};
    private static final String VOICED = "bdgvzZGJDQ", UNVOICED = "ptkfsSXCTc";

    private static double vow(String a, String b) {
        if (a.equals(b)) return 1;
        for (String g : VG) if (g.contains(a) && g.contains(b)) return 0.6;
        return 0;
    }

    private static double cons(String a, String b) {
        if (a.equals(b)) return 1;
        if (a.isEmpty() && b.equals("M") || b.isEmpty() && a.equals("M")) return 0.7; // "ciemno" / "ze mną"
        if (a.isEmpty() || b.isEmpty()) return 0.15;
        int n = Math.max(a.length(), b.length()), m = Math.min(a.length(), b.length());
        double s = 0;
        for (int i = 1; i <= m; i++) {
            char x = a.charAt(a.length() - i), y = b.charAt(b.length() - i);
            if (x == y) { s += 1; continue; }
            if (VOICED.indexOf(x) >= 0 && VOICED.indexOf(x) == UNVOICED.indexOf(y) || VOICED.indexOf(y) >= 0 && VOICED.indexOf(y) == UNVOICED.indexOf(x)) { s += 0.7; continue; }
            for (String g : CG) if (g.indexOf(x) >= 0 && g.indexOf(y) >= 0) { s += 0.5; break; }
        }
        return s / n;
    }

    /** strength 0..1 = jakość rymu, syllables = ile sylab od końca się zgadza. */
    public record Rhyme(double strength, int syllables) {}

    public static Rhyme rhyme(List<Word> a, List<Word> b) {
        if (a.isEmpty() || b.isEmpty()) return new Rhyme(0, 0);
        Word x = a.getLast(), y = b.getLast();
        List<String[]> ua = units(tail(a)), ub = units(tail(b));
        int max = Math.min(ua.size(), ub.size());
        if (max == 0) return new Rhyme(0, 0);
        int need = Math.min(max, Math.min(2, Math.max(1, Math.min(tailUnits(x), tailUnits(y)))));
        double sum = 0;
        int multi = 0;
        boolean run = true;
        for (int i = 0; i < Math.min(max, 5); i++) {
            double v = vow(ua.get(i)[0], ub.get(i)[0]), c = cons(ua.get(i)[1], ub.get(i)[1]);
            double s = v == 0 ? 0 : 0.6 * v + 0.4 * c;
            if (i < need) sum += s;
            if (run && s >= 0.7 && !(i >= need && repeated(a, b, i))) multi++; else run = false;
        }
        double st = sum / need * (x.stress < 0 || y.stress < 0 ? 0.6 : 1);
        if (x.ph.equals(y.ph)) { st *= 0.25; multi = 0; } // to samo słowo to nie rym
        else if (x.pl && y.pl && grammatical(x.text, y.text)) { st *= 0.75; multi = 0; }
        return new Rhyme(st, multi);
    }

    /** Czy i-ta sylaba od końca należy w obu wersach do tego samego słowa. */
    private static boolean repeated(List<Word> a, List<Word> b, int i) { return at(a, i).equals(at(b, i)); }
    private static String at(List<Word> l, int i) {
        for (Word w : l.reversed()) { if (i < w.syllables()) return w.text; i -= w.syllables(); }
        return "";
    }

    private static final String[] ENDINGS = ("łem łam łeś łaś liśmy łyśmy liście łyście ować ywać anie enie acie ecie amy emy imy ymy ają eją ego emu ami ach ość ości").split(" ");

    /** Rym częstochowski: ta sama końcówka gramatyczna i nic więcej wspólnego poza nią. */
    private static boolean grammatical(String a, String b) {
        for (String e : ENDINGS) if (a.endsWith(e) && b.endsWith(e)) {
            String x = polish(a).ph, y = polish(b).ph, z = polish(e).ph; // po brzmieniu, żeby "schodami / wodami" nie wpadło jako sama końcówka
            int i = x.length() - z.length() - 1, j = y.length() - z.length() - 1, same = 0;
            while (i >= 0 && j >= 0 && x.charAt(i--) == y.charAt(j--)) same++;
            return same < 2;
        }
        return false;
    }

    /** Słówka i wtrącenia: same z siebie nie robią rymu, a na końcu wersu można je pominąć. */
    private static final Set<String> LOOSE = new HashSet<>(Arrays.asList(("tak nie jak no to ten ta te co ja ty my on a i o że już też tu tam się mi ci bo by jest są ej yo joł jo hej oh och ach ok okej elo ha haha ee yyy mmm dobra stary ziom ziomek brachu kurwa typie "
        + "yeah yea yup nah man bro dude oh uh huh so like it is the you me i'm").split(" ")));
    public static boolean loose(Word w) { return LOOSE.contains(w.text); }

    /**
     * Ile wart jest rym końców a i b, 0..1. Liczy się długość (ile sylab od końca brzmi tak samo, także przez granice słów) i dokładność.
     * Pełny rym żeński to 0,75, męski w jednosylabowych słowach 0,55 (po angielsku 0,7), a trzy i więcej sylab blisko 1. single = porównuj tylko te dwa słowa.
     */
    public static double value(List<Word> a, List<Word> b, boolean single) {
        Word x = a.getLast(), y = b.getLast();
        if (x.ph.equals(y.ph)) { // "na mnie / dla mnie": liczy się to, co przed powtórzonym słówkiem
            if (single || !loose(x) || a.size() < 2 || b.size() < 2) return 0;
            return 0.7 * value(a.subList(0, a.size() - 1), b.subList(0, b.size() - 1), false);
        }
        if (single && (loose(x) || loose(y) || x.pl && (x.syllables() < 2 || y.syllables() < 2))) return 0;
        Rhyme r = rhyme(a, b);
        double st = r.strength;
        boolean gram = x.pl && y.pl && grammatical(x.text, y.text);
        if (gram) st /= 0.75;
        double q = Math.clamp((st - 0.66) / 0.24, 0, 1);
        if (q == 0) return 0;
        int len = Math.max(r.syllables, 1);
        boolean mono = tailUnits(x) < 2 || tailUnits(y) < 2;
        double l = mono ? len == 1 ? x.pl ? 0.55 : 0.7 : len == 2 ? 0.8 : 1 : len <= 2 ? x.pl ? 0.75 : 0.85 : len == 3 ? 0.92 : 1;
        if (loose(x) || loose(y)) l = len < 2 ? 0.08 : 0.4;
        return q * l * (gram ? single ? 0 : 0.8 : 1);
    }

    private static int tailUnits(Word w) { return units(w.ph.substring(Math.min(Math.max(0, w.stress), w.ph.length()))).size(); }

    private static String tail(List<Word> l) {
        StringBuilder b = new StringBuilder();
        for (Word w : l.subList(Math.max(0, l.size() - 4), l.size())) b.append(w.ph);
        return b.toString();
    }
}
