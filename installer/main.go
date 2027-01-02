// Instalator Minecraft Rhyme Mod. Z tego samego kodu powstaje osobny exe dla każdego launchera
// (-ldflags "-X main.launcher=official|prism|modrinth|other"). Znajduje też wcześniejsze instalacje
// moda i usuwa te, które wskaże gracz. Światów, zrzutów ekranu ani cudzych modów nie kasuje.
package main

import (
	"embed"
	"encoding/json"
	"flag"
	"fmt"
	"os"
	"path/filepath"
	"slices"
	"strconv"
	"strings"
)

//go:embed versions icon.png payload
var files embed.FS

const title = "Minecraft Rhyme Mod"

// target to wersja Minecrafta, dla której instalujemy. Nowa wersja = nowy folder w versions/ i payload/.
var target = supported()[0]

// supported zwraca wersje gry, na które jest mod, od najnowszej.
func supported() (r []string) {
	l, _ := files.ReadDir("versions")
	for _, e := range l {
		r = append(r, e.Name())
	}
	slices.SortFunc(r, func(a, b string) int { return compare(b, a) })
	return r
}

// compare porównuje wersje liczbami, więc 0.10.0 jest nowsze niż 0.9.0.
func compare(a, b string) int {
	num := func(s string) (r []int) {
		for _, p := range strings.FieldsFunc(s, func(c rune) bool { return c < '0' || c > '9' }) {
			n, _ := strconv.Atoi(p)
			r = append(r, n)
		}
		return r
	}
	return slices.Compare(num(a), num(b))
}

var launcher = "official"

var names = map[string]string{"official": "Oficjalny launcher", "prism": "Prism Launcher", "modrinth": "Modrinth App", "other": "Inny launcher"}

// about opisuje, co powstanie w danym launcherze.
var about = map[string]string{
	"official": "Powstanie osobny profil \"Rhyme Mod\" razem z Fabric. Twoje mody, światy i profile zostają bez zmian.",
	"prism":    "Powstanie osobna instancja \"Rhyme Mod\" razem z Fabric. Inne instancje zostają bez zmian.",
	"modrinth": "Modrinth App otworzy import paczki \"Rhyme Mod\" razem z Fabric.",
	"other":    "Wskażesz folder gry instancji z Fabric.",
}

func main() {
	mc := flag.String("dir", filepath.Join(appData(), ".minecraft"), "folder .minecraft oficjalnego launchera")
	folder := flag.String("folder", "", "folder gry innego launchera (tylko pliki modów)")
	quiet := flag.Bool("quiet", false, "bez okienek")
	keepOld := flag.Bool("keep-old", false, "nie usuwaj starszych wersji moda z innych miejsc")
	flag.StringVar(&target, "mc", target, "wersja Minecrafta: "+strings.Join(supported(), ", "))
	flag.Parse()
	if *quiet {
		_, err := run(*mc, *folder, true)
		if err == nil && !*keepOld {
			_, err = clean(*mc, true)
		}
		if err != nil {
			fmt.Fprintln(os.Stderr, err)
			os.Exit(1)
		}
		return
	}
	for {
		old := scan(*mc)
		text, install := "Bloki są zablokowane, dopóki nie nawiniesz o nich rymu.", "Zainstaluj\n"+about[launcher]
		buttons := []string{""}
		if len(old) > 0 {
			text = "Mod jest już tutaj:"
			for _, f := range old {
				text += "\n• " + f.String()
				if f.where == names[launcher] {
					install = "Zaktualizuj\nWgra nową wersję moda. Światy i ustawienia zostają."
					if launcher == "other" {
						install += " Wskażesz folder gry."
					}
				}
			}
			buttons = append(buttons, "Usuń instalację...\nWybierzesz którą. Światy, zrzuty ekranu i inne mody zostają.")
		}
		buttons[0] = install
		d := dialog{head: "Rhyme Mod " + modVersion() + ": " + names[launcher], text: text, buttons: buttons}
		for _, v := range supported() {
			d.radios = append(d.radios, "Minecraft "+v)
		}
		if o := outdated(*mc); len(o) > 0 {
			d.check, d.checked = "Przy instalacji usuń starsze wersje moda razem z ich modelami głosu:", true
			for _, f := range o {
				d.check += "\n" + f.String()
			}
			d.text += "\n\nŚwiaty, zrzuty ekranu, nagrane nawijki i inne mody zostają w każdym przypadku."
		}
		n := d.ask()
		target = supported()[d.radio]
		switch n {
		case 0:
			done, err := run(*mc, *folder, false)
			if err != nil {
				fail("Nie udało się zainstalować:\n" + err.Error())
				continue
			}
			if done == "" {
				continue
			}
			note := ""
			if d.checked {
				gone, err := clean(*mc, false)
				if len(gone) > 0 {
					note = "\n\nUsunięte starsze wersje: " + strings.Join(gone, ", ") + "."
				}
				if err != nil {
					note += "\n\nNie wszystkie starsze wersje dało się usunąć: " + err.Error()
				}
			}
			if err := ensureRuntime(); err != nil {
				note += "\n\nUwaga: rozpoznawanie głosu potrzebuje jeszcze Visual C++ Redistributable:\nhttps://aka.ms/vs/17/release/vc_redist.x64.exe\n(" + err.Error() + ")"
			}
			info("Gotowe! " + done + "\n\nW grze: K = menu i test mikrofonu, R = nawijka." + note)
			return
		case 1:
			removeMenu(*mc)
		default:
			return
		}
	}
}

// run instaluje moda w launcherze, dla którego zbudowano ten exe. Pusty wynik bez błędu = gracz się wycofał.
func run(mc, folder string, quiet bool) (string, error) {
	switch {
	case folder != "" || launcher == "other":
		if folder == "" && !quiet {
			if folder = pickFolder("Wskaż folder gry (ten, w którym jest folder \"mods\"). / Pick the game folder."); folder == "" {
				return "", nil
			}
		}
		mods, err := installMods(folder)
		if err != nil {
			return "", err
		}
		remember(filepath.Dir(mods))
		return "Mod jest w:\n" + mods + "\n\nUruchom w swoim launcherze tę instancję (Minecraft " + mcVersion() + " z Fabric).", nil
	case launcher == "prism":
		data := prismData()
		if data == "" && !quiet {
			if data = pickFolder("Nie widzę Prism Launchera. Wskaż jego folder (ten, w którym jest plik prismlauncher.cfg)."); data == "" {
				return "", nil
			}
		}
		return "Otwórz Prism Launcher i uruchom instancję \"Rhyme Mod\".", installPrism(data)
	case launcher == "modrinth":
		return installModrinth(mc)
	}
	if !quiet && !closeLauncher() {
		return "", nil
	}
	return "Otwórz Minecraft Launcher, wybierz profil \"Rhyme Mod\" i kliknij Graj.", install(mc)
}

// closeLauncher czeka na zamknięcie oficjalnego launchera, bo inaczej nadpisałby listę profili.
func closeLauncher() bool {
	for launcherRunning() {
		if !retry("Zamknij Minecraft Launcher i kliknij \"Ponów próbę\".\n\nClose the Minecraft Launcher, then click Retry.") {
			return false
		}
	}
	return true
}

func removeMenu(mc string) {
	for {
		old := scan(mc)
		if len(old) == 0 {
			return
		}
		if len(old) > 8 {
			old = old[:8]
		}
		b := []string{}
		for _, f := range old {
			b = append(b, f.String()+"\n"+f.game)
		}
		n := (&dialog{head: "Którą instalację usunąć?", text: "Przed usunięciem zobaczysz, co zniknie, a co zostanie.", buttons: append(b, "Wróć")}).ask()
		if n < 0 || n >= len(old) {
			return
		}
		f := old[n]
		d := dialog{head: "Usunąć: " + f.String() + "?", text: f.plan(), buttons: []string{"Zostaw", "Usuń"}}
		if f.models() {
			d.check, d.checked = "Usuń też model głosu (następnym razem trzeba go będzie pobrać od nowa)", true
		}
		if d.ask() != 1 || f.ours && f.where == names["official"] && !closeLauncher() {
			continue
		}
		if err := f.remove(mc, !d.checked && f.models()); err != nil {
			fail("Nie udało się usunąć:\n" + err.Error())
		}
	}
}

// dialog to okno z dużymi przyciskami. W przycisku tekst po \n to opis pod spodem. radios i check są opcjonalne,
// a po ask() radio i checked mówią, co gracz wybrał.
type dialog struct {
	head, text string
	buttons    []string
	radios     []string
	radio      int
	check      string
	checked    bool
}

func appData() string { return os.Getenv("APPDATA") }

// fabric zwraca identyfikator wersji i wersję gry z profilu Fabric, np. "fabric-loader-0.20.1-26.4.1" i "26.4.1".
func fabric() (id, mc string) {
	var v struct{ ID, InheritsFrom string }
	b, _ := files.ReadFile("versions/" + target + "/fabric-profile.json")
	_ = json.Unmarshal(b, &v)
	return v.ID, v.InheritsFrom
}

func mcVersion() string { _, v := fabric(); return v }

func loaderVersion() string {
	id, mc := fabric()
	return strings.TrimSuffix(strings.TrimPrefix(id, "fabric-loader-"), "-"+mc)
}

func modVersion() string {
	l, _ := files.ReadDir("payload/" + target)
	for _, e := range l {
		if strings.HasPrefix(e.Name(), modJar) {
			return jarVersion(e.Name())
		}
	}
	return ""
}

func jarVersion(name string) string {
	v, _, _ := strings.Cut(strings.TrimPrefix(filepath.Base(name), modJar), ".jar")
	return v
}
