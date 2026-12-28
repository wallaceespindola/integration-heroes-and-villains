#!/bin/bash
# Series checks for one part. The checker expects docs/articles/<platform>, so it runs on a temporary copy.
# Usage: scripts/check_part.sh part-1-heroes|part-2-villains
set -euo pipefail
root=$(cd "$(dirname "$0")/.." && pwd)
part=$1
checker=${CHECK_SERIES:-$HOME/.claude/skills/article-cross-review/scripts/check_series.py}
[ -d "$root/docs/articles/$part" ] || { echo "no such part: $part" >&2; exit 2; }
view=$(mktemp -d)
trap 'rm -rf "$view"' EXIT
rsync -a --exclude .git --exclude target --exclude docs/articles "$root/" "$view/"
mkdir -p "$view/docs/articles"
cp -R "$root/docs/articles/$part/." "$view/docs/articles/"
python3 "$checker" "$view" --repo-url https://github.com/wallaceespindola/integration-heroes-and-villains
