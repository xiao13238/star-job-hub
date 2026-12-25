@echo off
chcp 65001 >nul
cd /d "%~dp0"
if exist ".venv\Scripts\python.exe" (
  set "PY=.venv\Scripts\python.exe"
) else (
  set "PY=python"
)
echo ============================================================
echo  XingZhiHui Admin AI Audit Agent
echo  URL: http://127.0.0.1:8001  Health: /health
echo  Keep this window open while using the AI panel.
echo ============================================================
"%PY%" -m uvicorn app:app --host 127.0.0.1 --port 8001
pause
