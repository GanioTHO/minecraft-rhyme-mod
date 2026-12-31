// Instalator Minecraft Rhyme Mod. Dla oficjalnego launchera dodaje osobny profil "Rhyme Mod"
// z Fabric, Fabric API i modem i nie rusza istniejących modów, światów ani profili.
// Dla innych launcherów wgrywa moda i Fabric API do wskazanego folderu gry.
package main

import (
	"bytes"
	"embed"
	"encoding/base64"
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

//go:embed fabric-profile.json icon.png payload
var files embed.FS

const title = "Minecraft Rhyme Mod"

var profileFiles = []string{"launcher_profiles.json", "launcher_profiles_microsoft_store.json"}

func main() {
	dir := flag.String("dir", filepath.Join(os.Getenv("APPDATA"), ".minecraft"), "folder .minecraft")
	folder := flag.String("folder", "", "folder gry innego launchera (tylko pliki modów)")
	quiet := flag.Bool("quiet", false, "bez okienek")
	flag.Parse()
	if *quiet {
		var err error
		if *folder != "" {
			_, err = installMods(*folder)
		} else {
			err = install(*dir)
		}
		if err != nil {
			fmt.Fprintln(os.Stderr, err)
			os.Exit(1)
		}
		return
	}
	done := ""
	switch choose("Używasz oficjalnego Minecraft Launchera?\n\nTAK: powstanie osobny profil \"Rhyme Mod\" razem z Fabric. Twoje mody, światy i profile zostają bez zmian.\n\nNIE: wskażesz folder gry z innego launchera (instancja Fabric " + mcVersion() + ").\n\nDo you use the official Minecraft Launcher? No = pick another launcher's game folder.") {
	case yes:
		for launcherRunning() {
			if !retry("Zamknij Minecraft Launcher i kliknij \"Ponów próbę\".\n\nClose the Minecraft Launcher, then click Retry.") {
				return
			}
		}
		if err := install(*dir); err != nil {
			fail("Nie udało się zainstalować:\n" + err.Error())
			os.Exit(1)
		}
		done = "Otwórz Minecraft Launcher, wybierz profil \"Rhyme Mod\" i kliknij Graj."
	case no:
		f := pickFolder("Wskaż folder gry (ten, w którym jest folder \"mods\"). / Pick the game folder.")
		if f == "" {
			return
		}
		mods, err := installMods(f)
		if err != nil {
			fail("Nie udało się zainstalować:\n" + err.Error())
			os.Exit(1)
		}
		done = "Mod jest w:\n" + mods + "\n\nUruchom w swoim launcherze tę instancję (Minecraft " + mcVersion() + " z Fabric)."
	default:
		return
	}
	note := ""
	if err := ensureRuntime(); err != nil {
		note = "\n\nUwaga: rozpoznawanie głosu potrzebuje jeszcze Visual C++ Redistributable:\nhttps://aka.ms/vs/17/release/vc_redist.x64.exe\n(" + err.Error() + ")"
	}
	info("Gotowe! " + done + "\n\nW grze: K = ustawienia i test mikrofonu, R = nawijka." + note)
}

type answer int

const (
	cancel answer = iota
	yes
	no
)

// mcVersion to wersja gry z profilu Fabric, np. "26.4.1".
func mcVersion() string {
	var v struct{ InheritsFrom string }
	b, _ := files.ReadFile("fabric-profile.json")
	_ = json.Unmarshal(b, &v)
	return v.InheritsFrom
}

// installMods wgrywa moda i Fabric API do folderu gry innego launchera. Cudzych plików nie kasuje.
func installMods(game string) (string, error) {
	if strings.EqualFold(filepath.Base(game), "mods") {
		game = filepath.Dir(game)
	}
	known := false
	for _, n := range []string{"mods", "options.txt", "saves", "config", "versions", "resourcepacks"} {
		if _, err := os.Stat(filepath.Join(game, n)); err == nil {
			known = true
		}
	}
	if !known {
		return "", errors.New(game + " nie wygląda na folder gry. Uruchom tę instancję raz w launcherze albo wskaż folder, w którym jest \"mods\"")
	}
	mods := filepath.Join(game, "mods")
	old, _ := filepath.Glob(filepath.Join(mods, "minecraft-rhyme-mod-*.jar"))
	for _, f := range old {
		if err := os.Remove(f); err != nil {
			return "", fmt.Errorf("zamknij grę i spróbuj ponownie: %w", err)
		}
	}
	// Fabric API dla tej wersji gry zostaje, inne wyłączamy przez zmianę nazwy
	have := false
	apis, _ := filepath.Glob(filepath.Join(mods, "fabric-api-*.jar"))
	for _, f := range apis {
		if strings.HasSuffix(f, "+"+mcVersion()+".jar") {
			have = true
		} else if err := os.Rename(f, f+".disabled"); err != nil {
			return "", fmt.Errorf("zamknij grę i spróbuj ponownie: %w", err)
		}
	}
	return mods, copyMods(mods, have)
}

// copyMods wypakowuje jary z instalatora i czyści pamięć podręczną Fabric. Po nagłym resecie komputera
// zostają w niej ucięte pliki ("zip END header not found"); Fabric odtwarza ją sam przy starcie gry.
// Z tego samego powodu usuwa pliki ustawień, w których zostały same zera.
func copyMods(mods string, skipAPI bool) error {
	game := filepath.Dir(mods)
	if err := os.RemoveAll(filepath.Join(game, ".fabric", "processedMods")); err != nil {
		return fmt.Errorf("zamknij grę i spróbuj ponownie: %w", err)
	}
	for _, f := range []string{"options.txt", "realms_persistence.json", "data/fabric_default_resource_packs.json"} {
		f = filepath.Join(game, filepath.FromSlash(f))
		if b, err := os.ReadFile(f); err == nil && len(b) > 0 && len(bytes.Trim(b, "\x00")) == 0 {
			if err := os.Remove(f); err != nil {
				return err
			}
		}
	}
	n := 0
	err := fs.WalkDir(files, "payload", func(p string, d fs.DirEntry, err error) error {
		if err != nil || d.IsDir() || !strings.HasSuffix(p, ".jar") {
			return err
		}
		n++
		if skipAPI && strings.HasPrefix(d.Name(), "fabric-api-") {
			return nil
		}
		b, err := files.ReadFile(p)
		if err != nil {
			return err
		}
		return write(filepath.Join(mods, path.Base(p)), b)
	})
	if err == nil && n < 2 {
		err = errors.New("instalator jest niekompletny (brak plików moda)")
	}
	return err
}

func install(mc string) error {
	found := []string{}
	for _, f := range profileFiles {
		if _, err := os.Stat(filepath.Join(mc, f)); err == nil {
			found = append(found, f)
		}
	}
	if len(found) == 0 {
		return errors.New("nie widzę Minecrafta w " + mc + ". Uruchom raz oficjalny launcher i spróbuj ponownie, a jeśli masz inny launcher, wybierz NIE i wskaż jego folder gry")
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
	if err := copyMods(mods, false); err != nil {
		return err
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
		p = map[string]any{"created": now}
		profiles["rhyme-mod"] = p
	}
	// "Jukebox" z wersji 0.2.0 nie istnieje w launcherze; ikony wybranej przez gracza nie ruszamy
	if i, _ := p["icon"].(string); i == "" || i == "Jukebox" || strings.HasPrefix(i, "data:") {
		png, err := files.ReadFile("icon.png")
		if err != nil {
			return err
		}
		p["icon"] = "data:image/png;base64," + base64.StdEncoding.EncodeToString(png)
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
	f, err := os.Create(tmp)
	if err != nil {
		return err
	}
	_, err = f.Write(b)
	if err := errors.Join(err, f.Sync(), f.Close()); err != nil {
		return err
	}
	return os.Rename(tmp, name)
}
