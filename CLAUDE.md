# Minecraft Rhyme Mod
- MC 26.4.1, Fabric, Java 25. `src/main` = serwer i wspólne, `src/client` = HUD, menu, mikrofon, Whisper, nagrania.
- `core/` (Phonetics, Judge, Words, Beats, LocalAi) nie zależy od Minecrafta; testy: `./gradlew coreTest`. Przebieg i zasady bitwy: `Game.java` + `Battle.java` (Outcome pamięta stan sprzed wyniku, więc wynik da się zmienić), stan gracza `PlayerData`, `Placed` = bloki postawione ręcznie (bez x2), bloki: `BlockTypes.java`.
- Klient wysyła tekst + czasy sylab, serwer ocenia. Jeden pakiet JSON `Msg` w obie strony, nagrania osobno w `Clip`.
- Test bez mikrofonu: `-Drymcraft.fakeMic=plik.wav` (16 kHz mono, od początku odliczania).
- Commity bez atrybucji Claude (życzenie właściciela).
- Ekrany bez drugiego gracza: menu → Ustawienia → Testy (podgląd VS i wyników) albo `/rymtest`. Następne: voice chat i kilka bitew naraz (`Game.battles` to już lista).
- `installer/` (Go) = 4 pliki .exe z jednego kodu (`-X main.launcher=official|prism|modrinth|other`): `launchers.go` Prism i Modrinth, `found.go` szukanie i usuwanie starych instalacji. Ikona i manifest: w `installer/res` uruchom `x86_64-w64-mingw32-windres --preprocessor=cat -O coff -o ../res_windows_amd64.syso app.rc`. Paczka: `./gradlew mrpack` (`modpack/`). Tag `v*` buduje exe i robi Release (GitHub Actions, Windows). Zmiana wersji MC/Fabric: `gradle.properties` + `installer/versions/<mc>/fabric-profile.json` (z meta.fabricmc.net); instalator pokazuje wszystkie wersje z `versions/`.
- Wygląd: `Ui.java` (cała paleta, jasna i ciemna), `BattleHud`, `MenuScreen`, `AimHud`. Tekst na panelach przez `Ui.text` (bez cienia). Po zmianach oceny uruchom `barsTest`.
