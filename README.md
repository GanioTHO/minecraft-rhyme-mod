# Minecraft Rhyme Mod

Mod do Minecrafta 26.4.1 (Fabric): bloki są zablokowane, dopóki nie **nawiniesz** o nich rymu do mikrofonu. Działa solo i na 2 graczy, po polsku i po angielsku, bez płatnych usług.

*Rap into your microphone to unlock block types. Polish and English, solo or 1v1, no paid services.*

## Instalacja (Windows, każdy gracz)

1. Zainstaluj [Fabric Loader](https://fabricmc.net/use/installer/) dla Minecrafta **26.4.1**.
2. Do folderu `%APPDATA%\.minecraft\mods` wrzuć [Fabric API](https://modrinth.com/mod/fabric-api) dla 26.4.1 oraz plik `minecraft-rhyme-mod-….jar` z [Releases](../../releases).
3. Odpal profil Fabric. Przy pierwszym wejściu do świata mod pobierze model głosu (190 MB, jeden raz). Potem rozpoznawanie działa lokalnie.
4. Windows: *Ustawienia → Prywatność → Mikrofon* musi pozwalać na dostęp aplikacjom klasycznym.
5. Jeśli model głosu nie chce się załadować, doinstaluj [Visual C++ Redistributable x64](https://aka.ms/vs/17/release/vc_redist.x64.exe).
6. **K** otwiera ustawienia. Wybierz mikrofon i kliknij „Test mikrofonu”. Graj w słuchawkach, żeby bit nie wpadał do mikrofonu.

Mac: oficjalny launcher nie prosi o dostęp do mikrofonu, użyj np. Prism Launchera.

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

Java 25: `./gradlew build` (plik w `build/libs`), testy oceny: `./gradlew coreTest`. Drugi klient do testów na jednym komputerze: `./gradlew runFriend`.
