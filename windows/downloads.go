package main

import (
	"os"
	"path/filepath"
	"strings"
	"time"
)

// saveLog writes the text into the folder for downloads, with the mark that has every editor of Windows read it as UTF-8.
func (a *App) saveLog(text string) (string, error) {
	return a.saveDownload("VFastLog_", ".txt", []byte("\ufeff"+strings.ReplaceAll(text, "\n", "\r\n")))
}

// saveDownload writes a file into the folder for downloads and shows it there.
func (a *App) saveDownload(name, ending string, raw []byte) (string, error) {
	home, err := os.UserHomeDir()
	if err != nil {
		return "", err
	}
	folder := filepath.Join(home, "Downloads")
	if _, err := os.Stat(folder); err != nil {
		folder = a.folder
	}
	path := filepath.Join(folder, name+time.Now().Format("2006-01-02_15-04-05")+ending)
	if err := os.WriteFile(path, raw, 0o600); err != nil {
		return "", err
	}
	return path, reveal(path)
}
