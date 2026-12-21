@echo off
where gradle >nul 2>nul
if errorlevel 1 (
  echo Gradle 9.2.1+ is required. Install Gradle and add it to PATH.
  exit /b 1
)
gradle --version
echo This project requires Gradle 9.2.1 or newer for Fabric Loom 1.14.10.
gradle --no-daemon build
if errorlevel 1 exit /b %errorlevel%
echo Build complete. Check build\libs\ for the remapped Fabric mod JAR.
