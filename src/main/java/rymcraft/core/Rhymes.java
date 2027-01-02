package rymcraft.core;

import java.util.*;

/** Podpowiedzi na Kartce z rymami: najlepsze rymy i asonanse do słowa, szukane po brzmieniu w małym słowniku. */
public final class Rhymes {
    private static final String[] PL = ("""
        ząb głąb rąb zrąb schab klomb gołąb skąd stąd błąd rząd prąd sąd kąt wąż mąż ksiądz pieniądz dom tom złom grom atom koza łoza groza proza poza doza dłoń koń broń toń słoń skroń goń choroba ozdoba żałoba
        wierch zmierzch wiersz pierz śnieg bieg brzeg szereg zabieg człowiek dowiek kłamie ramię znamię siemię ziemię ramiona imiona plemię brzemię strzemię zmienia ceni pieni kieszeni jesieni zieleni korzeni marzeń
        obiad miasto ciasto hasło masło pasmo jasno ciasno własność jasność piach strach dach gmach zamach krach blask wrzask trzask lasek obrazek przekazek wyrazem razem głazem gazem żelazem dłonie promień płomień rzemień jęczmień grzebień strumień kamień
        zamień ramień wspomnień dźwięk lęk wdzięk pęk sęk jęk wiek ściek lek stek człek dzięgiel cegieł szczegół żagiel nagiel rubel kubeł węzeł węgieł tygiel igieł żelazo ślazo płazo obrazo gazą razą bazą skazą złoto błoto młoto cnoto robotą ochotą piechotą tęsknotą głupotą hołotą sobotą oto
        zwrot lot kot płot pot młot błot grzmot kłopot łopot stop trop chłop snop krok mrok wzrok skok tłok blok smok sok rok bok tok szok stok amok sześć pięść część treść wieść powieść boleść teść kreść cześć gest test protest kwiat świat brat grat kat bat temat klimat format automat
        diament lament zamęt testament atrament parlament fundament ornament moment cement talent patent talerz parter charakter bohater krater teatr wiatr nether kelner fraer partner trener szeryf taryf bit hit mit zachwyt szczyt byt zgrzyt spryt kredyt
        zombie bombie trąbie głębie gołębie ząbie klombie szkielet portret bilet kotlet sztylet pamflet fotel hotel model creeper sweter skuter komputer router krater lider bieder snajper skaner flirter enderman kaman barman talizman kapelan kompan taran baran
        skrzynka cynka rynka szynka blondynka dziewczynka godzinka maszynka roślinka pocztówka lodówka żarówka główka wędrówka stówka kryjówka makówka stawka ławka trawka zabawka sprawka słuchawka poprawka strzykawka ustawka wystawka
        rap trap map łap kap zap mapa łapa trampa lampa rampa rana ściana brama plama drama tama gama dama mama sława zabawa trawa lawa kawa sprawa obawa rozprawa naprawa wyprawa oprawa prawa głowa mowa krowa nowa słowa połowa umowa budowa rozmowa osnowa podkowa
        ręka męka udręka sarenka sukienka piosenka łazienka noga droga trwoga podłoga załoga wroga boga oko roko głęboko wysoko szeroko daleko mleko wieko piekło ciekło serce kobierce mordercę szydercę moc noc koc pomoc przemoc owoc wieczór przechwór twór zbiór wór mur sznur chór tchórz kurz róż
        siła chwila mila bila dożyła tyła mogiła żyła kobyła przyszłość miłość litość zazdrość wolność dolność skłonność łąka mąka bąka rozłąka zajączka gwiazda jazda odjazda pojazda król ból stół dół wół muł kół anioł kościół żywioł wesele niedziele wiele cele fele przyjaciele czarodzieje dzieje nadzieje
        ulica tablica granica kamienica tajemnica stolica ośmiornica błyskawica świeca kobieca siekiera afera kariera bariera maniera literatura kultura natura chmura góra dziura skóra góry chmury mury kury bzdury korona strona wrona ochrona zasłona ona obrona żona
        honor tenor motor autor sensor horror kolor potwór otwór utwór taniec koniec goniec kaganiec skazaniec posłaniec szaniec rumieniec śmieci dzieci leci sieci świeci trzeci papier rapier pazur lazur glazur azur wazon sezon bizon balkon wagon dragon patron szampon
        fala skala sala gala szala cała mała biała strzała skała chwała miała działała kasa klasa trasa masa rasa prasa lina mina kina godzina rodzina dolina ruina glina szyna maszyna drużyna dziewczyna przyczyna kraina malina kabina lawina
        rola kontrola wola pola dola fasola konsola gola szkoła czoła koła stodoła wesoła pszczoła para wiara kara miara ofiara stara szara gitara chmara forma norma reforma platforma wojna spokojna hojna moda woda przygoda szkoda zgoda pogoda uroda broda młoda nagroda zagroda
        rada zdrada gromada wada parada blokada szuflada lada opada muzyka technika panika logika taktyka polityka krytyka fabryka unika wynika znika nauka sztuka szuka puka stuka kruka wnuka oszuka hałas dałaś grałaś miałaś brałaś pałac działacz badacz
        prezent procent student dokument instrument eksperyment argument element ekipa lipa grypa stypa piana zmiana śmietana kolana wygrana znana""").split("\\s+");
    private static final String[] EN = ("""
        oak smoke joke broke spoke folk cloak choke stroke birch church search perch lurch spruce juice loose truce goose excuse produce reduce dirt hurt shirt alert flirt dessert skirt expert sand hand land band stand brand planned demand command understand
        stone throne alone phone bone zone grown known unknown microphone coal goal soul role control hole patrol bowl stroll iron lion tyrant silent giant rely on pylon gold cold bold told old hold rolled controlled sold untold red bread dead head instead thread ahead spread
        redstone headstone wedstone diamond island violence silence science reliance alliance nether weather leather feather together whether forever clever never end friend bend send pretend defend depend trend weekend spend zombie calmly tommy army
        skeleton gelatin element elegant relevant creeper deeper sleeper keeper reaper cheaper beeper enderman tenderman spiderman hammer man chest best test rest nest west guest quest request invest heart start smart part art chart apart dart
        night light fight right sight bright tight tonight might flight rap trap map snap clap slap gap wrap tap beat heat street feet meet seat repeat complete flow show glow throw snow slow know though below bro rhyme time crime climb prime lime grime dime
        mic spike strike hike bike like psych king ring sing bring string swing thing everything crown town down clown brown drown around ground sound pound found round profound game name fame flame same claim shame aim blame rain pain chain brain train plane lane insane
        fire wire desire liar higher tire empire inspire ice dice nice price slice twice advice device deep sleep keep steep sheep creep jeep sleepless power hour flower tower shower devour sour cave brave grave wave save slave behave gave face place race space case base chase grace
        blood flood mud stud bud block shock rock clock lock knock stock flock gate fate hate late great wait state straight dragon wagon flagon stage page rage cage age sage engage door floor more war store core score before ignore roar star far car bar scar guitar radar
        mine line shine fine wine sign design pine divine online plan fan van scan ban ran clan""").split("\\s+");

    public record Tip(List<String> rhymes, List<String> near) {}

    public static Tip suggest(String lang, String word) {
        List<Phonetics.Word> w = Phonetics.words(word, lang);
        record Hit(String s, double v) {}
        List<Hit> l = new ArrayList<>();
        for (String s : new LinkedHashSet<>(Arrays.asList(lang.equals("en") ? EN : PL)))
            if (!s.equalsIgnoreCase(word)) l.add(new Hit(s, Phonetics.rhyme(w, Phonetics.words(s, lang)).strength() + 0.06 * Math.min(4, tail(s, word))));
        l.sort(Comparator.comparingDouble(h -> -h.v));
        List<String> r = new ArrayList<>(l.stream().limit(3).map(Hit::s).toList()), n = new ArrayList<>();
        for (Hit h : l) if (!r.contains(h.s) && h.v < 0.95 && n.size() < 2) n.add(h.s);
        return new Tip(r, n);
    }

    /** Ile ostatnich liter jest wspólnych: rozstrzyga między rymami o podobnym brzmieniu. */
    private static int tail(String a, String b) {
        int n = 0;
        while (n < a.length() && n < b.length() && a.charAt(a.length() - 1 - n) == Character.toLowerCase(b.charAt(b.length() - 1 - n))) n++;
        return n;
    }
}
