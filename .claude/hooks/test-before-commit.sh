#!/bin/sh
# Claude Code PreToolUse hook: a `git commit` goes ahead only if `./gradlew test` passes while code or
# build files have changes. Exit 2 blocks the commit and shows Claude the failure.
cmd=$(jq -r '.tool_input.command // empty')
printf '%s' "$cmd" | grep -Eq '(^|[^[:alnum:]_.-])git([[:space:]][^;&|]*)?[[:space:]]commit([^[:alnum:]_-]|$)' || exit 0
cd "$CLAUDE_PROJECT_DIR" || exit 0
[ -n "$(git status --porcelain -- src build.gradle settings.gradle gradle gradlew)" ] || exit 0
log=$(mktemp)
if ./gradlew test --console=plain >"$log" 2>&1; then rm -f "$log"; exit 0; fi
{ echo "Commit blocked: ./gradlew test failed on the working tree. Fix the code, or for an intended route"
  echo "change update BehaviourTest's expected lines and say why in the PR."; tail -n 40 "$log"; } >&2
rm -f "$log"
exit 2
