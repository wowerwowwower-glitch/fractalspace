@echo off
setlocal
set ROOT=%~dp0..
set WIDTH=%1
set HEIGHT=%2
set OUTPUT=%3
if "%WIDTH%"=="" set WIDTH=720
if "%HEIGHT%"=="" set HEIGHT=480
if "%OUTPUT%"=="" set OUTPUT=%ROOT%\artifacts\raymarch\mandelbulb-surface-hd.png
java -Djava.awt.headless=true -jar "%ROOT%\artifacts\fractalspace-raymarcher-0.4.0.jar" %WIDTH% %HEIGHT% "%OUTPUT%"
if errorlevel 1 exit /b %errorlevel%
endlocal
