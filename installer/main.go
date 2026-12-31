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
	"strings"
)

//go:embed fabric-profile.json icon.png payload
var files embed.FS

const title = "Minecraft Rhyme Mod"

var launcher = "official"

var names = map[string]string{"official": "Oficjalny launcher", "prism": "Prism Launcher", "modrinth": "Modrinth App", "other": "Inny launcher"}

var about = map[string]string{
	"official": "Powstanie osobny profil \"Rhyme Mod\" razem z Fabric. Twoje mody, światy i profile zostają bez zmian.",
	"prism":    "Powstanie osobna instancja \"Rhyme Mod\" razem z Fabric. Inne instancje zostają bez zmian.",
	"modrinth": "Modrinth App otworzy import paczki \"Rhyme Mod\" razem z Fabric.",
	"other":    "Wskażesz folder gry instancji z Minecraft " + mcVersion() + " i Fabric.",
}

func main() {
	mc := flag.String("dir", filepath.Join(appData(), ".minecraft"), "folder .minecraft oficjalnego launchera")
	folder := flag.String("folder", "", "folder gry innego launchera (tylko pliki modów)")
	quiet := flag.Bool("quiet", false, "bez okienek")
	flag.Parse()
	if *quiet {
		if _, err := run(*mc, *folder, true); err != nil {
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
		switch ask("Rhyme Mod "+modVersion()+": "+names[launcher], text, buttons...) {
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
			if err := ensureRuntime(); err != nil {
				note = "\n\nUwaga: rozpoznawanie głosu potrzebuje jeszcze Visual C++ Redistributable:\nhttps://aka.ms/vs/17/release/vc_redist.x64.exe\n(" + err.Error() + ")"
			}
			info("Gotowe! " + done + "\n\nW grze: K = ustawienia i test mikrofonu, R = nawijka." + note)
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
		n := ask("Którą instalację usunąć?", "Przed usunięciem zobaczysz, co zniknie, a co zostanie.", append(b, "Wróć")...)
		if n < 0 || n >= len(old) {
			return
		}
		f := old[n]
		if ask("Usunąć: "+f.String()+"?", f.plan(), "Zostaw", "Usuń") != 1 || f.ours && f.where == names["official"] && !closeLauncher() {
			continue
		}
		if err := f.remove(mc); err != nil {
			fail("Nie udało się usunąć:\n" + err.Error())
		}
	}
}

func appData() string { return os.Getenv("APPDATA") }

// fabric zwraca identyfikator wersji i wersję gry z profilu Fabric, np. "fabric-loader-0.20.1-26.4.1" i "26.4.1".
func fabric() (id, mc string) {
	var v struct{ ID, InheritsFrom string }
	b, _ := files.ReadFile("fabric-profile.json")
	_ = json.Unmarshal(b, &v)
	return v.ID, v.InheritsFrom
}

func mcVersion() string { _, v := fabric(); return v }

func loaderVersion() string {
	id, mc := fabric()
	return strings.TrimSuffix(strings.TrimPrefix(id, "fabric-loader-"), "-"+mc)
}

func modVersion() string {
	l, _ := files.ReadDir("payload")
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
