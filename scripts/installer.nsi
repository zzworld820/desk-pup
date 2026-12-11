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

!define MUI_LANGDLL_REGISTRY_ROOT "HKCU"
!define MUI_LANGDLL_REGISTRY_KEY "Software\DeskPup"
!define MUI_LANGDLL_REGISTRY_VALUENAME "InstallerLanguage"

!define MUI_DIRECTORYPAGE_TEXT_TOP "$(DIR_TEXT_TOP)"
!define MUI_PAGE_CUSTOMFUNCTION_LEAVE CheckInstallFolder
!insertmacro MUI_PAGE_DIRECTORY
!insertmacro MUI_PAGE_INSTFILES
!define MUI_FINISHPAGE_RUN "$INSTDIR\DeskPup.exe"
!define MUI_FINISHPAGE_RUN_TEXT "$(FINISH_RUN_TEXT)"
!insertmacro MUI_PAGE_FINISH
!insertmacro MUI_UNPAGE_INSTFILES

!insertmacro MUI_LANGUAGE "SimpChinese"
!insertmacro MUI_LANGUAGE "TradChinese"
!insertmacro MUI_LANGUAGE "English"
!insertmacro MUI_LANGUAGE "Japanese"
!insertmacro MUI_LANGUAGE "Korean"
!insertmacro MUI_LANGUAGE "Spanish"
!insertmacro MUI_LANGUAGE "French"
!insertmacro MUI_LANGUAGE "German"
!insertmacro MUI_LANGUAGE "PortugueseBR"
!insertmacro MUI_LANGUAGE "Russian"

LangString LANG_CODE ${LANG_SIMPCHINESE} "zh-CN"
LangString LANG_CODE ${LANG_TRADCHINESE} "zh-TW"
LangString LANG_CODE ${LANG_ENGLISH} "en"
LangString LANG_CODE ${LANG_JAPANESE} "ja"
LangString LANG_CODE ${LANG_KOREAN} "ko"
LangString LANG_CODE ${LANG_SPANISH} "es"
LangString LANG_CODE ${LANG_FRENCH} "fr"
LangString LANG_CODE ${LANG_GERMAN} "de"
LangString LANG_CODE ${LANG_PORTUGUESEBR} "pt"
LangString LANG_CODE ${LANG_RUSSIAN} "ru"

LangString DIR_TEXT_TOP ${LANG_SIMPCHINESE} "请选择工位小狗的安装文件夹。可以直接输入路径，也可以点「浏览」。"
LangString DIR_TEXT_TOP ${LANG_TRADCHINESE} "請選擇工位小狗的安裝資料夾。可以直接輸入路徑，也可以點選「瀏覽」。"
LangString DIR_TEXT_TOP ${LANG_ENGLISH} "Choose the folder in which to install Desk Pup. You can type a path or click Browse."
LangString DIR_TEXT_TOP ${LANG_JAPANESE} "Desk Pup をインストールするフォルダーを選択してください。パスを入力するか「参照」をクリックします。"
LangString DIR_TEXT_TOP ${LANG_KOREAN} "Desk Pup을 설치할 폴더를 선택하세요. 경로를 직접 입력하거나 '찾아보기'를 클릭할 수 있습니다."
LangString DIR_TEXT_TOP ${LANG_SPANISH} "Elija la carpeta donde instalar Desk Pup. Puede escribir la ruta o hacer clic en Examinar."
LangString DIR_TEXT_TOP ${LANG_FRENCH} "Choisissez le dossier d'installation de Desk Pup. Vous pouvez saisir un chemin ou cliquer sur Parcourir."
LangString DIR_TEXT_TOP ${LANG_GERMAN} "Wählen Sie den Installationsordner für Desk Pup. Sie können einen Pfad eingeben oder auf Durchsuchen klicken."
LangString DIR_TEXT_TOP ${LANG_PORTUGUESEBR} "Escolha a pasta onde instalar o Desk Pup. Você pode digitar um caminho ou clicar em Procurar."
LangString DIR_TEXT_TOP ${LANG_RUSSIAN} "Выберите папку для установки Desk Pup. Вы можете ввести путь вручную или нажать «Обзор»."

LangString FINISH_RUN_TEXT ${LANG_SIMPCHINESE} "启动工位小狗"
LangString FINISH_RUN_TEXT ${LANG_TRADCHINESE} "啟動工位小狗"
LangString FINISH_RUN_TEXT ${LANG_ENGLISH} "Launch Desk Pup"
LangString FINISH_RUN_TEXT ${LANG_JAPANESE} "Desk Pup を起動"
LangString FINISH_RUN_TEXT ${LANG_KOREAN} "Desk Pup 실행"
LangString FINISH_RUN_TEXT ${LANG_SPANISH} "Iniciar Desk Pup"
LangString FINISH_RUN_TEXT ${LANG_FRENCH} "Lancer Desk Pup"
LangString FINISH_RUN_TEXT ${LANG_GERMAN} "Desk Pup starten"
LangString FINISH_RUN_TEXT ${LANG_PORTUGUESEBR} "Iniciar Desk Pup"
LangString FINISH_RUN_TEXT ${LANG_RUSSIAN} "Запустить Desk Pup"

LangString CONFLICT_MSG ${LANG_SIMPCHINESE} "这个目录已有其他运行时文件。请另选一个专门用来安装工位小狗的文件夹。"
LangString CONFLICT_MSG ${LANG_TRADCHINESE} "這個目錄已有其他執行環境檔案。請另選一個專門用來安裝工位小狗的資料夾。"
LangString CONFLICT_MSG ${LANG_ENGLISH} "This folder already contains another runtime. Please choose a dedicated folder for Desk Pup."
LangString CONFLICT_MSG ${LANG_JAPANESE} "このフォルダーには別のランタイムが含まれています。Desk Pup 専用のフォルダーを選択してください。"
LangString CONFLICT_MSG ${LANG_KOREAN} "이 폴더에는 다른 런타임 파일이 이미 있습니다. Desk Pup 전용 폴더를 선택해 주세요."
LangString CONFLICT_MSG ${LANG_SPANISH} "Esta carpeta ya contiene otro entorno de ejecución. Elija una carpeta dedicada para Desk Pup."
LangString CONFLICT_MSG ${LANG_FRENCH} "Ce dossier contient déjà un autre environnement d'exécution. Veuillez choisir un dossier dédié à Desk Pup."
LangString CONFLICT_MSG ${LANG_GERMAN} "Dieser Ordner enthält bereits eine andere Laufzeitumgebung. Bitte wählen Sie einen eigenen Ordner für Desk Pup."
LangString CONFLICT_MSG ${LANG_PORTUGUESEBR} "Esta pasta já contém outro runtime. Escolha uma pasta dedicada para o Desk Pup."
LangString CONFLICT_MSG ${LANG_RUSSIAN} "Эта папка уже содержит другую среду выполнения. Пожалуйста, выберите отдельную папку для Desk Pup."

Function .onInit
  !insertmacro MUI_LANGDLL_DISPLAY
FunctionEnd

Function un.onInit
  !insertmacro MUI_UNGETLANGUAGE
FunctionEnd

Function CheckInstallFolder
  IfFileExists "$INSTDIR\runtime\*.*" 0 done
  IfFileExists "$INSTDIR\desk-pup.jar" 0 conflict
  IfFileExists "$INSTDIR\Uninstall.exe" done
  conflict:
    MessageBox MB_OK|MB_ICONEXCLAMATION "$(CONFLICT_MSG)"
    Abort
  done:
FunctionEnd

Section
SetOutPath "$INSTDIR"
SetOverwrite on
File /r "../build/windows/*"
FileOpen $9 "$INSTDIR\install-lang.txt" w
FileWrite $9 "$(LANG_CODE)"
FileClose $9
CreateDirectory "$SMPROGRAMS\Desk Pup"
CreateShortcut "$SMPROGRAMS\Desk Pup\Desk Pup.lnk" "$INSTDIR\DeskPup.exe"
WriteUninstaller "$INSTDIR\Uninstall.exe"
WriteRegStr HKCU "Software\DeskPup" "InstallDir" "$INSTDIR"
WriteRegStr HKCU "Software\DeskPup" "Language" "$(LANG_CODE)"
SectionEnd

Section "Uninstall"
ReadRegStr $0 HKCU "Software\DeskPup" "InstallDir"
StrCmp $0 "" removeShortcut
StrCmp $0 "$INSTDIR" 0 removeFiles
DeleteRegValue HKCU "Software\DeskPup" "InstallDir"
DeleteRegValue HKCU "Software\DeskPup" "Language"
DeleteRegValue HKCU "Software\DeskPup" "InstallerLanguage"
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
Delete "$INSTDIR\install-lang.txt"
RMDir /r "$INSTDIR\runtime"
Delete "$INSTDIR\Uninstall.exe"
RMDir "$INSTDIR"
SectionEnd
