@echo off
setlocal
cd /d "%~dp0"
echo === Dong bo ma nguon web vao du an Android ===
call npx.cmd cap sync android
if errorlevel 1 (
  echo Loi khi chay npx cap sync android.
  pause
  exit /b 1
)

echo === Kiem tra Java ===
where java >nul 2>nul
if errorlevel 1 (
  echo [THIEU JAVA JDK] May tinh chua cai JDK 17/21 hoac Android Studio.
  echo Vui long cai Android Studio hoac JDK 17+, sau do chay lai file nay
  echo hoac mo thu muc "android" bang Android Studio roi chon Build ^> Build APK(s).
  pause
  exit /b 1
)

echo === Dang dong goi APK Debug ===
cd android
call gradlew.bat assembleDebug
if errorlevel 1 (
  echo Loi khi bien dich APK. Hay mo thu muc "android" trong Android Studio de kiem tra SDK.
  pause
  exit /b 1
)

echo.
echo [THANH CONG] File APK da duoc tao tai:
echo %~dp0android\app\build\outputs\apk\debug\app-debug.apk
pause
