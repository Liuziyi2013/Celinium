; Celinium per-user offline installer. Build via packaging/windows/build.py.
Unicode True
RequestExecutionLevel user
ManifestDPIAware true
ManifestSupportedOS all
SetCompressor /SOLID lzma
SetCompressorDictSize 32
SetDatablockOptimize on
CRCCheck force
ShowInstDetails nevershow
ShowUninstDetails nevershow
!include "MUI2.nsh"
!include "LogicLib.nsh"
!include "WinVer.nsh"
!include "x64.nsh"
!include "FileFunc.nsh"
!include "WordFunc.nsh"
!include "Win\COM.nsh"

!define EXE "Celinium.exe"
!define WEBVIEWKEY "SOFTWARE\Microsoft\EdgeUpdate\Clients\{F3017226-FE2A-4295-8BDF-00C3A9A7E4C5}"
!ifdef TEST_ROOT
  ; A separately compiled test binary cannot install into the real profile.
  !define DEST "${TEST_ROOT}\Programs\Celinium"
  !define PROGRAMS "${TEST_ROOT}\Start Menu"
  !define DESK "${TEST_ROOT}\Desktop"
  !define ARP "Software\CeliniumInstallerTest-${TEST_ID}"
  !define MUTEX "CeliniumInstallerTest-${TEST_ID}"
!else
  !define DEST "$LOCALAPPDATA\Programs\Celinium"
  !define PROGRAMS "$SMPROGRAMS"
  !define DESK "$DESKTOP"
  !define ARP "Software\Microsoft\Windows\CurrentVersion\Uninstall\com.celinium.app"
  !define MUTEX "com.celinium.app.setup"
!endif

Name "Celinium"
OutFile "${OUTPUT}"
InstallDir "${DEST}"
Caption "安装 Celinium"
UninstallCaption "卸载 Celinium"
BrandingText "Celinium   ${VERSION}   ·   Windows x64"
VIProductVersion "${VERSION}.0"
VIAddVersionKey /LANG=2052 "ProductName" "Celinium"
VIAddVersionKey /LANG=2052 "CompanyName" "Celinium"
VIAddVersionKey /LANG=2052 "ProductVersion" "${VERSION}"
VIAddVersionKey /LANG=2052 "FileVersion" "${VERSION}"
VIAddVersionKey /LANG=2052 "FileDescription" "Celinium 离线安装程序"
VIAddVersionKey /LANG=2052 "LegalCopyright" "Celinium"

!define MUI_ICON "${ICON}"
!define MUI_UNICON "${ICON}"
!define MUI_WELCOMEFINISHPAGE_BITMAP "${MEDIA}\welcome.bmp"
!define MUI_UNWELCOMEFINISHPAGE_BITMAP "${MEDIA}\welcome.bmp"
!define MUI_HEADERIMAGE
!define MUI_HEADERIMAGE_RIGHT
!define MUI_HEADERIMAGE_BITMAP "${MEDIA}\header.bmp"
!define MUI_HEADERIMAGE_UNBITMAP "${MEDIA}\header.bmp"
!define MUI_BGCOLOR "FEFBFF"
!define MUI_TEXTCOLOR "21182B"
!define MUI_INSTFILESPAGE_COLORS "21182B FEFBFF"
!define MUI_WELCOMEPAGE_TITLE "安装 Celinium"
!define MUI_WELCOMEPAGE_TEXT "把错题收进本机题库，遮住答案，手写重做。$\r$\n$\r$\n安装仅对当前用户生效。更新时会保留已有题图、手写过程和复习记录。$\r$\n$\r$\n安装位置$\r$\n$INSTDIR"
!insertmacro MUI_PAGE_WELCOME
!insertmacro MUI_PAGE_INSTFILES
!define MUI_FINISHPAGE_TITLE "Celinium 已安装"
!define MUI_FINISHPAGE_TEXT "可以从开始菜单打开 Celinium。$\r$\n题库保存在文档中的 Celinium 文件夹。"
!define MUI_FINISHPAGE_RUN "$INSTDIR\${EXE}"
!define MUI_FINISHPAGE_RUN_TEXT "启动 Celinium"
!define MUI_FINISHPAGE_SHOWREADME
!define MUI_FINISHPAGE_SHOWREADME_TEXT "创建桌面快捷方式"
!define MUI_FINISHPAGE_SHOWREADME_FUNCTION DesktopShortcut
!define MUI_FINISHPAGE_SHOWREADME_NOTCHECKED
!insertmacro MUI_PAGE_FINISH
!define MUI_UNCONFIRMPAGE_TEXT_TOP "将移除 Celinium 程序和它创建的快捷方式。题库、手写过程和复习记录会保留在文档中的 Celinium 文件夹。"
!insertmacro MUI_UNPAGE_CONFIRM
!insertmacro MUI_UNPAGE_INSTFILES
!define MUI_FINISHPAGE_TITLE "已卸载 Celinium"
!define MUI_FINISHPAGE_TEXT "已保留题库和复习记录。再次安装后即可继续使用。"
!insertmacro MUI_UNPAGE_FINISH
!insertmacro MUI_LANGUAGE "SimpChinese"
SetFont "Chordweave" 9

Var Stage

!macro StopWith CODE MESSAGE
  MessageBox MB_OK|MB_ICONEXCLAMATION "${MESSAGE}" /SD IDOK
  SetErrorLevel ${CODE}
  Quit
!macroend

!macro Initialize PREFIX EVENT
Function ${EVENT}.onInit
  SetShellVarContext current
  SetRegView 64
  StrCpy $INSTDIR "${DEST}"
  System::Call 'kernel32::CreateMutexW(p 0,i 0,w "Local\${MUTEX}") p.r1 ?e'
  Pop $0
  ${If} $0 = 183
    !insertmacro StopWith 10 "另一个安装或卸载窗口正在运行。请先关闭它。"
  ${EndIf}
  ${IfNot} ${Silent}
    InitPluginsDir
    File /oname=$PLUGINSDIR\ChordWeave.ttf "${MEDIA}\ChordWeave-Setup.ttf"
    System::Call 'gdi32::AddFontResourceExW(w "$PLUGINSDIR\ChordWeave.ttf",i 0x10,p 0)i.r0'
  ${EndIf}
  !if "${PREFIX}" == ""
    Call CheckRequirements
  !else
    ReadRegStr $0 HKCU "${ARP}" "InstallLocation"
    ${If} $0 != $INSTDIR
      !insertmacro StopWith 13 "没有找到当前用户的 Celinium 安装记录。"
    ${EndIf}
  !endif
  Call ${PREFIX}CheckFiles
FunctionEnd

Function ${EVENT}.onGUIEnd
  System::Call 'gdi32::RemoveFontResourceExW(w "$PLUGINSDIR\ChordWeave.ttf",i 0x10,p 0)'
FunctionEnd

Function ${PREFIX}CheckFiles
  !insertmacro CheckOne "${EXE}"
  !insertmacro CheckOne "WebView2Loader.dll"
FunctionEnd
!macroend

!macro CheckOne FILE
  ${If} ${FileExists} "$INSTDIR\${FILE}"
    ; Brief read-only indexer or shell icon lookups should not block updates.
    StrCpy $2 0
    ${Do}
      System::Call 'kernel32::CreateFileW(w "$INSTDIR\${FILE}", i 0x40010000, i 7, p 0, i 3, i 0, p 0)p.r0'
      ${If} $0 P<> -1
        System::Call 'kernel32::CloseHandle(p r0)'
        ${ExitDo}
      ${EndIf}
      IntOp $2 $2 + 1
      ${If} $2 >= 6
        !insertmacro StopWith 14 "程序文件正在使用或无法写入。请保存笔迹并退出 Celinium 后再试。"
      ${EndIf}
      Sleep 200
    ${Loop}
  ${EndIf}
!macroend
!insertmacro Initialize "" ""
!insertmacro Initialize "un." "un"

Function CheckRequirements
  ${IfNot} ${RunningX64}
  ${OrIfNot} ${AtLeastWin10}
    !insertmacro StopWith 11 "此安装包需要 64 位 Windows 10 或更高版本。"
  ${EndIf}
  SetRegView 32
  ReadRegStr $0 HKLM "${WEBVIEWKEY}" "pv"
  ${If} $0 == ""
  ${OrIf} $0 == "0.0.0.0"
    ReadRegStr $0 HKCU "${WEBVIEWKEY}" "pv"
  ${EndIf}
  SetRegView 64
  ${If} $0 == ""
  ${OrIf} $0 == "0.0.0.0"
    !insertmacro StopWith 12 "请先安装 Microsoft Edge WebView2 运行时，再打开此安装包。安装程序不会联网下载组件。"
  ${EndIf}
  ReadRegStr $0 HKCU "${ARP}" "InstallLocation"
  ${If} $0 == $INSTDIR
    ReadRegStr $0 HKCU "${ARP}" "DisplayVersion"
    ${VersionCompare} "$0" "${VERSION}" $1
    ${If} $1 == 1
      !insertmacro StopWith 15 "已安装较新版本的 Celinium。为保护现有数据，已取消降级。"
    ${EndIf}
  ${ElseIf} $0 != ""
  ${OrIf} ${FileExists} "$INSTDIR\${EXE}"
  ${OrIf} ${FileExists} "$INSTDIR\WebView2Loader.dll"
  ${OrIf} ${FileExists} "$INSTDIR\Uninstall.exe"
  ${OrIf} ${FileExists} "$INSTDIR\ChordWeave-OFL.txt"
    !insertmacro StopWith 16 "安装位置已被其他文件占用。请先将同名文件移至其他位置。"
  ${EndIf}
FunctionEnd

Function DesktopShortcut
  SetOutPath "$INSTDIR"
  ${IfNot} ${FileExists} "${DESK}\Celinium.lnk"
    CreateShortcut "${DESK}\Celinium.lnk" "$INSTDIR\${EXE}" "" "$INSTDIR\${EXE}" 0 SW_SHOWNORMAL "" "Celinium 离线错题复习"
  ${EndIf}
FunctionEnd

; Replace only the known files, keeping the old set on the same volume until commit.
!macro Publish FILE
  ${If} ${FileExists} "$INSTDIR\${FILE}"
    ClearErrors
    Rename "$INSTDIR\${FILE}" "$Stage\${FILE}.old"
    IfErrors rollback
  ${EndIf}
  ClearErrors
  Rename "$Stage\${FILE}" "$INSTDIR\${FILE}"
  IfErrors rollback
!macroend
!macro Undo FILE
  ${IfNot} ${FileExists} "$Stage\${FILE}"
    Delete "$INSTDIR\${FILE}"
  ${EndIf}
  ${If} ${FileExists} "$Stage\${FILE}.old"
    Rename "$Stage\${FILE}.old" "$INSTDIR\${FILE}"
  ${EndIf}
!macroend
!macro CleanStage SUFFIX
  Delete "$Stage\${EXE}${SUFFIX}"
  Delete "$Stage\WebView2Loader.dll${SUFFIX}"
  Delete "$Stage\ChordWeave-OFL.txt${SUFFIX}"
  Delete "$Stage\Uninstall.exe${SUFFIX}"
  RMDir "$Stage"
!macroend

Section "Celinium"
  Call CheckFiles
  ClearErrors
  SetOutPath "$INSTDIR"
  IfErrors cannotCreate
  GetTempFileName $Stage "$INSTDIR"
  IfErrors cannotCreate
  Delete "$Stage"
  IfErrors cannotCreate
  SetOutPath "$Stage"
  IfErrors cannotCreate
  SetOverwrite on
  File "${PAYLOAD}\${EXE}"
  File "${PAYLOAD}\WebView2Loader.dll"
  File "${PAYLOAD}\ChordWeave-OFL.txt"
  WriteUninstaller "$Stage\Uninstall.exe"
  IfErrors incomplete
  SetOutPath "$INSTDIR"
  !insertmacro Publish "WebView2Loader.dll"
  !insertmacro Publish "ChordWeave-OFL.txt"
  !insertmacro Publish "Uninstall.exe"
  !insertmacro Publish "${EXE}"
  ClearErrors
  WriteRegStr HKCU "${ARP}" "DisplayName" "Celinium"
  WriteRegStr HKCU "${ARP}" "Publisher" "Celinium"
  WriteRegStr HKCU "${ARP}" "InstallLocation" "$INSTDIR"
  WriteRegStr HKCU "${ARP}" "DisplayIcon" '"$INSTDIR\${EXE}",0'
  WriteRegStr HKCU "${ARP}" "UninstallString" '"$INSTDIR\Uninstall.exe"'
  WriteRegStr HKCU "${ARP}" "QuietUninstallString" '"$INSTDIR\Uninstall.exe" /S'
  WriteRegDWORD HKCU "${ARP}" "NoModify" 1
  WriteRegDWORD HKCU "${ARP}" "NoRepair" 1
  WriteRegDWORD HKCU "${ARP}" "EstimatedSize" ${SIZE_KB}
  WriteRegStr HKCU "${ARP}" "DisplayVersion" "${VERSION}"
  IfErrors rollback
  !insertmacro CleanStage ".old"
  ${IfNot} ${FileExists} "${PROGRAMS}\Celinium.lnk"
    CreateShortcut "${PROGRAMS}\Celinium.lnk" "$INSTDIR\${EXE}" "" "$INSTDIR\${EXE}" 0 SW_SHOWNORMAL "" "Celinium 离线错题复习"
  ${EndIf}
  ${GetParameters} $0
  ClearErrors
  ${GetOptions} $0 "/DESKTOP" $1
  IfErrors +2
    Call DesktopShortcut
  SetErrorLevel 0
  Goto done
rollback:
  !insertmacro Undo "${EXE}"
  !insertmacro Undo "Uninstall.exe"
  !insertmacro Undo "ChordWeave-OFL.txt"
  !insertmacro Undo "WebView2Loader.dll"
incomplete:
  SetOutPath "$INSTDIR"
  !insertmacro CleanStage ""
cannotCreate:
  !insertmacro StopWith 17 "安装失败。请检查可用空间和文件夹写入权限，并确认 Celinium 已关闭。"
done:
SectionEnd

; A user may have replaced a shortcut. Resolve it without starting its target.
Function un.RemoveOwnLink
  Pop $4
  ${IfNot} ${FileExists} "$4"
    Return
  ${EndIf}
  !insertmacro ComHlpr_CreateInProcInstance ${CLSID_ShellLink} ${IID_IShellLink} r0 ""
  ${If} $0 P<> 0
    ${IUnknown::QueryInterface} $0 '("${IID_IPersistFile}",.r1)'
    ${If} $1 P<> 0
      ${IPersistFile::Load} $1 '(r4,0).r2'
      ${If} $2 = 0
        ${IShellLink::GetPath} $0 '(.r3,${NSIS_MAX_STRLEN},0,4).r2'
        ${If} $2 = 0
        ${AndIf} $3 == "$INSTDIR\${EXE}"
          Delete "$4"
        ${EndIf}
      ${EndIf}
      ${IUnknown::Release} $1 ""
    ${EndIf}
    ${IUnknown::Release} $0 ""
  ${EndIf}
FunctionEnd

Section "Uninstall"
  Call un.CheckFiles
  Push "${PROGRAMS}\Celinium.lnk"
  Call un.RemoveOwnLink
  Push "${DESK}\Celinium.lnk"
  Call un.RemoveOwnLink
  SetOutPath "$TEMP"
  ClearErrors
  Delete "$INSTDIR\${EXE}"
  Delete "$INSTDIR\WebView2Loader.dll"
  Delete "$INSTDIR\ChordWeave-OFL.txt"
  IfErrors incomplete
  DeleteRegKey HKCU "${ARP}"
  Delete "$INSTDIR\Uninstall.exe"
  RMDir "$INSTDIR"
  SetErrorLevel 0
  Goto done
incomplete:
  !insertmacro StopWith 18 "部分程序文件无法移除。请退出 Celinium 后重试，题库仍会保留。"
done:
SectionEnd
