package main

import (
	"archive/zip"
	"bytes"
	"encoding/json"
	"errors"
	"os"
	"path/filepath"
	"strings"
)

// prismData zwraca folder danych Prism Launchera albo "".
func prismData() string {
	home, _ := os.UserHomeDir()
	for _, d := range []string{filepath.Join(appData(), "PrismLauncher"), filepath.Join(home, "scoop", "persist", "prismlauncher")} {
		if _, err := os.Stat(filepath.Join(d, "prismlauncher.cfg")); err == nil {
			return d
		}
	}
	return ""
}

func prismInstances(data string) string {
	dir := "instances"
	b, _ := os.ReadFile(filepath.Join(data, "prismlauncher.cfg"))
	for _, l := range strings.Split(string(b), "\n") {
		if v, ok := strings.CutPrefix(strings.TrimSpace(l), "InstanceDir="); ok && v != "" {
			dir = strings.ReplaceAll(strings.Trim(v, `"`), `\\`, `\`)
		}
	}
	if filepath.IsAbs(dir) {
		return dir
	}
	return filepath.Join(data, dir)
}

// prismGame wybiera folder gry tak jak Prism: "minecraft", a w starszych instancjach ".minecraft".
func prismGame(inst string) string {
	if _, err := os.Stat(filepath.Join(inst, "minecraft")); err != nil {
		if _, err := os.Stat(filepath.Join(inst, ".minecraft")); err == nil {
			return filepath.Join(inst, ".minecraft")
		}
	}
	return filepath.Join(inst, "minecraft")
}

// installPrism zakłada (albo aktualizuje) instancję "Rhyme Mod". Prism sam pobiera grę i Fabric według mmc-pack.json.
func installPrism(data string) error {
	if _, err := os.Stat(filepath.Join(data, "prismlauncher.cfg")); err != nil {
		return errors.New("nie widzę Prism Launchera. Uruchom go raz i spróbuj ponownie")
	}
	inst := filepath.Join(prismInstances(data), "Rhyme-Mod")
	mods := filepath.Join(prismGame(inst), "mods")
	if err := removeJars(mods, modJar, apiJar); err != nil {
		return err
	}
	if err := copyMods(mods, false); err != nil {
		return err
	}
	pack, _ := json.MarshalIndent(map[string]any{"formatVersion": 1, "components": []any{
		map[string]any{"uid": "net.minecraft", "version": mcVersion(), "important": true},
		map[string]any{"uid": "net.fabricmc.fabric-loader", "version": loaderVersion()},
	}}, "", "    ")
	icon, _ := files.ReadFile("icon.png")
	put := map[string][]byte{
		filepath.Join(inst, "mmc-pack.json"):          pack,
		filepath.Join(inst, marker):                   []byte("Tę instancję założył instalator Minecraft Rhyme Mod.\n"),
		filepath.Join(data, "icons", "rhyme-mod.png"): icon,
	}
	// instance.cfg na końcu, bo po nim Prism poznaje instancję; ustawień gracza nie nadpisujemy
	for n, b := range put {
		if err := write(n, b); err != nil {
			return err
		}
	}
	cfg := filepath.Join(inst, "instance.cfg")
	if _, err := os.Stat(cfg); err == nil {
		return nil
	}
	return write(cfg, []byte("[General]\nConfigVersion=1.3\nInstanceType=OneSix\niconKey=rhyme-mod\nname=Rhyme Mod\n"))
}

// installModrinth aktualizuje istniejące instancje, a gdy ich nie ma, otwiera w Modrinth App import paczki.
// Aplikacja trzyma listę instancji w bazie, więc samo założenie folderu by nie wystarczyło.
func installModrinth(mc string) (string, error) {
	updated := []string{}
	for _, f := range scan(mc) {
		if f.where == names["modrinth"] {
			if _, err := installMods(f.game); err != nil {
				return "", err
			}
			updated = append(updated, f.name)
		}
	}
	if len(updated) > 0 {
		return "Zaktualizowane instancje w Modrinth App: " + strings.Join(updated, ", ") + ".", nil
	}
	b, err := mrpack()
	if err != nil {
		return "", err
	}
	f := filepath.Join(appData(), "Rhyme Mod", "Rhyme-Mod-"+modVersion()+".mrpack")
	if err := write(f, b); err != nil {
		return "", err
	}
	if !openModrinth(f) {
		return "", errors.New("nie widzę Modrinth App. Jeśli ją masz, zaimportuj w niej ten plik:\n" + f)
	}
	return "Potwierdź import w Modrinth App, a potem uruchom instancję \"Rhyme Mod\".", nil
}

// mrpack składa paczkę w formacie Modrinth z plików wbudowanych w instalator.
func mrpack() ([]byte, error) {
	var out bytes.Buffer
	z := zip.NewWriter(&out)
	add := func(name string, b []byte) error {
		w, err := z.Create(name)
		if err == nil {
			_, err = w.Write(b)
		}
		return err
	}
	index, _ := json.Marshal(map[string]any{
		"formatVersion": 1, "game": "minecraft", "versionId": modVersion(), "name": "Rhyme Mod", "files": []any{},
		"summary":      "Rap into your mic to unlock Minecraft blocks.",
		"dependencies": map[string]string{"minecraft": mcVersion(), "fabric-loader": loaderVersion()},
	})
	if err := add("modrinth.index.json", index); err != nil {
		return nil, err
	}
	l, _ := files.ReadDir("payload/" + target)
	for _, e := range l {
		b, err := files.ReadFile("payload/" + target + "/" + e.Name())
		if err != nil {
			return nil, err
		}
		if err := add("overrides/mods/"+e.Name(), b); err != nil {
			return nil, err
		}
	}
	err := z.Close()
	return out.Bytes(), err
}
