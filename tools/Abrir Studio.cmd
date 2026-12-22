@echo off
setlocal
"%~dp0Proofstack.exe" setup "%USERPROFILE%\Proofstack\mi-perfil"
if errorlevel 1 pause
