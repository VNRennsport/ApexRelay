; NSIS 3.11 or newer with the amd64-unicode target. Staging directory supplied by /DDIST=...
Target amd64-unicode
Unicode true
!include "MUI2.nsh"
!include "LogicLib.nsh"
!ifndef DIST
!define DIST "..\build"
!endif
!define PRODUCT "Apex Relay Bridge"
!define VER "0.4.0"
!define UNINSTALL "Software\Microsoft\Windows\CurrentVersion\Uninstall\ApexRelayBridge"

Name "${PRODUCT}"
Caption "${PRODUCT} Setup"
OutFile "${DIST}\ApexRelay-Setup.exe"
RequestExecutionLevel user
InstallDir "$LOCALAPPDATA\Programs\Apex Relay Bridge"
SetCompressor /SOLID lzma
SetCompressorDictSize 8
SetOverwrite on
ShowInstDetails nevershow
ShowUninstDetails nevershow
ManifestDPIAware true
VIProductVersion "0.4.0.0"
VIAddVersionKey "ProductName" "${PRODUCT}"
VIAddVersionKey "FileDescription" "Apex Relay Bridge Setup"
VIAddVersionKey "FileVersion" "${VER}"
VIAddVersionKey "ProductVersion" "${VER}"
VIAddVersionKey "LegalCopyright" "Apex Relay"
!define MUI_WELCOMEFINISHPAGE_BITMAP "sidebar.bmp"
!define MUI_FINISHPAGE_TITLE "Apex Relay Bridge is ready"
!define MUI_ICON "apex.ico"
!define MUI_UNICON "apex.ico"
!define MUI_ABORTWARNING
!define MUI_WELCOMEPAGE_TITLE "Install Apex Relay Bridge"
!define MUI_WELCOMEPAGE_TEXT "Use your Android phone to steer, control the pedals and feel game feedback over USB tethering.$\r$\n$\r$\nThis installs version ${VER} for your Windows account and adds a Start menu shortcut.$\r$\n$\r$\nDriving with the phone requires vJoy, available separately. You can use Link test and Feedback only without it."
!insertmacro MUI_PAGE_WELCOME
!insertmacro MUI_PAGE_INSTFILES
!define MUI_FINISHPAGE_RUN "$INSTDIR\ApexBridge.exe"
!define MUI_FINISHPAGE_RUN_TEXT "Launch Apex Relay Bridge"
!define MUI_FINISHPAGE_SHOWREADME ""
!define MUI_FINISHPAGE_SHOWREADME_TEXT "Create a desktop shortcut"
!define MUI_FINISHPAGE_SHOWREADME_NOTCHECKED
!define MUI_FINISHPAGE_SHOWREADME_FUNCTION desktopShortcut
!insertmacro MUI_PAGE_FINISH
!insertmacro MUI_UNPAGE_CONFIRM
!insertmacro MUI_UNPAGE_INSTFILES
!insertmacro MUI_LANGUAGE "English"

!macro checkRunning
 checkWindow:
 FindWindow $0 "ApexRelayBridgeWindow"
 StrCmp $0 0 checkDone
 MessageBox MB_RETRYCANCEL|MB_ICONEXCLAMATION "Close Apex Relay Bridge before continuing." /SD IDCANCEL IDRETRY checkWindow
 SetErrorLevel 2
 Abort
 checkDone:
!macroend
Function .onInit
 SetShellVarContext current
 SetRegView 64
 !insertmacro checkRunning
FunctionEnd
Function un.onInit
 SetShellVarContext current
 SetRegView 64
 !insertmacro checkRunning
FunctionEnd
Function desktopShortcut
 CreateShortCut "$DESKTOP\Apex Relay Bridge.lnk" "$INSTDIR\ApexBridge.exe"
FunctionEnd
Section "Apex Relay Bridge"
 SetOutPath "$INSTDIR"
 File "${DIST}\ApexBridge.exe"
 File "${DIST}\Notices.txt"
 WriteUninstaller "$INSTDIR\Uninstall.exe"
 CreateShortCut "$SMPROGRAMS\Apex Relay Bridge.lnk" "$INSTDIR\ApexBridge.exe"
 WriteRegStr HKCU "${UNINSTALL}" "DisplayName" "${PRODUCT}"
 WriteRegStr HKCU "${UNINSTALL}" "DisplayVersion" "${VER}"
 WriteRegStr HKCU "${UNINSTALL}" "Publisher" "Apex Relay"
 WriteRegStr HKCU "${UNINSTALL}" "InstallLocation" "$INSTDIR"
 WriteRegStr HKCU "${UNINSTALL}" "DisplayIcon" "$INSTDIR\ApexBridge.exe"
 WriteRegStr HKCU "${UNINSTALL}" "UninstallString" '"$INSTDIR\Uninstall.exe"'
 WriteRegStr HKCU "${UNINSTALL}" "QuietUninstallString" '"$INSTDIR\Uninstall.exe" /S'
 WriteRegDWORD HKCU "${UNINSTALL}" "NoModify" 1
 WriteRegDWORD HKCU "${UNINSTALL}" "NoRepair" 1
 WriteRegDWORD HKCU "${UNINSTALL}" "EstimatedSize" 3650
SectionEnd
Section "Uninstall"
 Delete "$SMPROGRAMS\Apex Relay Bridge.lnk"
 Delete "$DESKTOP\Apex Relay Bridge.lnk"
 Delete "$INSTDIR\ApexBridge.exe"
 Delete "$INSTDIR\Notices.txt"
 Delete "$INSTDIR\Uninstall.exe"
 DeleteRegKey HKCU "${UNINSTALL}"
 RMDir "$INSTDIR"
SectionEnd
