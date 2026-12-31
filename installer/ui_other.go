//go:build !windows

package main

import "fmt"

// Poza Windowsem instalator służy tylko do testów (-quiet -dir ...).
func choose(s string) answer   { fmt.Println(s); return yes }
func pickFolder(string) string { return "" }
func retry(string) bool        { return false }
func info(s string)            { fmt.Println(s) }
func fail(s string)            { fmt.Println(s) }
func launcherRunning() bool    { return false }
func ensureRuntime() error     { return nil }
