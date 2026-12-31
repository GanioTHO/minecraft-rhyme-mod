# Minecraft Rhyme Mod

Mod do Minecrafta 26.4.1 (Fabric): bloki są zablokowane, dopóki nie **nawiniesz** o nich rymu do mikrofonu. Działa solo i na 2 graczy, po polsku i po angielsku, bez płatnych usług.

*Rap into your microphone to unlock block types. Polish and English, solo or 1v1, no paid services.*

## Instalacja (Windows, każdy gracz)

1. Zamknij Minecraft Launcher i uruchom **[Rhyme-Mod-Installer.exe](../../releases/latest)**. Instaluje Fabric, Fabric API i moda jako osobny profil, więc Twoje inne mody i światy zostają bez zmian.
2. Windows może pokazać ostrzeżenie, bo plik nie jest podpisany płatnym certyfikatem: *Więcej informacji → Uruchom mimo to*.
3. W launcherze wybierz profil **Rhyme Mod** i kliknij Graj. Przy pierwszym wejściu do świata mod pobierze model głosu (190 MB, jeden raz). Potem działa lokalnie.
4. **K** otwiera ustawienia: wybierz mikrofon i kliknij „Test mikrofonu”. Graj w słuchawkach, żeby bit nie wpadał do mikrofonu.

Mikrofon milczy? *Ustawienia Windows → Prywatność → Mikrofon* musi pozwalać na dostęp aplikacjom klasycznym.

Profil ma własny folder `%APPDATA%\.minecraft\rhyme-mod`. Odinstalowanie: usuń ten folder i profil w launcherze.

**Ręcznie / Mac:** [Fabric Loader](https://fabricmc.net/use/installer/) i [Fabric API](https://modrinth.com/mod/fabric-api) dla 26.4.1 plus plik `.jar` z [Releases](../../releases) do folderu `mods`. Na Macu oficjalny launcher nie prosi o dostęp do mikrofonu, użyj np. Prism Launchera.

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
