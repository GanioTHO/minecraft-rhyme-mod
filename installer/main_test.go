package main

import (
	"encoding/json"
	"os"
	"path/filepath"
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
	put("launcher_profiles.json", `{"profiles":{"abc":{"name":"Mój <profil>","lastVersionId":"latest-release"}},"settings":{"x":true},"version":6}`)
	put("options.txt", "fov:0.5\n")
	put("mods/inny.jar", "x")
	put("rhyme-mod/mods/minecraft-rhyme-mod-0.0.1.jar", "stary")
	put("rhyme-mod/mods/dodatkowy.jar", "zostaje")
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
	vj, err := os.ReadFile(filepath.Join(mc, "versions", p["lastVersionId"], p["lastVersionId"]+".json"))
	if err != nil || !json.Valid(vj) {
		t.Fatal("brak wersji Fabric", err)
	}
	count := func(g string) int { m, _ := filepath.Glob(filepath.Join(mc, g)); return len(m) }
	if count("rhyme-mod/mods/minecraft-rhyme-mod-*.jar") != 1 || count("rhyme-mod/mods/fabric-api-*.jar") != 1 || count("rhyme-mod/mods/*.jar") != 3 || count("mods/*.jar") != 1 || count("rhyme-mod/options.txt") != 1 {
		t.Fatal("złe pliki modów")
	}
}
