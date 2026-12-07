Unicode true
Icon "../assets/desk-pup.ico"
Name "工位小狗"
OutFile "../build/windows/DeskPup.exe"
RequestExecutionLevel user
SilentInstall silent
AutoCloseWindow true

Section
  SetOutPath "$EXEDIR"
  IfFileExists "$EXEDIR\desk-pup.jar" 0 launchError
  IfFileExists "$EXEDIR\runtime\bin\javaw.exe" 0 launchError
  ClearErrors
  Exec '"$EXEDIR\runtime\bin\javaw.exe" -jar "$EXEDIR\desk-pup.jar"'
  IfErrors launchError done
  launchError:
    MessageBox MB_OK|MB_ICONEXCLAMATION "无法启动工位小狗。请重新运行安装包，覆盖安装到原目录。"
    SetErrorLevel 1
  done:
SectionEnd
