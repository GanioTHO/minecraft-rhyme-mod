import java.util.*;
import rymcraft.core.*;

/** Przykładowe zwrotki od słabych do mocnych, sam tekst. Sylaby każdego wersu rozkładamy równo w jego takcie; flow liczymy jako stałe 50. */
public class BarsTest {
    record Bar(String id, String lang, String block, String topic, String... lines) {}
    static final String WOOD = "drew drzew las siekier desk pień kor liś gałę wood tree log axe forest plank bark leaf chop dąb dęb oak";
    static final String MINE = "kilof kop jaskini rud piec skał pickaxe mine mining cave ore dig furnace rock kamie stone diam błysz skarb diamond shin żela iron steel miecz";
    static final Bar[] BARS = {
        new Bar("PL proza", "pl", "Dąb", WOOD, "wczoraj byłem u babci na obiedzie", "zjedliśmy rosół i drugie danie", "potem oglądałem mecz w telewizji", "i wróciłem autobusem do siebie"),
        new Bar("PL proza na temat", "pl", "Dąb", WOOD, "idę do lasu i ścinam drzewo", "potem robię z tego deski i stół", "siekiera jest już trochę zepsuta", "więc muszę zrobić sobie nową"),
        new Bar("PL częstochowskie", "pl", "Dąb", WOOD, "wziąłem siekierę i drzewo ściąłem", "potem te deski do domu wziąłem", "cały dzień w lesie sobie chodziłem", "i na wieczór do bazy wróciłem"),
        new Bar("PL to samo słowo", "pl", "Dąb", WOOD, "ja mam to drewno, dobre drewno", "wszyscy wiedzą że mam drewno", "ty byś chciał mieć takie drewno", "ale to jest moje drewno"),
        new Bar("PL proste rymy", "pl", "Dąb", WOOD, "wchodzę do lasu, siekiera w dłoni", "żaden dąb przede mną się nie obroni", "lecą gałęzie, lecą też liście", "zbieram to drewno i to oczywiście"),
        new Bar("PL mocne wielosylabowe", "pl", "Dąb", WOOD, "siekiera ostra, tnę te konary", "sypią się wióry, ty nie dasz wiary", "wchodzę do lasu, łamię bariery", "nie masz drewna, bo nie masz siekiery"),
        new Bar("PL punchline", "pl", "Diament", MINE, "kopię jak szalony, w jaskini jest ciemno", "ty masz kilof z drewna, nie wygrasz ze mną", "twoje rymy to żwir, moje to diamenty", "ja wychodzę bogaty, ty wychodzisz spięty"),
        new Bar("PL rymy nie na temat", "pl", "Dąb", WOOD, "jadę do miasta nową furą", "słońce się chowa gdzieś za chmurą", "w głośnikach leci stara płyta", "nikt mnie o drogę dziś nie pyta"),
        new Bar("PL bełkot z rymami", "pl", "Dąb", WOOD, "kot plot młot bot lot", "bania pania dania rania", "zupa lupa kupa dupa", "lala bala fala skala"),
        new Bar("PL asonanse", "pl", "Kamień", MINE, "mam twardy kamień, zaraz go rozwalę", "stoję tu na skale, a ty wcale", "kilof mi świeci, idę po rudę", "ty masz na twarzy tylko nudę"),
        new Bar("EN prose", "en", "Oak", WOOD, "yesterday I went to the grocery store", "and bought some milk and a loaf of bread", "then my brother called me about his car", "so I walked back home in the evening"),
        new Bar("EN simple", "en", "Oak", WOOD, "I walk in the forest with an axe in my hand", "I'm chopping these trees, I'm the king of the land", "you came for the oak but you came here too late", "I'm stacking the logs while you stand there and wait"),
        new Bar("EN multis", "en", "Stone", MINE, "pickaxe swinging, I'm breaking the stone", "you're shaking alone while I'm taking the throne", "deep in the cave where the lava is glowing", "my flow is a river, it never stops flowing"),
        new Bar("EN slant", "en", "Diamond", MINE, "I dig for diamonds deep in the night", "ore in the wall and it's shining so bright", "you got a wooden pick, that's a joke", "I got the diamonds, homie, you're broke"),
        new Bar("EN off topic", "en", "Oak", WOOD, "I drive through the city, the windows are down", "the best on the mic in the whole of this town", "my shoes are all white and my jacket is red", "you talk but nobody cares what you said"),
        new Bar("EN same word", "en", "Oak", WOOD, "I got the wood, I got the wood", "you know it's good, my wood is wood", "I love my wood, I need my wood", "everybody look at my wood"),
        // zestaw kontrolny: dopisany po strojeniu oceny
        new Bar("K PL proza", "pl", "Kamień", MINE, "ten kamień leży tu od wczoraj", "chciałbym go w końcu wykopać", "ale kilof mi się popsuł rano", "i muszę poczekać na kolegę"),
        new Bar("K PL średnie", "pl", "Kamień", MINE, "stoję przed skałą, kilof mam w ręku", "walę w ten kamień, nie czuję lęku", "ty tylko patrzysz, brakuje ci siły", "twoje marzenia się tu pokruszyły"),
        new Bar("K PL mocne", "pl", "Diament", MINE, "schodzę w głębiny, gdzie lawa się pali", "zbieram diamenty, a wyście przegrali", "ekipa z piachu, ja robię z kamienia", "nie masz kilofa i nie masz znaczenia"),
        new Bar("K EN prose", "en", "Stone", MINE, "this stone is really hard to break", "I think I need a better tool", "maybe tomorrow I will find some iron", "and then I can finally go home"),
        new Bar("K EN medium", "en", "Oak", WOOD, "one swing of the axe and the tree goes down", "I got the best wood in the whole damn town", "you're punching the bark with your bare little fist", "your name isn't even on the lumberjack list"),
        new Bar("K EN strong", "en", "Diamond", MINE, "I'm mining the treasure, you're whining for pressure", "I'm shining in leather, refining it better", "you're digging in gravel, you're looking unstable", "I'm bringing the diamonds right up to the table"),
    };

    static int total(Judge.Score s, int flow) { return s.total() == 0 ? 0 : (int) Math.min(25 + 2 * s.rhymes(), Math.round(0.65 * s.rhymes() + 0.35 * flow)); }

    static double[] onsets(Bar b, int bpm) {
        double bar = 240.0 / bpm;
        List<Double> o = new ArrayList<>();
        for (int i = 0; i < b.lines.length; i++) {
            int n = Phonetics.words(b.lines[i], b.lang).stream().mapToInt(Phonetics.Word::syllables).sum();
            for (int k = 0; k < n; k++) o.add(i * bar + k * bar * 0.85 / n);
        }
        return o.stream().mapToDouble(Double::doubleValue).toArray();
    }

    static final Map<String, String> SAID = Map.ofEntries(Map.entry("oak", "dąb dęb oak"), Map.entry("birch", "brzoz brzóz birch"), Map.entry("spruce", "świerk spruce"), Map.entry("dirt", "ziem dirt"), Map.entry("sand", "pias sand"), Map.entry("stone", "kamie stone"), Map.entry("coal", "węgiel węgl coal"), Map.entry("iron", "żelaz iron"), Map.entry("gold", "złot gold"), Map.entry("redstone", "redston"), Map.entry("diamond", "diament diamond"), Map.entry("nether", "nether"), Map.entry("end", "end$"),
        Map.entry("zombie", "zomb"), Map.entry("skeleton", "szkiel skelet"), Map.entry("creeper", "creeper"), Map.entry("enderman", "ender"), Map.entry("chest", "skrzyn chest"));

    /** Pisanki mają być dużo warte: każda gotowa zwrotka musi zawierać nazwę tematu i dobrze punktować. */
    static void sheets() throws Exception {
        int bad = 0;
        for (String l : java.nio.file.Files.readAllLines(java.nio.file.Path.of("src/main/resources/pisanki.txt"))) {
            if (l.startsWith("#") || l.isBlank()) continue;
            String[] f = l.split("\\|");
            Bar b = new Bar(f[0] + " " + f[1], f[1], "", "", f[2].split("/"));
            Judge.Score s = Judge.judge(new Judge.Take(String.join(" ", b.lines), b.lang, onsets(b, 90), 90, 4), List.of(SAID.getOrDefault(f[0], f[0]).split(" ")));
            boolean said = !SAID.containsKey(f[0]) || Words.says(String.join(" ", b.lines), b.lang, List.of(SAID.get(f[0]).split(" "))), ok = b.lines.length == 4 && said && total(s, 80) >= switch (f[0]) { case "diamond", "end" -> 78; case "gold", "redstone", "nether" -> 76; default -> 70; };
            if (!ok) { bad++; System.out.println("SŁABA PISANKA " + b.id + ": rymy " + s.rhymes() + ", razem " + total(s, 80) + (said ? "" : ", brak nazwy") + " | " + s.comment() + " | " + f[2]); }
        }
        System.out.println(bad == 0 ? "Pisanki: wszystkie mocne" : "Pisanki do poprawy: " + bad);
    }

    public static void main(String[] a) throws Exception {
        if (a.length == 0) sheets();
        if (a.length > 0) { // tabela do wklejenia
            System.out.println("| zwrotka | rymy | wynik |\n|---|---|---|");
            for (Bar b : BARS) {
                Judge.Score s = Judge.judge(new Judge.Take(String.join(" ", b.lines), b.lang, onsets(b, 90), 90, 4), List.of(b.topic.split(" ")));
                System.out.printf("| **%s** (%s): %s | %d | **%d** |%n", b.id.replace("K ", "kontrolna, "), b.block, String.join(" / ", b.lines), s.rhymes(), total(s, 50));
            }
            return;
        }
        System.out.printf("%-26s %5s %7s %7s  %s%n", "zwrotka", "rymy", "flow50", "flow80", "końce wersów / komentarz");
        for (Bar b : BARS) {
            Judge.Score s = Judge.judge(new Judge.Take(String.join(" ", b.lines), b.lang, onsets(b, 90), 90, 4), List.of(b.topic.split(" ")));
            boolean split = true;
            StringBuilder ends = new StringBuilder();
            for (int i = 0; i < s.lines().size(); i++) {
                String l = s.lines().get(i), e = l.substring(l.lastIndexOf(' ') + 1);
                ends.append(e).append(' ');
                if (i < b.lines.length && !b.lines[i].toLowerCase().replaceAll("[^\\p{L}' ]", "").endsWith(e)) split = false;
            }
            System.out.printf("%-26s %5d %7d %7d  %s%s| %s%n", b.id, s.rhymes(), total(s, 50), total(s, 80), ends, split ? "" : "(ZŁY PODZIAŁ) ", s.comment());
        }
    }
}
