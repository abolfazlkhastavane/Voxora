#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"

if ! command -v gh >/dev/null 2>&1; then
  echo "GitHub CLI (gh) is required. Install it from https://cli.github.com/" >&2
  exit 1
fi
gh auth status

if ! git rev-parse --is-inside-work-tree >/dev/null 2>&1; then
  git init --initial-branch=main
fi

if ! git config user.name >/dev/null; then
  git config user.name "Drkhaste"
fi
if ! git config user.email >/dev/null; then
  login="$(gh api user --jq .login)"
  id="$(gh api user --jq .id)"
  git config user.email "${id}+${login}@users.noreply.github.com"
fi

git add -A
if ! git rev-parse --verify HEAD >/dev/null 2>&1 || ! git diff --cached --quiet; then
  git commit -m "Initial Voxora multiplatform source"
fi

if gh repo view Drkhaste/voxora >/dev/null 2>&1; then
  if ! git remote get-url origin >/dev/null 2>&1; then
    git remote add origin https://github.com/Drkhaste/voxora.git
  fi
  git push -u origin main
else
  gh repo create Drkhaste/voxora --public --source=. --remote=origin --push
fi

echo "Published: https://github.com/Drkhaste/voxora"
