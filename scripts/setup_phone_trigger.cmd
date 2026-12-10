@echo off
rem Starts the Hub Movies phone listener at every Windows sign-in (a shortcut in the Startup
rem folder), and starts it now. The listener runs hidden (pythonw) and only scrapes when the
rem phone Shortcut posts to its ntfy topic. To undo: delete "Hub Movies phone trigger" from
rem the Startup folder (Win+R, shell:startup) and end pythonw.exe in Task Manager.
setlocal
set PYW=C:\Users\maney\AppData\Local\Python\bin\pythonw.exe
set SCRIPT=%~dp0movie_phone_trigger.py
set ROOT=%~dp0..
powershell -NoProfile -Command "$s = (New-Object -ComObject WScript.Shell).CreateShortcut([Environment]::GetFolderPath('Startup') + '\Hub Movies phone trigger.lnk'); $s.TargetPath = '%PYW%'; $s.Arguments = '\"%SCRIPT%\"'; $s.WorkingDirectory = '%ROOT%'; $s.Description = 'Runs the Hub Movies scraper when the phone Shortcut is pressed'; $s.Save()"
if errorlevel 1 (
  echo Couldn't create the Startup shortcut.
  exit /b 1
)
rem Start it now too, unless it's already running.
powershell -NoProfile -Command "if (-not (Get-CimInstance Win32_Process -Filter \"Name='pythonw.exe'\" | Where-Object { $_.CommandLine -like '*movie_phone_trigger.py*' })) { Start-Process -FilePath '%PYW%' -ArgumentList '\"%SCRIPT%\"' -WorkingDirectory '%ROOT%' }"
echo Phone listener set up: it starts at every sign-in and is running now.
