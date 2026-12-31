# Minecraft Rhyme Mod

Mod do Minecrafta 26.4.1 (Fabric): bloki są zablokowane, dopóki nie **nawiniesz** o nich rymu do mikrofonu. Działa solo i na 2 graczy, po polsku i po angielsku, bez płatnych usług.

*Rap into your microphone to unlock block types. Polish and English, solo or 1v1, no paid services.*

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

Twoje inne mody, światy i profile zostają bez zmian. Aktualizacja: uruchom nowszy plik.

**Usuwanie:** każdy z tych plików znajduje wcześniejsze instalacje moda (oficjalny launcher, Prism, Modrinth App, CurseForge, ATLauncher, GDLauncher i foldery wskazane ręcznie). Kliknij **Usuń instalację**, a zobaczysz, co zniknie. Światy, zrzuty ekranu i inne mody zostają.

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
2. Wciśnij **K**, wybierz mikrofon, język rapu i kliknij „Test mikrofonu”. Załóż słuchawki, żeby bit nie wpadał do mikrofonu.
3. Spójrz na zablokowany blok (np. dąb) i wciśnij **R**. Wymyśl 4 wersy, a po odliczaniu 4-3-2-1 nawijaj: jeden wers na jeden takt.
4. Po ocenie wyskakuje wynik. Przebijesz próg (albo rywala), to możesz kopać ten typ bloku.

**We dwóch:** obaj macie moda. Jeden otwiera świat dla sieci LAN i drugi dołącza, albo stawiacie serwer Fabric 26.4.1 z modem i Fabric API w `mods`. Gdy kumpel zaczyna nawijać, **R** wchodzi do jego bitwy.

| Sterowanie | |
|---|---|
| **R** | nawijaj o blok, na który patrzysz, albo wejdź do trwającej bitwy |
| **K** | ustawienia |
| `/rymuj oak` (albo `/rap oak`) | nawijaj o konkretny typ bloku |
| `/kontestuj` (albo `/contest`) | wejdź do trwającej bitwy |

## Zasady

- Spójrz na zablokowany blok i wciśnij **R** (albo `/rymuj`, `/rymuj oak`). Masz 10 s na wymyślenie i 4 takty na nawinięcie.
- Drugi gracz może wejść do bitwy: **R**, `/kontestuj` albo kliknięcie na czacie. Lepsza zwrotka bierze typ bloku, przegrany ma cooldown (1–5 min zależnie od trudności).
- Dany typ można komuś skontestować raz. Potem gra o niego solo i musi przebić próg. Każda nieudana próba solo obniża próg o 10%.
- Zablokowane typy: dąb, brzoza, świerk, ziemia, piasek (łatwe), kamień, węgiel, żelazo (średnie), złoto, redstone (trudne), diament (hardkor). Lista jest w `BlockTypes.java`.
- W kreatywnym nic nie jest blokowane.
- Progi, cooldowny, tempo bitu i czas na kontestowanie zmienia w grze host albo op. Działa od razu, także na trwające cooldowny.

## Ocena

Rymy 35, flow 25, sens 20, punchline 20. Rymy liczone są po brzmieniu, flow po tym, jak sylaby siedzą w bicie.

Sens i punchline naprawdę ocenia dopiero darmowy lokalny model: jeśli na komputerze hosta działa [Ollama](https://ollama.com) z dowolnym modelem, mod użyje jej sam. Bez niej punchline się nie liczy, a „sens” sprawdza tylko, czy tekst jest na temat i się nie powtarza.

## Budowanie

Java 25: `./gradlew build` (plik w `build/libs`), testy oceny: `./gradlew coreTest`, wyniki przykładowych zwrotek: `./gradlew barsTest`. Instalator: `./gradlew installerPayload`, potem `go build` w `installer`. Drugi klient do testów na jednym komputerze: `./gradlew runFriend`.
