# Minecraft Rhyme Mod
- MC 26.4.1, Fabric, Java 25. `src/main` = serwer i wspólne, `src/client` = HUD, ustawienia, mikrofon, Whisper.
- `core/` (Phonetics, Judge, LocalAi) nie zależy od Minecrafta; testy: `./gradlew coreTest`. Zasady bitwy: `Game.java`, bloki: `BlockTypes.java`.
- Klient wysyła tekst + czasy sylab, serwer ocenia. Jeden pakiet JSON `Msg` w obie strony.
- Test bez mikrofonu: `-Drymcraft.fakeMic=plik.wav` (16 kHz mono, od początku odliczania).
- Commity bez atrybucji Claude (życzenie właściciela).
- Później: rewanż (obrona = x2 drop, wyzywający podwójny cooldown) i tryb 2 na 2 na zmianę.
- `installer/` (Go) = 4 pliki .exe z jednego kodu (`-X main.launcher=official|prism|modrinth|other`): `launchers.go` Prism i Modrinth, `found.go` szukanie i usuwanie starych instalacji. Ikona i manifest: w `installer/res` uruchom `x86_64-w64-mingw32-windres --preprocessor=cat -O coff -o ../res_windows_amd64.syso app.rc`. Paczka: `./gradlew mrpack` (`modpack/`). Tag `v*` buduje exe i robi Release (GitHub Actions, Windows). Zmiana wersji MC/Fabric: `gradle.properties` + `installer/fabric-profile.json` (z meta.fabricmc.net).
- Wygląd: `Ui.java` (kolory, panele), `BattleHud`, `SettingsScreen`. Po zmianach oceny uruchom `barsTest`.
