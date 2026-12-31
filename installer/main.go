// Instalator Minecraft Rhyme Mod: dodaje do oficjalnego launchera osobny profil "Rhyme Mod"
// z Fabric, Fabric API i modem. Nie rusza istniejących modów, światów ani profili.
package main

import (
	"bytes"
	"embed"
	"encoding/json"
	"errors"
	"flag"
	"fmt"
	"io/fs"
	"os"
	"path"
	"path/filepath"
	"strings"
	"time"
)

//go:embed fabric-profile.json payload
var files embed.FS

const title = "Minecraft Rhyme Mod"

var profileFiles = []string{"launcher_profiles.json", "launcher_profiles_microsoft_store.json"}

func main() {
	dir := flag.String("dir", filepath.Join(os.Getenv("APPDATA"), ".minecraft"), "folder .minecraft")
	quiet := flag.Bool("quiet", false, "bez okienek")
	flag.Parse()
	if *quiet {
		if err := install(*dir); err != nil {
			fmt.Fprintln(os.Stderr, err)
			os.Exit(1)
		}
		return
	}
	if !confirm("Zainstalować moda razem z Fabric?\n\nPowstanie osobny profil \"Rhyme Mod\" w launcherze. Twoje mody, światy i inne profile zostają bez zmian.\n\nInstall the mod together with Fabric?") {
		return
	}
	for launcherRunning() {
		if !retry("Zamknij Minecraft Launcher i kliknij \"Ponów próbę\".\n\nClose the Minecraft Launcher, then click Retry.") {
			return
		}
	}
	if err := install(*dir); err != nil {
		fail("Nie udało się zainstalować:\n" + err.Error())
		os.Exit(1)
	}
	note := ""
	if err := ensureRuntime(); err != nil {
		note = "\n\nUwaga: rozpoznawanie głosu potrzebuje jeszcze Visual C++ Redistributable:\nhttps://aka.ms/vs/17/release/vc_redist.x64.exe\n(" + err.Error() + ")"
	}
	info("Gotowe! Otwórz Minecraft Launcher, wybierz profil \"Rhyme Mod\" i kliknij Graj.\n\nW grze: K = ustawienia i test mikrofonu, R = nawijka." + note)
}

func install(mc string) error {
	found := []string{}
	for _, f := range profileFiles {
		if _, err := os.Stat(filepath.Join(mc, f)); err == nil {
			found = append(found, f)
		}
	}
	if len(found) == 0 {
		return errors.New("nie widzę Minecrafta w " + mc + ". Uruchom raz oficjalny launcher i spróbuj ponownie")
	}

	// wersja Fabric, taka sama jak z oficjalnego instalatora
	prof, err := files.ReadFile("fabric-profile.json")
	if err != nil {
		return err
	}
	var v struct{ ID string }
	if err := json.Unmarshal(prof, &v); err != nil {
		return err
	}
	vdir := filepath.Join(mc, "versions", v.ID)
	if err := write(filepath.Join(vdir, v.ID+".json"), prof); err != nil {
		return err
	}
	if err := write(filepath.Join(vdir, v.ID+".jar"), nil); err != nil { // launcher oczekuje pliku jar obok jsona
		return err
	}

	// osobny folder gry, więc stare mody z .minecraft/mods nie przeszkadzają
	game := filepath.Join(mc, "rhyme-mod")
	mods := filepath.Join(game, "mods")
	for _, p := range []string{"minecraft-rhyme-mod-*.jar", "fabric-api-*.jar"} { // poprzednia wersja z tego instalatora
		old, _ := filepath.Glob(filepath.Join(mods, p))
		for _, f := range old {
			if err := os.Remove(f); err != nil {
				return fmt.Errorf("zamknij grę i spróbuj ponownie: %w", err)
			}
		}
	}
	n := 0
	err = fs.WalkDir(files, "payload", func(p string, d fs.DirEntry, err error) error {
		if err != nil || d.IsDir() || !strings.HasSuffix(p, ".jar") {
			return err
		}
		b, err := files.ReadFile(p)
		if err != nil {
			return err
		}
		n++
		return write(filepath.Join(mods, path.Base(p)), b)
	})
	if err != nil {
		return err
	}
	if n < 2 {
		return errors.New("instalator jest niekompletny (brak plików moda)")
	}
	// przenosi sterowanie i grafikę z głównej gry, ale tylko za pierwszym razem
	if b, err := os.ReadFile(filepath.Join(mc, "options.txt")); err == nil {
		if _, err := os.Stat(filepath.Join(game, "options.txt")); errors.Is(err, fs.ErrNotExist) {
			if err := write(filepath.Join(game, "options.txt"), b); err != nil {
				return err
			}
		}
	}
	for _, f := range found {
		if err := addProfile(filepath.Join(mc, f), v.ID, game); err != nil {
			return fmt.Errorf("%s: %w", f, err)
		}
	}
	return nil
}

func addProfile(file, version, game string) error {
	b, err := os.ReadFile(file)
	if err != nil {
		return err
	}
	root := map[string]any{}
	d := json.NewDecoder(bytes.NewReader(b))
	d.UseNumber()
	if err := d.Decode(&root); err != nil {
		return err
	}
	profiles, ok := root["profiles"].(map[string]any)
	if !ok {
		profiles = map[string]any{}
		root["profiles"] = profiles
	}
	now := time.Now().UTC().Format("2006-01-02T15:04:05.000Z")
	p, ok := profiles["rhyme-mod"].(map[string]any)
	if !ok {
		p = map[string]any{"created": now, "icon": "Jukebox"}
		profiles["rhyme-mod"] = p
	}
	p["name"], p["type"], p["lastUsed"], p["lastVersionId"], p["gameDir"] = "Rhyme Mod", "custom", now, version, game
	var out bytes.Buffer
	e := json.NewEncoder(&out)
	e.SetEscapeHTML(false)
	e.SetIndent("", "  ")
	if err := e.Encode(root); err != nil {
		return err
	}
	if err := write(file+".rhyme-mod.bak", b); err != nil {
		return err
	}
	return write(file, out.Bytes())
}

// write zapisuje przez plik tymczasowy, żeby przerwany zapis nie zostawił połowy pliku.
func write(name string, b []byte) error {
	if err := os.MkdirAll(filepath.Dir(name), 0o755); err != nil {
		return err
	}
	tmp := name + ".tmp"
	if err := os.WriteFile(tmp, b, 0o644); err != nil {
		return err
	}
	return os.Rename(tmp, name)
}
