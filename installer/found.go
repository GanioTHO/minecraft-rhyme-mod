package main

import (
	"encoding/json"
	"errors"
	"fmt"
	"os"
	"path/filepath"
	"strings"
)

// found to miejsce, w którym jest już mod.
type found struct {
	where, name, version string
	game                 string // folder gry
	root                 string // folder instancji; to samo co game poza Prismem
	ours                 bool   // cały folder założył ten instalator
}

func (f found) String() string {
	s := f.where
	if f.name != "" {
		s += ": " + f.name
	}
	return s + " (" + f.version + ")"
}

const marker = ".rhyme-mod-installer" // zostawiany w instancji Prisma założonej przez instalator

// scan szuka moda w znanych launcherach i w folderach, do których instalator już coś wgrał.
func scan(mc string) (r []found) {
	seen := map[string]bool{}
	add := func(f found) {
		f.game = filepath.Clean(f.game)
		if f.root == "" {
			f.root = f.game
		}
		j := jars(filepath.Join(f.game, "mods"), modJar)
		if k := strings.ToLower(f.game); len(j) > 0 && !seen[k] {
			seen[k] = true
			f.version = jarVersion(j[0])
			r = append(r, f)
		}
	}
	official := names["official"]
	add(found{where: official, name: "profil Rhyme Mod", game: filepath.Join(mc, "rhyme-mod"), ours: true})
	add(found{where: official, name: "główny folder gry", game: mc})
	for _, p := range profileFiles {
		var v struct {
			Profiles map[string]struct{ Name, GameDir string }
		}
		b, _ := os.ReadFile(filepath.Join(mc, p))
		_ = json.Unmarshal(b, &v)
		for _, p := range v.Profiles {
			if p.GameDir != "" {
				add(found{where: official, name: "profil " + p.Name, game: p.GameDir})
			}
		}
	}
	each := func(dir string, f func(name, path string)) {
		l, _ := os.ReadDir(dir)
		for _, e := range l {
			f(e.Name(), filepath.Join(dir, e.Name()))
		}
	}
	if d := prismData(); d != "" {
		each(prismInstances(d), func(n, p string) {
			_, err := os.Stat(filepath.Join(p, marker))
			add(found{where: names["prism"], name: n, game: prismGame(p), root: p, ours: err == nil})
		})
	}
	home, _ := os.UserHomeDir()
	for _, l := range [][3]string{
		{names["modrinth"], filepath.Join(appData(), "ModrinthApp", "profiles")},
		{names["modrinth"], filepath.Join(appData(), "com.modrinth.theseus", "profiles")},
		{"CurseForge", filepath.Join(home, "curseforge", "minecraft", "Instances")},
		{"ATLauncher", filepath.Join(appData(), "ATLauncher", "instances")},
		{"GDLauncher", filepath.Join(appData(), "gdlauncher_carbon", "data", "instances"), "instance"},
	} {
		each(l[1], func(n, p string) { add(found{where: l[0], name: n, game: filepath.Join(p, l[2])}) })
	}
	b, _ := os.ReadFile(installsFile())
	for _, g := range strings.Split(string(b), "\n") {
		if g != "" {
			add(found{where: names["other"], name: filepath.Base(g), game: g})
		}
	}
	return r
}

func installsFile() string { return filepath.Join(appData(), "Rhyme Mod", "installs.txt") }

// remember zapisuje folder wskazany ręcznie, żeby następny instalator umiał go znaleźć.
func remember(game string) {
	b, _ := os.ReadFile(installsFile())
	if !strings.Contains("\n"+string(b), "\n"+game+"\n") {
		_ = write(installsFile(), append(b, game+"\n"...))
	}
}

// keeps wylicza rzeczy gracza, przez które folder musi zostać.
func (f found) keeps() (r []string) {
	for _, d := range [][2]string{{"saves", "światy"}, {"screenshots", "zrzuty ekranu"}, {"resourcepacks", "paczki zasobów"}, {"shaderpacks", "shadery"}, {"schematics", "schematy"}, {"rymcraft-nawijki", "nagrane nawijki"}} {
		if l, _ := os.ReadDir(filepath.Join(f.game, d[0])); len(l) > 0 {
			r = append(r, fmt.Sprintf("%s (%d)", d[1], len(l)))
		}
	}
	mods := filepath.Join(f.game, "mods")
	l, _ := os.ReadDir(mods)
	if n := len(l) - len(jars(mods, modJar)) - len(jars(mods, apiJar)); n > 0 {
		r = append(r, fmt.Sprintf("inne mody (%d)", n))
	}
	return r
}

// plan mówi graczowi, co zniknie.
func (f found) plan() string {
	k := f.keeps()
	switch {
	case !f.ours:
		return "Zniknie: plik moda i jego ustawienia.\nZostaje: cała reszta folderu, także światy i inne mody.\n\n" + f.game
	case len(k) == 0 && f.where == names["prism"]:
		return "Zniknie cała instancja. Nie ma w niej światów, zrzutów ekranu ani innych modów.\n\n" + f.root
	case len(k) == 0:
		return "Zniknie cały folder i profil w launcherze. Nie ma w nim światów, zrzutów ekranu ani innych modów.\n\n" + f.root
	}
	s := "Zniknie: mod, Fabric API i ustawienia moda."
	if f.where == names["official"] {
		s += " Zniknie też profil w launcherze."
	}
	return s + "\nZostaje: " + strings.Join(k, ", ") + ".\n\n" + f.root
}

const modelDir = "rymcraft-models"

// models mówi, czy w tej instalacji jest pobrany model głosu.
func (f found) models() bool { l, _ := os.ReadDir(filepath.Join(f.game, modelDir)); return len(l) > 0 }

// outdated zwraca starsze wersje moda w miejscach, których ta instalacja i tak nie zaktualizuje.
func outdated(mc string) (r []found) {
	for _, f := range scan(mc) {
		updated := f.where == names[launcher] && (f.ours || launcher == "modrinth")
		if !updated && compare(f.version, modVersion()) < 0 {
			r = append(r, f)
		}
	}
	return r
}

// clean działa po instalacji: usuwa starsze wersje moda i resztki po nich. Model głosu i ustawienia przenosi
// do nowej instalacji, żeby nie trzeba było pobierać i ustawiać drugi raz.
func clean(mc string, quiet bool) (gone []string, err error) {
	var fresh []found
	all := scan(mc)
	for _, f := range all {
		if compare(f.version, modVersion()) >= 0 {
			fresh = append(fresh, f)
		}
	}
	for _, f := range all {
		if compare(f.version, modVersion()) >= 0 || f.ours && f.where == names["official"] && launcher != "official" && !quiet && !closeLauncher() {
			continue
		}
		if len(fresh) > 0 {
			f.moveTo(fresh[0].game)
		}
		if e := f.remove(mc, false); e != nil {
			err = errors.Join(err, fmt.Errorf("%s: %w", f, e))
			continue
		}
		gone = append(gone, f.String())
	}
	for _, f := range fresh {
		pruneModels(f.game)
	}
	// paczki .mrpack po starszych instalatorach
	dir := filepath.Dir(installsFile())
	l, _ := os.ReadDir(dir)
	for _, e := range l {
		if v, ok := strings.CutPrefix(e.Name(), "Rhyme-Mod-"); ok && strings.HasSuffix(v, ".mrpack") && compare(v, modVersion()) < 0 {
			_ = os.Remove(filepath.Join(dir, e.Name()))
		}
	}
	return gone, err
}

// moveTo przenosi model głosu i ustawienia gracza, jeśli nowe miejsce ich jeszcze nie ma.
func (f found) moveTo(game string) {
	l, _ := os.ReadDir(filepath.Join(f.game, modelDir))
	move := []string{"config/rymcraft-client.json", "config/rymcraft-rules.json"}
	for _, e := range l {
		if strings.HasSuffix(e.Name(), ".bin") {
			move = append(move, modelDir+"/"+e.Name())
		}
	}
	for _, n := range move {
		to := filepath.Join(game, filepath.FromSlash(n))
		if _, err := os.Stat(to); err == nil {
			continue
		}
		if os.MkdirAll(filepath.Dir(to), 0o755) == nil {
			_ = os.Rename(filepath.Join(f.game, filepath.FromSlash(n)), to) // gdy się nie uda, mod pobierze model sam
		}
	}
}

// pruneModels zostawia tylko model wybrany w ustawieniach, resztę i urwane pobierania usuwa.
func pruneModels(game string) {
	c := struct{ Model string }{"small-q5_1"}
	b, _ := os.ReadFile(filepath.Join(game, "config", "rymcraft-client.json"))
	_ = json.Unmarshal(b, &c)
	dir := filepath.Join(game, modelDir)
	l, _ := os.ReadDir(dir)
	for _, e := range l {
		if n := e.Name(); strings.HasPrefix(n, "ggml-") && n != "ggml-"+c.Model+".bin" {
			_ = os.Remove(filepath.Join(dir, n))
		}
	}
}

func (f found) remove(mc string, keepModel bool) error {
	// najpierw jar: gdy gra działa, Windows go nie odda i nic innego nie zdąży zniknąć
	if err := removeJars(filepath.Join(f.game, "mods"), modJar); err != nil {
		return err
	}
	del := []string{"config/rymcraft-client.json", "config/rymcraft-rules.json"}
	if !keepModel {
		del = append(del, modelDir)
	}
	if f.ours {
		if err := removeJars(filepath.Join(f.game, "mods"), apiJar); err != nil {
			return err
		}
		del = append(del, ".fabric")
	}
	for _, d := range del {
		if err := os.RemoveAll(filepath.Join(f.game, filepath.FromSlash(d))); err != nil {
			return err
		}
	}
	if !f.ours {
		return nil
	}
	if len(f.keeps()) == 0 && !keepModel {
		if err := os.RemoveAll(f.root); err != nil {
			return err
		}
	}
	if f.where != names["official"] {
		return nil
	}
	for _, p := range profileFiles {
		p = filepath.Join(mc, p)
		if _, err := os.Stat(p); err != nil {
			continue
		}
		if err := editProfiles(p, func(m map[string]any) error { delete(m, "rhyme-mod"); return nil }); err != nil {
			return err
		}
	}
	return nil
}
