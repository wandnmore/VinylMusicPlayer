@echo off
py -3 "%~dp0flac_to_mp3.py" %*
if errorlevel 1 pause
