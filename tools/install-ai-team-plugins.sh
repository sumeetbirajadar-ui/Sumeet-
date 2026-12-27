#!/usr/bin/env bash
# Run on your own computer (needs Claude Code, git and Node.js).
# Installs the tools that need background hooks, a server, or that have no licence to be copied into this public repo.
# These plugins run their own code on your computer in every Claude session. Remove one with: claude plugin uninstall <name>
set -uo pipefail
command -v claude >/dev/null || { echo "Install Claude Code first: https://claude.com/claude-code"; exit 1; }
add() { echo "== $2"; claude plugin marketplace add "$1" && claude plugin install "$2" || echo "!! $2 was not installed"; }
add thedotmack/claude-mem claude-mem@thedotmack        # long-term memory
add ruvnet/ruflo ruflo-core@ruflo                      # agent swarms
# Advisory panel (LLM Council): its repo has no licence, so it is downloaded, not stored here.
d="$HOME/.claude/skills/llm-council"
[ -d "$d" ] || git clone --depth 1 https://github.com/aiwithremy/claude-skills-llm-council "$d"
cat <<'T'

Optional, self-hosted apps:
  Postiz (post scheduler)  https://docs.postiz.com
  Twenty (CRM)             https://docs.twenty.com
T
