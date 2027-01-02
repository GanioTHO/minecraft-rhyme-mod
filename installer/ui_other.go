//go:build !windows

package main

import "fmt"

// Poza Windowsem instalator służy tylko do testów (-quiet -dir ...).
func (d *dialog) ask() int     { fmt.Println(*d); return -1 }
func openModrinth(string) bool { return false }
func pickFolder(string) string { return "" }
func retry(string) bool        { return false }
func info(s string)            { fmt.Println(s) }
func fail(s string)            { fmt.Println(s) }
func launcherRunning() bool    { return false }
func ensureRuntime() error     { return nil }
