@echo off
cd /d "%~dp0.."
call mvn -q -pl common,client -am clean install -DskipTests && mvn -q -pl client javafx:run
