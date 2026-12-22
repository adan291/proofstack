@echo off
setlocal
set "DEMO=%USERPROFILE%\Proofstack\demo"
if not exist "%DEMO%" mkdir "%DEMO%"
if not exist "%DEMO%\profile.yaml" copy /-y "%~dp0example.yaml" "%DEMO%\profile.yaml"
"%~dp0Proofstack.exe" studio "%DEMO%\profile.yaml"
if errorlevel 1 pause
