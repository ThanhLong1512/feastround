#!/usr/bin/env bash
# Shows which GitHub account and commit identity the current folder uses.
# Run it inside a repo before committing or pushing.
set -uo pipefail

echo "Folder        : $(pwd)"
echo "Commit name   : $(git config user.name 2>/dev/null || echo '<not set>')"
echo "Commit email  : $(git config user.email 2>/dev/null || echo '<not set>')"
echo "Signing       : $(git config commit.gpgsign 2>/dev/null || echo false) ($(git config gpg.format 2>/dev/null || echo gpg))"

remote="$(git remote get-url origin 2>/dev/null || true)"
echo "Remote origin : ${remote:-<none>}"

host="github.com"
[[ "$remote" == *"github-personal"* ]] && host="github-personal"
greeting="$(ssh -T -o BatchMode=yes -o ConnectTimeout=8 "git@$host" 2>&1 | grep -o 'Hi [^!]*' || true)"
echo "SSH account   : ${greeting#Hi }  (via $host)"

if command -v gh >/dev/null 2>&1; then
  echo "gh active     : $(gh api user --jq .login 2>/dev/null || echo '<not logged in>')"
fi
