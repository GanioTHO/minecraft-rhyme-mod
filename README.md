# Minecraft Rhyme Mod

Mod do Minecrafta 26.4.1 (Fabric): bloki są zablokowane, dopóki nie **nawiniesz** o nich rymu do mikrofonu. Działa solo i w dowolną liczbę osób, po polsku i po angielsku, bez płatnych usług.

*Rap into your microphone to unlock block types. Polish and English, solo or against any number of friends, no paid services.*

## Instalacja

Każdy gracz instaluje moda u siebie. Wszystkie pliki są w **[Releases](../../releases/latest)**.

### Windows

Pobierz plik dla swojego launchera, uruchom go i kliknij **Zainstaluj**:

| Launcher | Plik | Co robi |
|---|---|---|
| Oficjalny Minecraft Launcher | `Rhyme-Mod-Official-Launcher.exe` | dodaje profil **Rhyme Mod** z Fabric, w osobnym folderze `%APPDATA%\.minecraft\rhyme-mod` |
| Prism Launcher | `Rhyme-Mod-Prism-Launcher.exe` | dodaje instancję **Rhyme Mod** z Fabric |
| Modrinth App | `Rhyme-Mod-Modrinth-App.exe` | otwiera w aplikacji import paczki, trzeba go potwierdzić |
| Inny | `Rhyme-Mod-Other-Launcher.exe` | wgrywa moda i Fabric API do wskazanego folderu gry. Najpierw utwórz w launcherze instancję **Minecraft 26.4.1 z Fabric** (0.20.1 lub nowszy) i uruchom ją raz |

Twoje inne mody, światy i profile zostają bez zmian. W oknie wybierasz też wersję Minecrafta (na razie jest tylko 26.4.1).

**Aktualizacja:** uruchom nowszy plik. Domyślnie usuwa starsze wersje moda z innych miejsc razem z ich modelami głosu, a używany model i ustawienia przenosi. Możesz to odznaczyć.

**Usuwanie:** każdy z tych plików znajduje wcześniejsze instalacje moda (oficjalny launcher, Prism, Modrinth App, CurseForge, ATLauncher, GDLauncher i foldery wskazane ręcznie). Kliknij **Usuń instalację**, a zobaczysz, co zniknie. Światy, zrzuty ekranu, nagrane nawijki i inne mody zostają. Model głosu usuwa się razem z modem, chyba że to odznaczysz.

### Mac i Linux

Zaimportuj `Rhyme-Mod-….mrpack` w Prism Launcherze (*Add Instance → Import*) albo w Modrinth App.

### Ręcznie

Wrzuć do folderu `mods` plik `minecraft-rhyme-mod-….jar` i [Fabric API](https://modrinth.com/mod/fabric-api) dla 26.4.1.

### Gdy coś nie działa

- **Windows ostrzega przed plikiem exe:** nie jest podpisany płatnym certyfikatem. *Więcej informacji → Uruchom mimo to*.
- **„zip END header not found” przy starcie:** komputer wyłączył się w trakcie pracy gry i uszkodził pliki tymczasowe Fabric. Uruchom instalator jeszcze raz albo usuń folder `.fabric/processedMods` w folderze gry.
- **Mikrofon milczy:** *Ustawienia Windows → Prywatność → Mikrofon* musi pozwalać na dostęp aplikacjom klasycznym.
- **Mac:** oficjalny launcher nie prosi o dostęp do mikrofonu, użyj Prism Launchera.
- **Model głosu się nie ładuje (Windows):** doinstaluj [Visual C++ Redistributable x64](https://aka.ms/vs/17/release/vc_redist.x64.exe).

## Jak grać

1. Wejdź do świata. Za pierwszym razem mod pobiera model głosu (190 MB), postęp widać w rogu ekranu. Potem działa lokalnie. Przy pierwszym wejściu na serwer zobaczysz też informację, że bitwy są nagrywane.
2. Wciśnij **K** → *Ustawienia → Moje*, wybierz mikrofon i kliknij „Test mikrofonu”. Załóż słuchawki, żeby bit nie wpadał do mikrofonu.
3. Spójrz na zablokowany blok (kłódka przy celowniku pokazuje próg) i wciśnij **R**. Wymyśl 4 wersy, a po odliczaniu 4-3-2-1 nawijaj: jeden wers na jeden takt. W tekście musi paść nazwa bloku, może być odmieniona.
4. Przebijesz próg (albo rywali), to możesz kopać ten typ bloku.

**Z ekipą:** każdy ma moda. Ktoś otwiera świat dla sieci LAN, a reszta dołącza, albo stawiacie serwer Fabric 26.4.1 z modem i Fabric API w `mods`. Gdy ktoś zaczyna nawijać, **R** wchodzi do jego bitwy. Kilka bitew może trwać naraz, widać i słychać tę najbliższą.

| Klawisz | |
|---|---|
| **R** | nawijaj o to, na co patrzysz (blok, portal, skrzynka), dołącz do bitwy, przyjmij wyzwanie albo poproś o rewanż zaraz po przegranej |
| **Shift + R** | zdejmij hasło ze swojej skrzynki albo rzuć creeperem z głowy |
| **K** | menu: Bloki, Bitwy, Drzewko, Profil, Ustawienia |
| **V** | wycisz mikrofon w rozmowie (albo mów, gdy wybierzesz „na klawisz”) |
| **J** | następny split zegara speedrun |

Mod nie dodaje żadnych komend, wszystko jest w menu **K**.

## Zasady

- Do bitwy może wejść dowolna liczba osób. Gdy dołączą wszyscy, którzy mogą, zaczyna się od razu. Każdy nawija po kolei swoje czwórki (domyślnie 2), liczy się średnia. Najlepszy bierze typ bloku, reszta ma cooldown (1–5 min zależnie od trudności).
- **Solo** grasz przeciw blokowi: jego wynik to próg. Nieudana próba daje połowę zwykłego cooldownu i obniża próg o 10%.
- Kto nie nawinie nazwy bloku, nie może wygrać. Host może też włączyć słowo podawane przez moda: brak kosztuje 20 punktów.
- **Rewanż:** po przegranej możesz raz wyzwać zwycięzcę. Jeśli obroni, ma z tego bloku podwójny drop (tylko z bloków postawionych przez świat), a Ty podwójny cooldown. Jeśli wygrasz, też masz blok, a on nic nie traci.
- Każdy typ można z kimś skontestować raz. Potem gra się o niego solo.
- **Zły wynik?** Zmiana w menu *Bitwy* wchodzi, gdy zgodzą się wszyscy z bitwy, a przy solo wszyscy na serwerze.
- Zablokowane typy: dąb, brzoza, świerk, ziemia, piasek (łatwe), kamień, węgiel, żelazo (średnie), złoto, redstone, Nether (trudne), diament, End (hardkor). W kreatywnym nic nie jest blokowane.

## Co jeszcze jest w świecie

Każdą z tych rzeczy host wyłącza osobno w *Ustawienia → Tryby*, a „Tryb prosty” zostawia same bitwy o bloki.

- **Respect i tytuły:** wygrane z ludźmi dają najwięcej, bossy jeszcze więcej, moby mniej, bloki trochę i tylko raz. Kto zrobi coś pierwszy na serwerze, dostaje więcej (domyślnie x2). Słaba zwrotka nie daje nic, a przegrana nic nie zabiera. Najlepsza trójka ma kolor nicku, znacznik TOP i większy drop. Tytuły widać też na liście graczy (Tab).
- **Drzewko:** lepsze craftingi odblokowujesz za Respect. Kilka pól wypada tylko z ustawek. Listę zmienisz w `config/rymcraft-drzewko.json`.
- **Nether i End:** portal działa dopiero po wygranej walce o wymiar.
- **Bossy** (warden, wither, strażnik głębin, smok): broń nie działa. **R** w pobliżu przenosi ekipę na osobną arenę. Nawijacie na zmianę i unikacie ataków, a boss odpowiada swoimi wersami. Dobra czwórka go rani, słaba leczy. Za kolejne wygrane jest 50, 40, 30, a potem 20 Respectu i do 20 za Twój udział w obrażeniach.
- **Moby** czasem zamiast atakować wyzywają na rymy i same nawijają pierwsze. Wygrana daje głowę i kilka razy większy drop, przegrana kończy się dalszym atakiem. Pokonanego creepera możesz założyć na głowę i rzucić prawym przyciskiem.
- **Ustawki:** co jakiś czas między graczami wyrasta scena, strzałka na ekranie prowadzi na miejsce. Zaczyna się od razu, gdy są wszyscy, a jedna osoba wygrywa walkowerem. Sceny nie da się zniszczyć i nie ma na niej PvP. Coś dostaje każdy, kto przyjdzie, a lepsza połowa wybiera crafting z drzewka.
- **Pisanka** (z ustawek i mobów): prawy klik w bitwie pokazuje gotowy wers i rymy. Cztery na jedną bitwę dają całą zwrotkę.
- **Skrzynka na hasło:** przycisk nad otwartą skrzynką albo **R**. Progiem jest wynik Twojej czwórki i nie spada po nieudanych próbach. W oknie skrzynki go podbijesz albo dasz komuś dostęp. Blokada kosztuje 10 Respectu, wraca, gdy ktoś ją przebije. Zamkniętej skrzynki nie da się rozbić ani wysadzić.
- **Bitwy o stawkę:** serce albo przedmiot z ręki, *Bitwy → Wyzwanie*. Druga strona musi się zgodzić. Serca liczą się najwyżej do 3 w górę i 3 w dół.
- **Speedrun:** wspólny zegar z własnymi splitami, *Ustawienia → Speedrun*.

## Głos w grze

Nawijki słychać na żywo, a bit u każdego słuchacza rusza tak, żeby głos wszedł dokładnie w swoje miejsce. W *Ustawienia → Moje* możesz dodać zwykłą rozmowę z bliska albo wszystko wyłączyć. Jeśli gadacie na Discordzie, zostaw „tylko nawijki” i na czas bitwy wyciszcie Discorda, inaczej usłyszycie się podwójnie.

## Ustawienia

*Moje* zmienia każdy u siebie: mikrofon, język menu, jasny lub ciemny wygląd, animacje, głośności, ukrywanie cudzych bitew, tryb nagrywania filmu (okno 16:9 albo pionowe). *Serwer*, *Tryby* i *Testy* zmienia host, op albo gracz wskazany przez hosta jako admin moda. Tam są progi, cooldowny, czwórki, tempo, bity, język rapu i surowość oceny.

Bity powstają w kodzie moda, bez sampli. Domyślnie losuje się z dziesięciu, host może wybrać jeden albo własną pulę.

## Nagrania

Mod nagrywa tylko nawijki w bitwie (widać wtedy napis NAGRYWAM), nigdy zwykłej rozmowy.

- **Historia:** serwer zapisuje każdą bitwę w folderze świata, w `rymcraft-bitwy`. W *Bitwy → Historia* widzisz wszystkie od swojego pierwszego wejścia na serwer, także te, na których Cię nie było.
- **Udostępnianie:** domyślnie nawijki wszystkich trafiają do wspólnej historii. Gdy host wyłączy „Globalne udostępnianie nawijek”, każdy decyduje o swoich.
- **U Ciebie:** swoje bitwy masz też w folderze gry w `rymcraft-nawijki`, razem z tekstem i punktami. Wyłączysz to w *Ustawienia → Moje*.

Nic nie jest wysyłane poza serwer, na którym grasz.

## Ocena

Rymy 65, flow 35. Rymy liczone są po brzmieniu w całej zwrotce, także wielosylabowe i w środku wersu, a flow po tym, jak sylaby siedzą w bicie. Bez rymów wynik nie przekroczy 25. Host wybiera ocenę łagodną, normalną albo surową.

W *Bitwy → A/B* słuchasz dwóch zwrotek i wybierasz lepszą, a pod wynikiem możesz wpisać, co nie gra. Jedno i drugie zapisuje się na serwerze (`porownania.jsonl`, `opinie.jsonl` w `rymcraft-bitwy`) i służy do strojenia oceny.

Sens i punchline ocenia tylko darmowy lokalny model: jeśli na komputerze hosta działa [Ollama](https://ollama.com), mod użyje jej sam, a wagi zmienią się na rymy 35, flow 25, sens 20, punchline 20. Bez niej te dwie rzeczy się nie liczą.

## Budowanie

Java 25: `./gradlew build` (plik w `build/libs`), testy oceny: `./gradlew coreTest`, wyniki przykładowych zwrotek: `./gradlew barsTest`. Instalator: `./gradlew installerPayload`, potem `go build` w `installer`. Drugi i trzeci klient do testów na jednym komputerze: `./gradlew runFriend`, `./gradlew runThird`.
