; Kitul de instalare. Se pune in folderul utilizatorului, fara drepturi de administrator.
Unicode true
!include MUI2.nsh
!include FileFunc.nsh
!define NAME "MayaCraft Launcher"
!define KEY "Software\Microsoft\Windows\CurrentVersion\Uninstall\MayaCraftLauncher"
Name "${NAME}"
OutFile "${OUT}"
RequestExecutionLevel user
InstallDir "$LOCALAPPDATA\Programs\${NAME}"
SetCompressor /SOLID lzma
VIProductVersion "${VERSION}.0"
VIAddVersionKey "ProductName" "${NAME}"
VIAddVersionKey "CompanyName" "MayaCraft"
VIAddVersionKey "FileDescription" "Instalare ${NAME}"
VIAddVersionKey "FileVersion" "${VERSION}"
VIAddVersionKey "LegalCopyright" "MayaCraft"
!define MUI_ICON "assets\icon.ico"
!define MUI_UNICON "assets\icon.ico"
!define MUI_FINISHPAGE_RUN "$INSTDIR\${NAME}.exe"
!insertmacro MUI_PAGE_INSTFILES
!insertmacro MUI_PAGE_FINISH
!insertmacro MUI_UNPAGE_CONFIRM
!insertmacro MUI_UNPAGE_INSTFILES
!insertmacro MUI_LANGUAGE "English"
!insertmacro MUI_LANGUAGE "Romanian"

Function .onInit
  ReadRegStr $0 HKCU "${KEY}" "InstallLocation"
  StrCmp $0 "" +2
  StrCpy $INSTDIR $0
FunctionEnd

; Launcherul se actualizeaza singur cu /S /PORNESTE: orice ar fi, la sfarsit jucatorul are iar launcherul deschis.
Function start
  ${GetParameters} $R0
  ClearErrors
  ${GetOptions} $R0 "/PORNESTE" $R1
  IfErrors +2
  Exec '"$INSTDIR\${NAME}.exe"'
FunctionEnd
Function .onInstFailed
  Call start
FunctionEnd
Function .onInstSuccess
  Call start
FunctionEnd

Section
  SetOutPath "$INSTDIR"
  SetOverwrite try
  StrCpy $1 0
  retry:
  ClearErrors
  File "/oname=${NAME}.exe" "${EXE}"
  IfErrors 0 done
  IfSilent 0 ask
  ; Launcherul vechi are nevoie de o clipa ca sa se inchida.
  IntOp $1 $1 + 1
  IntCmp $1 60 ask
  Sleep 500
  Goto retry
  ask:
  MessageBox MB_RETRYCANCEL "Inchide MayaCraft Launcher, apoi incearca din nou. / Close MayaCraft Launcher, then retry." /SD IDCANCEL IDRETRY retry
  Abort
  done:
  WriteUninstaller "$INSTDIR\Dezinstalare.exe"
  CreateShortcut "$DESKTOP\${NAME}.lnk" "$INSTDIR\${NAME}.exe"
  CreateShortcut "$SMPROGRAMS\${NAME}.lnk" "$INSTDIR\${NAME}.exe"
  WriteRegStr HKCU "${KEY}" "DisplayName" "${NAME}"
  WriteRegStr HKCU "${KEY}" "DisplayVersion" "${VERSION}"
  WriteRegStr HKCU "${KEY}" "Publisher" "MayaCraft"
  WriteRegStr HKCU "${KEY}" "DisplayIcon" "$INSTDIR\${NAME}.exe"
  WriteRegStr HKCU "${KEY}" "InstallLocation" "$INSTDIR"
  WriteRegStr HKCU "${KEY}" "UninstallString" '"$INSTDIR\Dezinstalare.exe"'
  WriteRegDWORD HKCU "${KEY}" "NoModify" 1
  WriteRegDWORD HKCU "${KEY}" "NoRepair" 1
SectionEnd

; Lumile si setarile din %APPDATA%\MayaCraft Launcher raman.
Section "Uninstall"
  Delete "$INSTDIR\${NAME}.exe"
  Delete "$INSTDIR\Dezinstalare.exe"
  RMDir "$INSTDIR"
  Delete "$DESKTOP\${NAME}.lnk"
  Delete "$SMPROGRAMS\${NAME}.lnk"
  DeleteRegKey HKCU "${KEY}"
SectionEnd
