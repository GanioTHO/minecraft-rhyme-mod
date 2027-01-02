package main

import (
	"archive/zip"
	"bytes"
	"encoding/base64"
	"encoding/json"
	"image/png"
	"os"
	"path/filepath"
	"strings"
	"testing"
)

func TestInstall(t *testing.T) {
	t.Setenv("APPDATA", t.TempDir())
	mc := t.TempDir()
	if install(mc) == nil {
		t.Fatal("powinien być błąd bez launchera")
	}
	put := func(n, s string) {
		if err := write(filepath.Join(mc, n), []byte(s)); err != nil {
			t.Fatal(err)
		}
	}
	put("launcher_profiles.json", `{"profiles":{"abc":{"name":"Mój <profil>","lastVersionId":"latest-release"},"rhyme-mod":{"icon":"Jukebox"}},"settings":{"x":true},"version":6}`)
	put("options.txt", "fov:0.5\n")
	put("mods/inny.jar", "x")
	put("rhyme-mod/mods/minecraft-rhyme-mod-0.0.1.jar", "stary")
	put("rhyme-mod/mods/dodatkowy.jar", "zostaje")
	put("rhyme-mod/.fabric/processedMods/uciety.jar", "")
	put("rhyme-mod/saves/swiat/level.dat", "świat")
	put("rhyme-mod/realms_persistence.json", "\x00\x00\x00")
	put("rhyme-mod/data/fabric_default_resource_packs.json", "ok")
	for i := 0; i < 2; i++ { // druga instalacja to aktualizacja
		if err := install(mc); err != nil {
			t.Fatal(err)
		}
	}
	var r struct {
		Version  int
		Settings map[string]any
		Profiles map[string]map[string]string
	}
	b, _ := os.ReadFile(filepath.Join(mc, "launcher_profiles.json"))
	if err := json.Unmarshal(b, &r); err != nil {
		t.Fatal(err)
	}
	p := r.Profiles["rhyme-mod"]
	if r.Version != 6 || r.Settings["x"] != true || r.Profiles["abc"]["name"] != "Mój <profil>" || p["gameDir"] != filepath.Join(mc, "rhyme-mod") {
		t.Fatalf("zły plik profili: %s", b)
	}
	raw, err := base64.StdEncoding.DecodeString(strings.TrimPrefix(p["icon"], "data:image/png;base64,"))
	if _, e := png.Decode(bytes.NewReader(raw)); err != nil || e != nil {
		t.Fatal("zła ikona", err, e)
	}
	vj, err := os.ReadFile(filepath.Join(mc, "versions", p["lastVersionId"], p["lastVersionId"]+".json"))
	if err != nil || !json.Valid(vj) {
		t.Fatal("brak wersji Fabric", err)
	}
	count := func(g string) int { m, _ := filepath.Glob(filepath.Join(mc, g)); return len(m) }
	if count("rhyme-mod/.fabric/processedMods") != 0 || count("rhyme-mod/saves/swiat/level.dat") != 1 {
		t.Fatal("cache ma zniknąć, świat zostać")
	}
	if count("rhyme-mod/realms_persistence.json") != 0 || count("rhyme-mod/data/fabric_default_resource_packs.json") != 1 {
		t.Fatal("tylko wyzerowane pliki mają zniknąć")
	}
	if count("rhyme-mod/mods/minecraft-rhyme-mod-*.jar") != 1 || count("rhyme-mod/mods/fabric-api-*.jar") != 1 || count("rhyme-mod/mods/*.jar") != 3 || count("mods/*.jar") != 1 || count("rhyme-mod/options.txt") != 1 {
		t.Fatal("złe pliki modów")
	}
}

func TestInstallMods(t *testing.T) {
	dir := t.TempDir()
	if _, err := installMods(dir); err == nil {
		t.Fatal("pusty folder to nie folder gry")
	}
	api := "fabric-api-9.9.9+" + mcVersion() + ".jar"
	put := func(n string) {
		if err := write(filepath.Join(dir, "mods", n), []byte("x")); err != nil {
			t.Fatal(err)
		}
	}
	exists := func(n string) bool { m, _ := filepath.Glob(filepath.Join(dir, "mods", n)); return len(m) == 1 }
	put("sodium.jar")
	put("fabric-api-0.1.0+1.21.jar")
	put("minecraft-rhyme-mod-0.0.1.jar")
	if _, err := installMods(filepath.Join(dir, "mods")); err != nil { // wskazany folder mods też działa
		t.Fatal(err)
	}
	if !exists("sodium.jar") || !exists("fabric-api-0.1.0+1.21.jar.disabled") || !exists("fabric-api-*.jar") || !exists("minecraft-rhyme-mod-*.jar") || exists("minecraft-rhyme-mod-0.0.1.jar") {
		t.Fatal("złe pliki po instalacji")
	}
	old, _ := filepath.Glob(filepath.Join(dir, "mods", "fabric-api-*.jar"))
	_ = os.Remove(old[0])
	put(api)
	if _, err := installMods(dir); err != nil {
		t.Fatal(err)
	}
	if b, _ := os.ReadFile(filepath.Join(dir, "mods", api)); string(b) != "x" || !exists("fabric-api-*.jar") {
		t.Fatal("własne Fabric API gracza powinno zostać")
	}
}

func TestScanAndRemove(t *testing.T) {
	app, home := t.TempDir(), t.TempDir()
	t.Setenv("APPDATA", app)
	t.Setenv("HOME", home)
	t.Setenv("USERPROFILE", home)
	mc := filepath.Join(app, ".minecraft")
	put := func(n, s string) {
		if err := write(filepath.Join(app, filepath.FromSlash(n)), []byte(s)); err != nil {
			t.Fatal(err)
		}
	}
	has := func(n string) bool { _, err := os.Stat(filepath.Join(app, filepath.FromSlash(n))); return err == nil }
	if len(scan(mc)) != 0 {
		t.Fatal("pusty komputer")
	}
	put(".minecraft/launcher_profiles.json", `{"profiles":{"abc":{"name":"Mój"}}}`)
	put(".minecraft/mods/minecraft-rhyme-mod-0.1.0.jar", "ręcznie")
	put(".minecraft/saves/stary/level.dat", "świat")
	put("PrismLauncher/prismlauncher.cfg", "[General]\nInstanceDir=moje\n")
	put("PrismLauncher/moje/[1.21] x/.minecraft/mods/minecraft-rhyme-mod-0.2.0.jar", "x")
	put("PrismLauncher/moje/[1.21] x/.minecraft/mods/fabric-api-1.jar", "x")
	put("ModrinthApp/profiles/Rhyme Mod/mods/minecraft-rhyme-mod-0.2.1.jar.disabled", "x")
	if err := install(mc); err != nil {
		t.Fatal(err)
	}
	for i := 0; i < 2; i++ {
		if err := installPrism(prismData()); err != nil {
			t.Fatal(err)
		}
	}
	other := filepath.Join(home, "inny")
	if err := write(filepath.Join(other, "mods", "sodium.jar"), nil); err != nil {
		t.Fatal(err)
	}
	launcher = "other"
	defer func() { launcher = "official" }()
	if _, err := run(mc, other, true); err != nil {
		t.Fatal(err)
	}
	by := map[string]found{}
	for _, f := range scan(mc) {
		by[f.String()] = f
	}
	v := modVersion()
	for _, n := range []string{"Oficjalny launcher: profil Rhyme Mod (" + v + ")", "Oficjalny launcher: główny folder gry (0.1.0)", "Prism Launcher: Rhyme-Mod (" + v + ")", "Prism Launcher: [1.21] x (0.2.0)", "Modrinth App: Rhyme Mod (0.2.1)", "Inny launcher: inny (" + v + ")"} {
		if _, ok := by[n]; !ok {
			t.Fatalf("nie znalazł %q w %v", n, by)
		}
	}
	if len(by) != 6 {
		t.Fatal("za dużo wyników", by)
	}
	var pack struct {
		Components []struct{ UID, Version string }
	}
	b, _ := os.ReadFile(filepath.Join(app, "PrismLauncher", "moje", "Rhyme-Mod", "mmc-pack.json"))
	if json.Unmarshal(b, &pack) != nil || len(pack.Components) != 2 || pack.Components[0].Version != mcVersion() || pack.Components[1].Version != loaderVersion() || strings.Count(loaderVersion(), ".") != 2 {
		t.Fatalf("zły mmc-pack: %s", b)
	}

	put(".minecraft/rhyme-mod/saves/a/level.dat", "świat")
	put(".minecraft/rhyme-mod/rymcraft-models/m.bin", "model")
	put("PrismLauncher/moje/Rhyme-Mod/minecraft/logs/latest.log", "log")
	for n, f := range by {
		if f.plan() == "" {
			t.Fatal(n)
		}
		if err := f.remove(mc, false); err != nil {
			t.Fatal(n, err)
		}
	}
	if l := scan(mc); len(l) != 0 {
		t.Fatal("zostały", l)
	}
	for n, want := range map[string]bool{
		".minecraft/rhyme-mod/saves/a/level.dat":                       true,
		".minecraft/rhyme-mod/rymcraft-models":                         false,
		".minecraft/saves/stary/level.dat":                             true,
		"PrismLauncher/moje/Rhyme-Mod":                                 false,
		"PrismLauncher/moje/[1.21] x/.minecraft/mods/fabric-api-1.jar": true,
		"ModrinthApp/profiles/Rhyme Mod/mods":                          true,
	} {
		if has(n) != want {
			t.Fatal(n, "powinno być:", want)
		}
	}
	if _, err := os.Stat(filepath.Join(other, "mods", "sodium.jar")); err != nil {
		t.Fatal("cudzy mod zniknął")
	}
	b, _ = os.ReadFile(filepath.Join(mc, "launcher_profiles.json"))
	if strings.Contains(string(b), "rhyme-mod") || !strings.Contains(string(b), "Mój") {
		t.Fatalf("złe profile: %s", b)
	}
}

// Nowa wersja sprząta po starszych: modele i ustawienia przechodzą do nowej, rzeczy gracza zostają na miejscu.
func TestClean(t *testing.T) {
	app := t.TempDir()
	t.Setenv("APPDATA", app)
	t.Setenv("HOME", app)
	t.Setenv("USERPROFILE", app)
	mc := filepath.Join(app, ".minecraft")
	put := func(n, s string) {
		if err := write(filepath.Join(app, filepath.FromSlash(n)), []byte(s)); err != nil {
			t.Fatal(err)
		}
	}
	has := func(n string) bool { _, err := os.Stat(filepath.Join(app, filepath.FromSlash(n))); return err == nil }
	put(".minecraft/launcher_profiles.json", `{"profiles":{}}`)
	put(".minecraft/mods/minecraft-rhyme-mod-0.1.0.jar", "x")
	put(".minecraft/mods/inny.jar", "x")
	put(".minecraft/rymcraft-models/ggml-small-q5_1.bin", "model")
	put(".minecraft/rymcraft-models/ggml-base-q5_1.bin.part", "urwany")
	put(".minecraft/rymcraft-nawijki/a/wynik.txt", "wers")
	put(".minecraft/config/rymcraft-client.json", `{"mic":"USB","model":"small-q5_1"}`)
	put("ModrinthApp/profiles/Rhyme Mod/mods/minecraft-rhyme-mod-0.2.0.jar", "x")
	put("ModrinthApp/profiles/Rhyme Mod/rymcraft-models/ggml-base-q5_1.bin", "stary model")
	put("ModrinthApp/profiles/Rhyme Mod/saves/a/level.dat", "świat")
	put("Rhyme Mod/Rhyme-Mod-0.2.1.mrpack", "x")
	if err := install(mc); err != nil {
		t.Fatal(err)
	}
	if o := outdated(mc); len(o) != 2 {
		t.Fatal("starsze wersje:", o)
	}
	gone, err := clean(mc, true)
	if err != nil || len(gone) != 2 || len(scan(mc)) != 1 {
		t.Fatal(gone, err, scan(mc))
	}
	for n, want := range map[string]bool{
		".minecraft/rhyme-mod/rymcraft-models/ggml-small-q5_1.bin": true,
		".minecraft/rhyme-mod/rymcraft-models/ggml-base-q5_1.bin":  false,
		".minecraft/rhyme-mod/config/rymcraft-client.json":         true,
		".minecraft/rymcraft-models":                               false,
		".minecraft/rymcraft-nawijki/a/wynik.txt":                  true,
		".minecraft/mods/inny.jar":                                 true,
		"ModrinthApp/profiles/Rhyme Mod/saves/a/level.dat":         true,
		"ModrinthApp/profiles/Rhyme Mod/rymcraft-models":           false,
		"Rhyme Mod/Rhyme-Mod-0.2.1.mrpack":                         false,
	} {
		if has(n) != want {
			t.Fatal(n, "powinno być:", want)
		}
	}
	// odinstalowanie z odznaczonym modelem zostawia model i nawijki
	put(".minecraft/rhyme-mod/rymcraft-nawijki/b/wynik.txt", "wers")
	if err := scan(mc)[0].remove(mc, true); err != nil || !has(".minecraft/rhyme-mod/rymcraft-models/ggml-small-q5_1.bin") || !has(".minecraft/rhyme-mod/rymcraft-nawijki/b/wynik.txt") || len(scan(mc)) != 0 {
		t.Fatal("model i nawijki miały zostać", err)
	}
	if compare("0.10.0", "0.9.1") <= 0 || compare("0.3.0", "0.3.0") != 0 || len(supported()) == 0 || target != supported()[0] {
		t.Fatal("porównywanie wersji")
	}
}

func TestMrpack(t *testing.T) {
	b, err := mrpack()
	if err != nil {
		t.Fatal(err)
	}
	z, err := zip.NewReader(bytes.NewReader(b), int64(len(b)))
	if err != nil || len(z.File) != 3 || z.File[0].Name != "modrinth.index.json" {
		t.Fatal("zła paczka", err)
	}
}
