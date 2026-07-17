@echo off
REM Roots & Leaf - run the Java backend.
REM Works on Windows with just a Java Runtime (JRE) - no JDK, no javac,
REM and no internet connection required.
cd /d "%~dp0"

where java >nul 2>nul
if errorlevel 1 (
  echo java not found. Install Java ^(JRE or JDK, 11 or newer^) and try again.
  echo   https://adoptium.net/
  pause
  exit /b 1
)

if exist out\Server.class (
  REM Precompiled classes are shipped in the download - just run them.
  echo Starting server...
  java -cp out Server %*
  pause
  exit /b 0
)

where javac >nul 2>nul
if errorlevel 1 (
  echo out\Server.class is missing and javac isn't available to rebuild it.
  echo Re-download the project ^(it ships precompiled^), or install a JDK.
  pause
  exit /b 1
)

if not exist out mkdir out
javac -d out server\Server.java
echo Starting server...
java -cp out Server %*
pause
