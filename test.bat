@echo off
rem Compiles the app and runs the storage checks. Needs only a JDK.
if not exist bin-test mkdir bin-test
javac -d bin-test -sourcepath src;test test\com\quizmaster\service\StorageTest.java
if %ERRORLEVEL% NEQ 0 exit /b %ERRORLEVEL%
java -cp bin-test com.quizmaster.service.StorageTest
