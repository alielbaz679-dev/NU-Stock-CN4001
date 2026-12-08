@echo off
setlocal
pushd "%~dp0" || goto folderError
if not exist "src\NuStock.java" goto sourceError
if not exist "src\ConsoleInput.cs" goto sourceError
where javac.exe >nul 2>&1 || goto jdkError
where java.exe >nul 2>&1 || goto jdkError
javac -encoding UTF-8 --release 11 -d out "src\NuStock.java"
if errorlevel 1 goto compileError
set "nativeInput="
set "consoleCompiler=%SystemRoot%\Microsoft.NET\Framework64\v4.0.30319\csc.exe"
if not exist "%consoleCompiler%" set "consoleCompiler=%SystemRoot%\Microsoft.NET\Framework\v4.0.30319\csc.exe"
if exist "%consoleCompiler%" (
    "%consoleCompiler%" /nologo /target:exe /out:out\ConsoleInput.exe "src\ConsoleInput.cs" >nul 2>&1
    if not errorlevel 1 set "nativeInput=-Dnu.windowsInput=true"
)
if not defined nativeInput echo Windows password mask unavailable. Interactive passwords will still be hidden.
java %nativeInput% -cp out NuStock
set "result=%errorlevel%"
if not "%result%"=="0" echo NU Stock could not complete its run. See the message above.
goto finish

:sourceError
echo Extract the entire NU Stock ZIP before running this file. The src folder is missing.
goto failed

:jdkError
echo Java 11 or newer is required. Install a JDK, put its bin folder on PATH, and reopen this launcher.
goto failed

:compileError
echo Compilation failed. Check the error above and confirm javac is version 11 or newer.
goto failed

:folderError
echo The launcher could not open the project folder.
pause
exit /b 1

:failed
set "result=1"

:finish
popd
pause
exit /b %result%
