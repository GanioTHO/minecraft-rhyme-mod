package main

import (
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
