@echo off
setlocal
set "GG_WRAPPER=%~dp0gradle\wrapper\gradle-wrapper.jar"
powershell -NoProfile -Command "$ErrorActionPreference='Stop'; $jar=$env:GG_WRAPPER; $sha='81a82aaea5abcc8ff68b3dfcb58b3c3c429378efd98e7433460610fecd7ae45f'; if (!(Test-Path $jar)) { $tmp=$jar+'.'+[guid]::NewGuid(); try { Invoke-WebRequest -UseBasicParsing -TimeoutSec 30 'https://raw.githubusercontent.com/gradle/gradle/v8.13.0/gradle/wrapper/gradle-wrapper.jar' -OutFile $tmp; if ((Get-FileHash $tmp).Hash -ne $sha) {throw 'Wrapper checksum mismatch'}; Move-Item $tmp $jar } finally {Remove-Item $tmp -ErrorAction SilentlyContinue} }; if ((Get-FileHash $jar).Hash -ne $sha) {throw 'Wrapper checksum mismatch'}"
if errorlevel 1 exit /b 1
set "GG_JAVA=java"
if defined JAVA_HOME set "GG_JAVA=%JAVA_HOME%\bin\java.exe"
"%GG_JAVA%" -classpath "%GG_WRAPPER%" org.gradle.wrapper.GradleWrapperMain %*
exit /b %errorlevel%
