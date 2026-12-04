Unicode true
Name "Desk Pup"
OutFile "../dist/DeskPup-Windows-x64.exe"
InstallDir "$LOCALAPPDATA\DeskPup"
RequestExecutionLevel user
Section
SetOutPath "$INSTDIR"
File /r "../build/windows/*"
CreateDirectory "$SMPROGRAMS\Desk Pup"
CreateShortcut "$SMPROGRAMS\Desk Pup\Desk Pup.lnk" "$INSTDIR\runtime\bin\javaw.exe" '-jar "$INSTDIR\desk-pup.jar"'
WriteUninstaller "$INSTDIR\Uninstall.exe"
SectionEnd
Section "Uninstall"
Delete "$SMPROGRAMS\Desk Pup\Desk Pup.lnk"
RMDir "$SMPROGRAMS\Desk Pup"
Delete "$INSTDIR\desk-pup.jar"
Delete "$INSTDIR\release.pup"
RMDir /r "$INSTDIR\runtime"
Delete "$INSTDIR\Uninstall.exe"
RMDir "$INSTDIR"
SectionEnd
