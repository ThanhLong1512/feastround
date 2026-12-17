#!/usr/bin/env bash
# Installs every extension listed in .vscode/extensions.json.
#
#   tools/dev/install-vscode-extensions.sh            # install
#   tools/dev/install-vscode-extensions.sh --dry-run  # only list
#
# WSL: run it from a VS Code terminal opened in WSL, so extensions land in the WSL side.
# macOS: if `code` is not on PATH, the app's bundled CLI is used.
set -euo pipefail
export NODE_OPTIONS="${NODE_OPTIONS:-} --no-deprecation"  # hide harmless Node warnings from the VS Code CLI

root="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
list="$root/.vscode/extensions.json"
dry_run=false
[[ "${1:-}" == "--dry-run" ]] && dry_run=true

if command -v code >/dev/null 2>&1; then
  code_cli="code"
elif [[ -x "/Applications/Visual Studio Code.app/Contents/Resources/app/bin/code" ]]; then
  code_cli="/Applications/Visual Studio Code.app/Contents/Resources/app/bin/code"
else
  echo "VS Code CLI not found. In VS Code: Command Palette → 'Shell Command: Install code command in PATH'." >&2
  exit 1
fi

# IDs look like "publisher.name"; comment lines are skipped.
ids=()  # bash 3.2 compatible (macOS), so no mapfile
while IFS= read -r id; do ids+=("$id"); done < <(grep -v '^[[:space:]]*//' "$list" | grep -oE '"[a-z0-9-]+\.[a-z0-9-]+"' | tr -d '"')
installed="$("$code_cli" --list-extensions 2>/dev/null | tr '[:upper:]' '[:lower:]' || true)"

new=0
for id in "${ids[@]}"; do
  if grep -qx "$id" <<<"$installed"; then
    echo "  ok      $id"
  elif $dry_run; then
    echo "  missing $id"; new=$((new + 1))
  else
    echo "  install $id"
    "$code_cli" --install-extension "$id" --force >/dev/null && new=$((new + 1)) || echo "  FAILED  $id" >&2
  fi
done
echo "${#ids[@]} recommended, $new $($dry_run && echo missing || echo installed)."
