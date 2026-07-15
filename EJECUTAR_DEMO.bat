@echo off
cd /d "%~dp0"
echo =============================================
echo   WEBPAY PLUS + MYSQL - PUERTO 8081
echo =============================================
where javac >nul 2>nul
if errorlevel 1 (
  echo ERROR: No se encontro javac. Debes usar JDK 21.
  pause
  exit /b 1
)
echo Comprobando Java...
javac -version
echo.
echo IMPORTANTE: MySQL debe estar iniciado y la clave de root debe coincidir con application.properties.
echo Si root tiene clave, ejecuta antes: set DB_PASSWORD=tu_clave
call mvnw.cmd clean spring-boot:run
pause
