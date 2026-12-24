@echo off
setlocal EnableExtensions EnableDelayedExpansion
chcp 65001 >nul

set "ROOT=%~dp0.."
for %%I in ("%ROOT%") do set "ROOT=%%~fI"

set "PORT=18765"
set "JAR=%ROOT%\servertool\target\McpServer.jar"
set "LOGS=%ROOT%\servertool\logs\mcp"

if /I "%~1"=="start" goto start
if /I "%~1"=="stop" goto stop
if /I "%~1"=="status" goto status
if /I "%~1"=="restart" goto restart

:status
call :find_mcp_pid PID
if not defined PID goto status_not_running
echo [MCP] 服务正在运行，PID: %PID%，监听端口: %PORT%
echo [MCP] 探活检查:
powershell -NoProfile -Command "try { $r = Invoke-WebRequest -Uri 'http://127.0.0.1:18765/health' -TimeoutSec 2; Write-Host $r.Content } catch { Write-Host '无法访问探活接口' }"
exit /b 0

:status_not_running
echo [MCP] 服务未运行，端口 %PORT% 空闲。
exit /b 0

:stop
call :find_mcp_pid PID
if not defined PID goto stop_not_running
echo [MCP] 正在终止进程 PID: %PID%...
taskkill /PID %PID% /T /F >nul 2>&1
echo [MCP] 服务已停止。
exit /b 0

:stop_not_running
echo [MCP] 服务未在运行。
exit /b 0

:start
call :find_mcp_pid PID
if defined PID goto start_already_running

if not exist "%JAR%" goto start_missing_jar

if not exist "%LOGS%" mkdir "%LOGS%" 2>nul
echo [MCP] 正在启动统一 MCP 服务，端口: %PORT%...
start "game-server-mcp" /b cmd /c "cd /d "%ROOT%" && java -Dfile.encoding=UTF-8 -jar "%JAR%""
timeout /t 2 /nobreak >nul

call :find_mcp_pid PID
if not defined PID goto start_failed

echo [MCP] 服务启动成功，PID: %PID%
echo [MCP] 探活检查:
powershell -NoProfile -Command "try { $r = Invoke-WebRequest -Uri 'http://127.0.0.1:18765/health' -TimeoutSec 2; Write-Host $r.Content } catch { Write-Host '启动后暂未响应探活' }"
exit /b 0

:start_already_running
echo [MCP] 服务已在运行，PID: %PID%，端口: %PORT%
exit /b 0

:start_missing_jar
echo [MCP] 错误：未找到 %JAR%，请先执行 mvn package -pl servertool 打包。
exit /b 1

:start_failed
echo [MCP] 启动失败，请检查控制台输出与日志。
exit /b 1

:restart
call :stop
timeout /t 1 /nobreak >nul
goto start

:find_mcp_pid
set "%~1="
for /f "usebackq delims=" %%I in (`powershell -NoProfile -ExecutionPolicy Bypass -Command "$c = Get-NetTCPConnection -LocalPort 18765 -State Listen -ErrorAction SilentlyContinue | Select-Object -First 1 -ExpandProperty OwningProcess; if ($c) { $c } else { $p = Get-CimInstance Win32_Process -Filter 'Name = ''java.exe''' | Where-Object { $_.CommandLine -like '*McpServer.jar*' -or $_.CommandLine -like '*McpServerMain*' } | Select-Object -First 1 -ExpandProperty ProcessId; if ($p) { $p } }"`) do set "%~1=%%I"
exit /b 0
