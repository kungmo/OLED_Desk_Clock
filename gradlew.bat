@echo off
setlocal
cd /d "%~dp0"
if defined JAVA_HOME (
    set "JAVA_COMMAND=%JAVA_HOME%\bin\java.exe"
) else if exist "%ProgramFiles%\Android\Android Studio\jbr\bin\java.exe" (
    set "JAVA_COMMAND=%ProgramFiles%\Android\Android Studio\jbr\bin\java.exe"
) else (
    set "JAVA_COMMAND=java.exe"
)
set "WRAPPER=%~dp0gradle\wrapper\gradle-wrapper.jar"
"%JAVA_COMMAND%" "%~dp0tools\PrepareGradle.java" "%WRAPPER%"
if errorlevel 1 exit /b 1
if "%~1"=="--prepare" (
    echo Gradle wrapper is ready. Open the OledDeskClock folder in Android Studio.
    exit /b 0
)
"%JAVA_COMMAND%" -classpath "%WRAPPER%" org.gradle.wrapper.GradleWrapperMain %*
exit /b %ERRORLEVEL%
