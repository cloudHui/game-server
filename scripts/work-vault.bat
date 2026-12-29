@echo off
chcp 65001 >nul
setlocal

rem 桌面 work 目录加密打包 / 校验 / 解密还原入口（约定格式：WVLT v1 = ZIP + AES-256-GCM + PBKDF2）
set "ROOT=%~dp0.."
set "CLASSES=%ROOT%\servertool\target\classes"
set "DEFAULT_SRC=%USERPROFILE%\Desktop\work"
set "DEFAULT_VAULT=%ROOT%\servertool\work-vault\work.vault"

if not exist "%CLASSES%\com\gamer\data\file\vault\WorkVault.class" (
    echo [WorkVault] 正在编译 servertool...
    pushd "%ROOT%"
    call mvn -pl servertool test-compile -q
    if errorlevel 1 (
        popd
        exit /b 1
    )
    popd
)

set "ACTION=%~1"
if "%ACTION%"=="" goto :usage

if /i "%ACTION%"=="pack" (
    set "SRC=%~2"
    set "OUT=%~3"
    if "%SRC%"=="" set "SRC=%DEFAULT_SRC%"
    if "%OUT%"=="" set "OUT=%DEFAULT_VAULT%"
    java -Dfile.encoding=UTF-8 -cp "%CLASSES%" com.gamer.data.file.vault.WorkVault pack "%SRC%" "%OUT%"
    exit /b %errorlevel%
)

if /i "%ACTION%"=="unpack" (
    set "IN=%~2"
    set "DST=%~3"
    if "%IN%"=="" set "IN=%DEFAULT_VAULT%"
    if "%DST%"=="" set "DST=%DEFAULT_SRC%"
    java -Dfile.encoding=UTF-8 -cp "%CLASSES%" com.gamer.data.file.vault.WorkVault unpack "%IN%" "%DST%"
    exit /b %errorlevel%
)

if /i "%ACTION%"=="verify" (
    set "IN=%~2"
    if "%IN%"=="" set "IN=%DEFAULT_VAULT%"
    java -Dfile.encoding=UTF-8 -cp "%CLASSES%" com.gamer.data.file.vault.WorkVault verify "%IN%"
    exit /b %errorlevel%
)

:usage
echo 用法:
echo   scripts\work-vault.bat pack   [源目录，默认桌面 work] [密文路径，默认 servertool\work-vault\work.vault]
echo   scripts\work-vault.bat verify [密文路径]
echo   scripts\work-vault.bat unpack [密文路径] [还原目录，默认桌面 work]
echo 说明: 口令通过交互隐藏输入或环境变量 WORK_VAULT_PASS 提供，不写入 Git。
exit /b 1
