package main

import (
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

var messageBox = syscall.NewLazyDLL("user32.dll").NewProc("MessageBoxW")

func box(text string, flags uintptr) uintptr {
	t, _ := syscall.UTF16PtrFromString(text)
	c, _ := syscall.UTF16PtrFromString(title)
	r, _, _ := messageBox.Call(0, uintptr(unsafe.Pointer(t)), uintptr(unsafe.Pointer(c)), flags|0x10000) // MB_SETFOREGROUND
	return r
}

func choose(s string) answer { // Tak/Nie/Anuluj
	switch box(s, 0x23) {
	case 6:
		return yes
	case 7:
		return no
	}
	return cancel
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
