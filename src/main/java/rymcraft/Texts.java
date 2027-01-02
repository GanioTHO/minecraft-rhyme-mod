package rymcraft;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Teksty z plików w modzie: gotowe zwrotki do Pisanki i odzywki bossów. */
public final class Texts {
    private static final Map<String, List<String[]>> SHEETS = load("/pisanki.txt", 2), BOSSES = load("/bossy.txt", 3);

    /** Ostatnie pole to wersy rozdzielone "/", wcześniejsze tworzą klucz. */
    private static Map<String, List<String[]>> load(String file, int keys) {
        Map<String, List<String[]>> m = new HashMap<>();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(Texts.class.getResourceAsStream(file), StandardCharsets.UTF_8))) {
            for (String l; (l = r.readLine()) != null; ) {
                if (l.isBlank() || l.startsWith("#")) continue;
                String[] f = l.split("\\|");
                m.computeIfAbsent(String.join("|", Arrays.copyOf(f, keys)), k -> new ArrayList<>()).add(f[keys].split("/"));
            }
        } catch (IOException e) { throw new UncheckedIOException(e); }
        return m;
    }

    /** Gotowa czwórka na temat bitwy. */
    public static String[] sheet(String topic, String lang, int seed) {
        List<String[]> l = SHEETS.getOrDefault(topic + "|" + lang, SHEETS.get("any|" + lang));
        return l.get(Math.floorMod(seed, l.size()));
    }
    public static Set<String> sheets() { return SHEETS.keySet(); }
    static String[] boss(String boss, String lang, String mood, int n) { List<String[]> l = BOSSES.get(boss + "|" + lang + "|" + mood); return l.get(Math.floorMod(n, l.size())); }
}
