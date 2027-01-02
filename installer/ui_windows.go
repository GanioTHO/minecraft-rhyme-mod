package main

import (
	"encoding/binary"
	"errors"
	"fmt"
	"io"
	"net/http"
	"os"
	"os/exec"
	"path/filepath"
	"runtime"
	"strings"
	"syscall"
	"time"
	"unsafe"
)

var (
	kernel32   = syscall.NewLazyDLL("kernel32.dll")
	user32     = syscall.NewLazyDLL("user32.dll")
	messageBox = user32.NewProc("MessageBoxW")
)

func box(text string, flags uintptr) uintptr {
	t, _ := syscall.UTF16PtrFromString(text)
	c, _ := syscall.UTF16PtrFromString(title)
	r, _, _ := messageBox.Call(0, uintptr(unsafe.Pointer(t)), uintptr(unsafe.Pointer(c)), flags|0x10000) // MB_SETFOREGROUND
	return r
}

// ask pokazuje okno i zwraca numer przycisku albo -1.
func (d *dialog) ask() int {
	runtime.LockOSThread()
	defer runtime.UnlockOSThread()
	keep := []*uint16{}
	str := func(s string) uint64 {
		if s == "" {
			return 0
		}
		p, _ := syscall.UTF16PtrFromString(s)
		keep = append(keep, p)
		return uint64(uintptr(unsafe.Pointer(p)))
	}
	le := binary.LittleEndian
	list := func(first int, l []string) []byte { // TASKDIALOG_BUTTON, pack(1)
		b := make([]byte, 0, 12*len(l)+1)
		for i, s := range l {
			b = le.AppendUint64(le.AppendUint32(b, uint32(first+i)), str(s))
		}
		return b
	}
	bs, rs := list(100, d.buttons), list(200, d.radios)
	flags := uint32(0x2 | 0x8 | 0x10) // ikona z pliku, Esc zamyka, przyciski z opisem
	if d.checked {
		flags |= 0x100
	}
	inst, _, _ := kernel32.NewProc("GetModuleHandleW").Call(0)
	icon, _, _ := user32.NewProc("LoadImageW").Call(inst, 1, 1, 48, 48, 0)
	c := make([]byte, 0, 160) // TASKDIALOGCONFIG, pack(1)
	c = le.AppendUint32(c, 160)
	c = le.AppendUint64(c, 0) // okno nadrzędne
	c = le.AppendUint64(c, uint64(inst))
	c = le.AppendUint32(c, flags)
	c = le.AppendUint32(c, 0)
	c = le.AppendUint64(c, str(title))
	c = le.AppendUint64(c, uint64(icon))
	c = le.AppendUint64(c, str(d.head))
	c = le.AppendUint64(c, str(d.text))
	c = le.AppendUint32(c, uint32(len(d.buttons)))
	c = le.AppendUint64(c, uint64(uintptr(unsafe.Pointer(unsafe.SliceData(bs)))))
	c = le.AppendUint32(c, 0) // domyślny przycisk: pierwszy
	c = le.AppendUint32(c, uint32(len(d.radios)))
	c = le.AppendUint64(c, uint64(uintptr(unsafe.Pointer(unsafe.SliceData(rs)))))
	c = le.AppendUint32(c, uint32(200+d.radio))
	c = le.AppendUint64(c, str(d.check))
	c = append(c, make([]byte, 160-len(c)-4)...)
	c = le.AppendUint32(c, 280) // szerokość
	var pressed, radio, checked int32
	if p := syscall.NewLazyDLL("comctl32.dll").NewProc("TaskDialogIndirect"); p.Find() == nil {
		r, _, _ := p.Call(uintptr(unsafe.Pointer(&c[0])), uintptr(unsafe.Pointer(&pressed)), uintptr(unsafe.Pointer(&radio)), uintptr(unsafe.Pointer(&checked)))
		runtime.KeepAlive(keep)
		runtime.KeepAlive(bs)
		runtime.KeepAlive(rs)
		if r == 0 {
			d.checked = checked != 0
			if radio >= 200 {
				d.radio = int(radio) - 200
			}
			if pressed >= 100 {
				return int(pressed) - 100
			}
			return -1
		}
	}
	for i, b := range d.buttons { // zapasowo zwykłe okienka
		text := d.head + "\n\n" + d.text + "\n\n" + b
		if d.checked {
			text += "\n\n" + d.check
		}
		switch box(text, 0x23) {
		case 6:
			return i
		case 2:
			return -1
		}
	}
	return -1
}

// openModrinth otwiera paczkę w Modrinth App; gdy jej nie ma, pokazuje plik w Eksploratorze.
func openModrinth(file string) bool {
	for _, d := range []string{"LOCALAPPDATA", "PROGRAMFILES"} {
		if e := filepath.Join(os.Getenv(d), "Modrinth App", "Modrinth App.exe"); exec.Command(e, file).Start() == nil {
			return true
		}
	}
	_ = exec.Command("explorer", "/select,", file).Start()
	return false
}

func retry(s string) bool { return box(s, 0x35) == 4 } // Ponów/Anuluj
func info(s string)       { box(s, 0x40) }
func fail(s string)       { box(s, 0x10) }

var (
	ole32    = syscall.NewLazyDLL("ole32.dll")
	shell32  = syscall.NewLazyDLL("shell32.dll")
	browse   = shell32.NewProc("SHBrowseForFolderW")
	pathFrom = shell32.NewProc("SHGetPathFromIDListW")
)

type browseInfo struct {
	owner, root uintptr
	display     *uint16
	title       *uint16
	flags       uint32
	callback    uintptr
	param       uintptr
	image       int32
}

// pickFolder pokazuje systemowe okno wyboru folderu; "" = anulowano.
func pickFolder(text string) string {
	runtime.LockOSThread()
	defer runtime.UnlockOSThread()
	ole32.NewProc("OleInitialize").Call(0)
	defer ole32.NewProc("OleUninitialize").Call()
	t, _ := syscall.UTF16PtrFromString(text)
	var name, dir [1024]uint16
	id, _, _ := browse.Call(uintptr(unsafe.Pointer(&browseInfo{display: &name[0], title: t, flags: 0x51}))) // tylko foldery, nowe okno, pole na ścieżkę
	if id == 0 {
		return ""
	}
	defer ole32.NewProc("CoTaskMemFree").Call(id)
	if ok, _, _ := pathFrom.Call(id, uintptr(unsafe.Pointer(&dir[0]))); ok == 0 {
		return ""
	}
	return syscall.UTF16ToString(dir[:])
}

func launcherRunning() bool {
	for _, n := range []string{"MinecraftLauncher.exe", "Minecraft.exe"} {
		c := exec.Command("tasklist", "/NH", "/FI", "IMAGENAME eq "+n)
		c.SysProcAttr = &syscall.SysProcAttr{HideWindow: true}
		out, err := c.Output()
		if err == nil && strings.Contains(string(out), n) {
			return true
		}
	}
	return false
}

// ensureRuntime doinstalowuje bibliotekę Microsoftu, której potrzebuje Whisper, jeśli jej brakuje.
func ensureRuntime() error {
	sys := filepath.Join(os.Getenv("SystemRoot"), "System32")
	missing := false
	for _, d := range []string{"vcomp140.dll", "msvcp140.dll", "vcruntime140_1.dll"} {
		if _, err := os.Stat(filepath.Join(sys, d)); err != nil {
			missing = true
		}
	}
	if !missing {
		return nil
	}
	info("Brakuje jeszcze biblioteki Microsoft Visual C++ (potrzebuje jej rozpoznawanie głosu). Pobiorę ją teraz z serwera Microsoftu, a Windows zapyta o zgodę.")
	f := filepath.Join(os.TempDir(), "vc_redist.x64.exe")
	c := http.Client{Timeout: 3 * time.Minute}
	r, err := c.Get("https://aka.ms/vs/17/release/vc_redist.x64.exe")
	if err != nil {
		return err
	}
	defer r.Body.Close()
	if r.StatusCode != 200 {
		return fmt.Errorf("pobieranie: %s", r.Status)
	}
	o, err := os.Create(f)
	if err != nil {
		return err
	}
	_, err = io.Copy(o, r.Body)
	if err = errors.Join(err, o.Close()); err != nil {
		return err
	}
	defer os.Remove(f)
	err = exec.Command("cmd", "/c", "start", "/wait", "", f, "/install", "/passive", "/norestart").Run()
	var ee *exec.ExitError
	if errors.As(err, &ee) && (ee.ExitCode() == 3010 || ee.ExitCode() == 1638) { // wymaga restartu / już jest nowsza
		return nil
	}
	return err
}
