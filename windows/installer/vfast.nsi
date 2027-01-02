; Defines: VERSION, SOURCE (folder with the files), OUT
Unicode true
!include MUI2.nsh
!include x64.nsh
!include WinVer.nsh
Name "VFast"
OutFile "${OUT}"
InstallDir "$PROGRAMFILES64\VFast"
RequestExecutionLevel admin
SetCompressor /SOLID lzma
!define KEY "Software\Microsoft\Windows\CurrentVersion\Uninstall\VFast"
!define MUI_ICON "${SOURCE}/../../ui/icon.ico"
!define MUI_UNICON "${SOURCE}/../../ui/icon.ico"
VIProductVersion "${VERSION}.0"
VIAddVersionKey /LANG=0 ProductName "VFast"
VIAddVersionKey /LANG=0 FileDescription "VFast"
VIAddVersionKey /LANG=0 FileVersion "${VERSION}"
VIAddVersionKey /LANG=0 LegalCopyright "MPL-2.0"
!insertmacro MUI_PAGE_INSTFILES
!define MUI_FINISHPAGE_RUN "$INSTDIR\VFast.exe"
!insertmacro MUI_PAGE_FINISH
!insertmacro MUI_UNPAGE_CONFIRM
!insertmacro MUI_UNPAGE_INSTFILES
!insertmacro MUI_LANGUAGE "Vietnamese"
!insertmacro MUI_LANGUAGE "English"
LangString NEEDS ${LANG_VIETNAMESE} "VFast cần Windows 10 hoặc 11 bản 64-bit."
LangString NEEDS ${LANG_ENGLISH} "VFast needs 64-bit Windows 10 or 11."

Function .onInit
  ${IfNot} ${RunningX64}
  ${OrIfNot} ${AtLeastWin10}
    MessageBox MB_ICONSTOP "$(NEEDS)" /SD IDOK
    Abort
  ${EndIf}
  SetRegView 64
FunctionEnd

Section
  ; The folder must not be one that other users can write to: the program runs as administrator.
  StrCpy $INSTDIR "$PROGRAMFILES64\VFast"
  ${If} ${FileExists} "$INSTDIR\VFast.exe"
    ExecWait '"$INSTDIR\VFast.exe" -quit'
  ${EndIf}
  SetOutPath "$INSTDIR"
  File "${SOURCE}/VFast.exe"
  File "${SOURCE}/wintun.dll"
  File /r "${SOURCE}/licenses"
  WriteUninstaller "$INSTDIR\Uninstall.exe"
  SetShellVarContext all
  CreateShortcut "$SMPROGRAMS\VFast.lnk" "$INSTDIR\VFast.exe"
  CreateShortcut "$DESKTOP\VFast.lnk" "$INSTDIR\VFast.exe"
  WriteRegStr HKLM "${KEY}" DisplayName "VFast"
  WriteRegStr HKLM "${KEY}" DisplayVersion "${VERSION}"
  WriteRegStr HKLM "${KEY}" Publisher "VFast"
  WriteRegStr HKLM "${KEY}" DisplayIcon "$INSTDIR\VFast.exe"
  WriteRegStr HKLM "${KEY}" UninstallString '"$INSTDIR\Uninstall.exe"'
  WriteRegStr HKLM "${KEY}" QuietUninstallString '"$INSTDIR\Uninstall.exe" /S'
  WriteRegDWORD HKLM "${KEY}" NoModify 1
  WriteRegDWORD HKLM "${KEY}" NoRepair 1
SectionEnd

Function un.onInit
  SetRegView 64
FunctionEnd

; The servers and settings of the user in %AppData%\VFast for Windows stay.
Section Uninstall
  ExecWait '"$INSTDIR\VFast.exe" -quit'
  nsExec::Exec '"$SYSDIR\schtasks.exe" /delete /tn "VFast" /f'
  Delete "$INSTDIR\VFast.exe"
  Delete "$INSTDIR\wintun.dll"
  Delete "$INSTDIR\Uninstall.exe"
  RMDir /r "$INSTDIR\licenses"
  RMDir "$INSTDIR"
  SetShellVarContext all
  Delete "$SMPROGRAMS\VFast.lnk"
  Delete "$DESKTOP\VFast.lnk"
  DeleteRegKey HKLM "${KEY}"
SectionEnd
