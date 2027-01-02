package main

import (
	"bytes"
	"encoding/base64"
	"encoding/json"
	"errors"
	"fmt"
	"io/fs"
	"os"
	"path"
	"path/filepath"
	"strings"
	"time"
)

const modJar, apiJar = "minecraft-rhyme-mod-", "fabric-api-"

var profileFiles = []string{"launcher_profiles.json", "launcher_profiles_microsoft_store.json"}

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
	if err := removeJars(mods, modJar); err != nil {
		return "", err
	}
	// Fabric API dla tej wersji gry zostaje, inne wyłączamy przez zmianę nazwy
	have := false
	for _, f := range jars(mods, apiJar) {
		if strings.HasSuffix(f, "+"+mcVersion()+".jar") {
			have = true
		} else if strings.HasSuffix(f, ".disabled") {
			continue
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
	err := fs.WalkDir(files, "payload/"+target, func(p string, d fs.DirEntry, err error) error {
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
		return errors.New("nie widzę Minecrafta w " + mc + ". Uruchom raz oficjalny launcher i spróbuj ponownie. Do innych launcherów są osobne instalatory")
	}

	// wersja Fabric, taka sama jak z oficjalnego instalatora
	prof, err := files.ReadFile("versions/" + target + "/fabric-profile.json")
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
	if err := removeJars(mods, modJar, apiJar); err != nil { // poprzednia wersja z tego instalatora
		return err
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

// editProfiles zmienia listę profili oficjalnego launchera, a poprzednią wersję pliku zostawia obok jako kopię.
func editProfiles(file string, edit func(map[string]any) error) error {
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
	if err := edit(profiles); err != nil {
		return err
	}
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

func addProfile(file, version, game string) error {
	return editProfiles(file, func(profiles map[string]any) error {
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
		return nil
	})
}

// jars zwraca pliki modów o danym początku nazwy, także wyłączone (.jar.disabled).
// Bez filepath.Glob, bo nazwy instancji bywają w nawiasach [ ].
func jars(mods, prefix string) (r []string) {
	l, _ := os.ReadDir(mods)
	for _, e := range l {
		if strings.HasPrefix(e.Name(), prefix) && strings.Contains(e.Name(), ".jar") && !e.IsDir() {
			r = append(r, filepath.Join(mods, e.Name()))
		}
	}
	return r
}

func removeJars(mods string, prefixes ...string) error {
	for _, p := range prefixes {
		for _, f := range jars(mods, p) {
			if err := os.Remove(f); err != nil {
				return fmt.Errorf("zamknij grę i spróbuj ponownie: %w", err)
			}
		}
	}
	return nil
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
