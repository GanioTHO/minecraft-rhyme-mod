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

1. Wejdź do świata. Za pierwszym razem mod pobiera model głosu (190 MB), postęp widać w rogu ekranu. Potem działa lokalnie.
2. Wciśnij **K** → *Ustawienia → Moje*, wybierz z listy mikrofon i język rapowania, kliknij „Test mikrofonu”. Załóż słuchawki, żeby bit nie wpadał do mikrofonu.
3. Spójrz na zablokowany blok (kłódka przy celowniku pokazuje próg) i wciśnij **R**. Wymyśl 4 wersy, a po odliczaniu 4-3-2-1 nawijaj: jeden wers na jeden takt. W tekście musi paść nazwa bloku, może być odmieniona.
4. Po ocenie wyskakuje wynik. Przebijesz próg (albo rywali), to możesz kopać ten typ bloku.

**Z ekipą:** każdy ma moda. Ktoś otwiera świat dla sieci LAN, a reszta dołącza, albo stawiacie serwer Fabric 26.4.1 z modem i Fabric API w `mods`. Gdy ktoś zaczyna nawijać, **R** wchodzi do jego bitwy.

| Sterowanie | |
|---|---|
| **R** | nawijaj o blok, na który patrzysz, wejdź do trwającej bitwy, przyjmij rewanż albo poproś o niego zaraz po przegranej |
| **K** | menu: Bloki, Bitwy, Profil, Ustawienia |
| `/rymuj oak` (`/rap oak`) | nawijaj o konkretny typ bloku |
| `/kontestuj` (`/contest`) | wejdź do trwającej bitwy |
| `/rewanz` (`/rematch`) | rewanż |
| `/wynik 0…9` (`/verdict`) | zmiana wyniku: numer zwycięzcy, 0 = nikt |
| `/rymtest …` (`/raptest`) | narzędzia hosta i opa do testów: `odblokuj`, `zablokuj`, `cooldown`, `bitwa`, `wygrywa`, `przerwij` |

## Zasady

- Do bitwy może wejść dowolna liczba osób. Gdy dołączą wszyscy, którzy mogą, zaczyna się od razu. Każdy nawija po kolei swoje czwórki (domyślnie 2), liczy się średnia. Najlepszy bierze typ bloku, reszta ma cooldown (1–5 min zależnie od trudności).
- Kto nie nawinie nazwy bloku, nie może wygrać. Host może też włączyć słowo podawane przez moda: brak kosztuje 20 punktów.
- **Rewanż:** po przegranej możesz raz wyzwać zwycięzcę. Jeśli obroni, ma z tego bloku podwójny drop (tylko z bloków postawionych przez świat), a Ty podwójny cooldown. Jeśli wygrasz, też masz blok, a on nic nie traci.
- Każdy typ można z kimś skontestować raz. Potem gra się o niego solo i trzeba przebić próg. Każda nieudana próba solo obniża próg o 10%.
- **Zły wynik?** Host zmienia go w menu *Bitwy*. Gracze mogą to zrobić bez hosta, gdy zgodzą się wszyscy z bitwy.
- Zablokowane typy: dąb, brzoza, świerk, ziemia, piasek (łatwe), kamień, węgiel, żelazo (średnie), złoto, redstone (trudne), diament (hardkor). Lista jest w `BlockTypes.java`. W kreatywnym nic nie jest blokowane.
- *Ustawienia → Moje* zmienia każdy u siebie. *Ustawienia → Serwer* (progi, cooldowny, czwórki, czasy, tempo, bity, słowa) zmienia host albo op, działa od razu.
- Bity powstają w kodzie moda, bez sampli. Domyślnie losuje się z dziesięciu, host może wybrać jeden albo własną pulę. Wszyscy słyszą ten sam.

## Nagrania

Każda bitwa zapisuje się w folderze gry w `rymcraft-nawijki`: dźwięk każdej czwórki i `wynik.txt` z tekstem i punktami. W menu *Bitwy* można odsłuchać ostatnią bitwę i zagłosować na najlepsze wersy rywali.

Żeby inni mogli Cię odsłuchać, Twoje nagranie z bitwy trafia przez serwer gry do pozostałych graczy. Oba zachowania wyłączysz w *Ustawienia → Moje*. Nic nie jest wysyłane poza serwer, na którym grasz.

## Ocena

Rymy 35, flow 25, sens 20, punchline 20. Rymy liczone są po brzmieniu, flow po tym, jak sylaby siedzą w bicie.

Sens i punchline naprawdę ocenia dopiero darmowy lokalny model: jeśli na komputerze hosta działa [Ollama](https://ollama.com) z dowolnym modelem, mod użyje jej sam. Bez niej punchline się nie liczy, a „sens” sprawdza tylko, czy tekst jest na temat i się nie powtarza.

## Budowanie

Java 25: `./gradlew build` (plik w `build/libs`), testy oceny: `./gradlew coreTest`, wyniki przykładowych zwrotek: `./gradlew barsTest`. Instalator: `./gradlew installerPayload`, potem `go build` w `installer`. Drugi i trzeci klient do testów na jednym komputerze: `./gradlew runFriend`, `./gradlew runThird`.
