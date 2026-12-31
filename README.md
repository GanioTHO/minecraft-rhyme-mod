# Minecraft Rhyme Mod

Mod do Minecrafta 26.4.1 (Fabric): bloki są zablokowane, dopóki nie **nawiniesz** o nich rymu do mikrofonu. Działa solo i na 2 graczy, po polsku i po angielsku, bez płatnych usług.

*Rap into your microphone to unlock block types. Polish and English, solo or 1v1, no paid services.*

## Instalacja

Każdy gracz instaluje moda u siebie. Wszystkie pliki są w **[Releases](../../releases/latest)**.

### Oficjalny Minecraft Launcher (Windows)

1. Zamknij launcher, uruchom `Rhyme-Mod-Installer.exe` i kliknij **Tak**. Instaluje Fabric, Fabric API i moda jako osobny profil, więc Twoje inne mody i światy zostają bez zmian.
2. W launcherze wybierz profil **Rhyme Mod** i kliknij Graj.

Profil ma własny folder `%APPDATA%\.minecraft\rhyme-mod`. Odinstalowanie: usuń ten folder i profil w launcherze.

### Prism Launcher, Modrinth App i inne z importem modpacków

Zaimportuj plik `Rhyme-Mod-….mrpack`. Launcher sam dobierze Minecrafta 26.4.1 i Fabric. W Prismie: *Add Instance → Import*. W Modrinth App: dodaj nową instancję z pliku.

### Dowolny inny launcher

1. Utwórz w nim instancję **Minecraft 26.4.1 z Fabric** (loader 0.20.1 lub nowszy) i uruchom ją raz.
2. Windows: uruchom `Rhyme-Mod-Installer.exe`, kliknij **Nie** i wskaż folder gry tej instancji. Instalator wgra moda i Fabric API.
3. Albo ręcznie: wrzuć do folderu `mods` plik `minecraft-rhyme-mod-….jar` i [Fabric API](https://modrinth.com/mod/fabric-api) dla 26.4.1.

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
