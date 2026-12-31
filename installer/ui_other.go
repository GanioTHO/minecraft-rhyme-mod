//go:build !windows

package main

import "fmt"

// Poza Windowsem instalator służy tylko do testów (-quiet -dir ...).
func ask(h, t string, b ...string) int { fmt.Println(h, t, b); return -1 }
func openModrinth(string) bool         { return false }
func pickFolder(string) string         { return "" }
func retry(string) bool                { return false }
func info(s string)                    { fmt.Println(s) }
func fail(s string)                    { fmt.Println(s) }
func launcherRunning() bool            { return false }
func ensureRuntime() error             { return nil }
