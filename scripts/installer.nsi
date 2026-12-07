Unicode true
!define MUI_ICON "../assets/desk-pup.ico"
!define MUI_UNICON "../assets/desk-pup.ico"
!include "MUI2.nsh"
!ifndef PRODUCT_VERSION
  !error "请通过 scripts/package.sh windows 构建安装包"
!endif
Name "Desk Pup ${PRODUCT_VERSION}"
VIProductVersion "${PRODUCT_VERSION}.0"
VIAddVersionKey /LANG=2052 "ProductName" "工位小狗"
VIAddVersionKey /LANG=2052 "FileDescription" "工位小狗安装程序"
VIAddVersionKey /LANG=2052 "FileVersion" "${PRODUCT_VERSION}"
VIAddVersionKey /LANG=2052 "ProductVersion" "${PRODUCT_VERSION}"
OutFile "../dist/DeskPup-Windows-x64.exe"
InstallDir "$LOCALAPPDATA\DeskPup"
InstallDirRegKey HKCU "Software\DeskPup" "InstallDir"
RequestExecutionLevel user

!define MUI_DIRECTORYPAGE_TEXT_TOP "请选择工位小狗的安装文件夹。可以直接输入路径，也可以点「浏览」。"
!define MUI_PAGE_CUSTOMFUNCTION_LEAVE CheckInstallFolder
!insertmacro MUI_PAGE_DIRECTORY
!insertmacro MUI_PAGE_INSTFILES
!define MUI_FINISHPAGE_RUN "$INSTDIR\DeskPup.exe"
!define MUI_FINISHPAGE_RUN_TEXT "启动工位小狗"
!insertmacro MUI_PAGE_FINISH
!insertmacro MUI_UNPAGE_INSTFILES
!insertmacro MUI_LANGUAGE "SimpChinese"

Function CheckInstallFolder
  IfFileExists "$INSTDIR\runtime\*.*" 0 done
  IfFileExists "$INSTDIR\desk-pup.jar" 0 conflict
  IfFileExists "$INSTDIR\Uninstall.exe" done
  conflict:
    MessageBox MB_OK|MB_ICONEXCLAMATION "这个目录已有其他运行时文件。请另选一个专门用来安装工位小狗的文件夹。"
    Abort
  done:
FunctionEnd

Section
SetOutPath "$INSTDIR"
SetOverwrite on
File /r "../build/windows/*"
CreateDirectory "$SMPROGRAMS\Desk Pup"
CreateShortcut "$SMPROGRAMS\Desk Pup\Desk Pup.lnk" "$INSTDIR\DeskPup.exe"
WriteUninstaller "$INSTDIR\Uninstall.exe"
WriteRegStr HKCU "Software\DeskPup" "InstallDir" "$INSTDIR"
SectionEnd
Section "Uninstall"
ReadRegStr $0 HKCU "Software\DeskPup" "InstallDir"
StrCmp $0 "" removeShortcut
StrCmp $0 "$INSTDIR" 0 removeFiles
DeleteRegValue HKCU "Software\DeskPup" "InstallDir"
DeleteRegKey /ifempty HKCU "Software\DeskPup"
removeShortcut:
Delete "$SMPROGRAMS\Desk Pup\Desk Pup.lnk"
RMDir "$SMPROGRAMS\Desk Pup"
removeFiles:
ReadRegStr $1 HKCU "Software\Microsoft\Windows\CurrentVersion\Run" "DeskPup"
StrCmp $1 '$\"$INSTDIR\DeskPup.exe$\"' 0 +2
DeleteRegValue HKCU "Software\Microsoft\Windows\CurrentVersion\Run" "DeskPup"
Delete "$INSTDIR\DeskPup.exe"
Delete "$INSTDIR\desk-pup.jar"
Delete "$INSTDIR\release.pup"
RMDir /r "$INSTDIR\runtime"
Delete "$INSTDIR\Uninstall.exe"
RMDir "$INSTDIR"
SectionEnd
