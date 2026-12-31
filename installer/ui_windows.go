package main

import (
	"errors"
	"fmt"
	"io"
	"net/http"
	"os"
	"os/exec"
	"path/filepath"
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

func confirm(s string) bool { return box(s, 0x24) == 6 } // Tak/Nie
func retry(s string) bool   { return box(s, 0x35) == 4 } // Ponów/Anuluj
func info(s string)         { box(s, 0x40) }
func fail(s string)         { box(s, 0x10) }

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
