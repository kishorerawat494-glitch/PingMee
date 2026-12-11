@echo off
setlocal EnableExtensions DisableDelayedExpansion
title PingMee - Manual GitHub push
where git >nul 2>nul
if errorlevel 1 goto :no_git

rem Use the current Git checkout, or the checkout containing this file.
git rev-parse --show-toplevel >nul 2>nul
if not errorlevel 1 goto :find_root
cd /d "%~dp0" || goto :no_repo
:find_root
set "ROOT="
for /f "delims=" %%R in ('git rev-parse --show-toplevel 2^>nul') do set "ROOT=%%R"
if not defined ROOT goto :no_repo
pushd "%ROOT%" || goto :no_repo
set "EXITCODE=1"

set "REMOTE="
for /f "delims=" %%R in ('git remote get-url --push origin 2^>nul') do set "REMOTE=%%R"
if /i "%REMOTE%"=="https://github.com/kishorerawat494-glitch/PingMee.git" goto :check_fetch
if /i "%REMOTE%"=="https://github.com/kishorerawat494-glitch/PingMee" goto :check_fetch
if /i "%REMOTE%"=="git@github.com:kishorerawat494-glitch/PingMee.git" goto :check_fetch
if /i "%REMOTE%"=="ssh://git@github.com/kishorerawat494-glitch/PingMee.git" goto :check_fetch
goto :wrong_repo

:check_fetch
set "FETCH="
for /f "delims=" %%R in ('git remote get-url origin 2^>nul') do set "FETCH=%%R"
if /i "%FETCH%"=="https://github.com/kishorerawat494-glitch/PingMee.git" goto :check_branch
if /i "%FETCH%"=="https://github.com/kishorerawat494-glitch/PingMee" goto :check_branch
if /i "%FETCH%"=="git@github.com:kishorerawat494-glitch/PingMee.git" goto :check_branch
if /i "%FETCH%"=="ssh://git@github.com/kishorerawat494-glitch/PingMee.git" goto :check_branch
goto :wrong_repo

:check_branch
set "BRANCH="
for /f "delims=" %%B in ('git symbolic-ref --quiet --short HEAD 2^>nul') do set "BRANCH=%%B"
if not "%BRANCH%"=="main" goto :wrong_branch
git rev-parse --verify HEAD >nul 2>nul
if errorlevel 1 goto :no_history
for %%P in (MERGE_HEAD CHERRY_PICK_HEAD REVERT_HEAD rebase-merge rebase-apply sequencer) do (
  for /f "delims=" %%G in ('git rev-parse --git-path %%P') do if exist "%%G" goto :in_progress
)

echo Fetching current GitHub main...
git fetch --no-tags origin refs/heads/main:refs/remotes/origin/main
if errorlevel 1 goto :failed
git merge-base --is-ancestor refs/remotes/origin/main HEAD
if errorlevel 1 goto :remote_ahead

echo.
git status --short
if errorlevel 1 goto :failed
echo.
echo Untracked files are never added automatically.
echo A. Review and stage selected tracked changes interactively.
echo P. Continue with only the files already staged, or existing local commits.
echo Q. Quit without pushing.
choice /C APQ /N /M "Choose A, P, or Q: "
if errorlevel 3 goto :cancel
if errorlevel 2 goto :review
if not errorlevel 1 goto :failed
git -c core.pager=cat add -p
if errorlevel 1 goto :failed

:review
git diff --cached --check
if errorlevel 1 goto :failed
git diff --cached --quiet
if errorlevel 2 goto :failed
if not errorlevel 1 goto :show_commits
git diff --cached --quiet -- ":(glob)**/config/private/**" ":(glob)**/.env" ":(glob)**/.env.*" ":(glob)**/*.jks" ":(glob)**/*.keystore" ":(glob)**/*.p12" ":(glob)**/*.pfx" ":(glob)**/*.pem" ":(glob)**/*.key" ":(glob)**/google-services.json" ":(glob)**/supabase.properties" ":(glob)**/.aws/**" ":(glob)**/.npmrc"
if errorlevel 1 goto :private_files
echo.
echo Staged changes:
git --no-pager diff --cached --stat
git --no-pager diff --cached --name-status
echo.
echo Only staged files will be committed. Do not include private config or credentials.
choice /C YN /N /M "Commit these changes as 'Update PingMee source'? [Y/N] "
if not errorlevel 1 goto :failed
if errorlevel 2 goto :cancel
git commit -m "Update PingMee source"
if errorlevel 1 goto :failed

:show_commits
git diff --quiet --diff-filter=U
if errorlevel 1 goto :in_progress
git merge-base --is-ancestor refs/remotes/origin/main HEAD
if errorlevel 1 goto :remote_ahead
set "AHEAD="
for /f "delims=" %%N in ('git rev-list --count refs/remotes/origin/main..HEAD') do set "AHEAD=%%N"
if not defined AHEAD goto :failed
if "%AHEAD%"=="0" goto :already_done

rem Check both newly created and pre-existing outgoing commits for obvious private paths.
rem The checked list below uses Git history, not only the final diff.
set "PRIVATE="
for /f "delims=" %%H in ('git log --full-history -1 --format^=%%H refs/remotes/origin/main..HEAD -- ":(glob)**/config/private/**" ":(glob)**/.env" ":(glob)**/.env.*" ":(glob)**/*.jks" ":(glob)**/*.keystore" ":(glob)**/*.p12" ":(glob)**/*.pfx" ":(glob)**/*.pem" ":(glob)**/*.key" ":(glob)**/google-services.json" ":(glob)**/supabase.properties" ":(glob)**/.aws/**" ":(glob)**/.npmrc"') do set "PRIVATE=%%H"
if defined PRIVATE goto :private_files

echo.
echo Outgoing commits to kishorerawat494-glitch/PingMee main:
git --no-pager log --oneline refs/remotes/origin/main..HEAD
if errorlevel 1 goto :failed
git --no-pager diff --stat refs/remotes/origin/main..HEAD
if errorlevel 1 goto :failed
choice /C YN /N /M "Push these commits to GitHub main now? [Y/N] "
if not errorlevel 1 goto :failed
if errorlevel 2 goto :cancel
git push "%REMOTE%" HEAD:refs/heads/main
if errorlevel 1 goto :failed
echo.
echo Push succeeded. Check the QA APK workflow:
echo https://github.com/kishorerawat494-glitch/PingMee/actions
set "EXITCODE=0"
goto :finish

:already_done
echo Nothing to push. main matches GitHub.
set "EXITCODE=0"
goto :finish
:cancel
echo Cancelled. Nothing was pushed. Any local stages or commits you already made are kept.
set "EXITCODE=0"
goto :finish
:wrong_repo
echo Stopped: origin is not the official PingMee GitHub repository.
goto :finish
:wrong_branch
echo Stopped: switch to main manually after reviewing local changes, then rerun.
goto :finish
:no_history
echo Stopped: clone the existing PingMee repository first. This script does not create a new history.
goto :finish
:in_progress
echo Stopped: finish or abort the merge, rebase, cherry-pick or revert before pushing.
goto :finish
:remote_ahead
echo Stopped: GitHub main is ahead or histories diverged. Sync and resolve locally; no force push is used.
goto :finish
:private_files
echo Stopped: an outgoing commit contains a private configuration or key path.
echo Remove it from all outgoing commits before rerunning. Nothing was pushed.
goto :finish
:failed
echo Stopped: Git reported an error above. Review it before trying again.
goto :finish
:no_git
echo Git for Windows is required: https://git-scm.com/download/win
pause
exit /b 1
:no_repo
echo Run this file from your local PingMee checkout, or place it in the PingMee repo folder.
pause
exit /b 1
:finish
echo.
popd
pause
exit /b %EXITCODE%
