Unicode true
!include "MUI2.nsh"
Name "Desk Pup"
OutFile "../dist/DeskPup-Windows-x64.exe"
InstallDir "$LOCALAPPDATA\DeskPup"
RequestExecutionLevel user

!define MUI_DIRECTORYPAGE_TEXT_TOP "请选择工位小狗的安装文件夹。可以直接输入路径，也可以点「浏览」。"
!define MUI_PAGE_CUSTOMFUNCTION_LEAVE CheckInstallFolder
!insertmacro MUI_PAGE_DIRECTORY
!insertmacro MUI_PAGE_INSTFILES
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
