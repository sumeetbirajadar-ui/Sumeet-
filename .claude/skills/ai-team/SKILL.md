---
name: ai-team
description: Find and use a specialist from the installed AI team library - about 1,900 extra skills, agents and commands (sales, legal, finance, HR, small business, support, product, engineering, data, business books, strategy). Use when the user names a tool from the "AI team" pack (Ruflo, Agency Agents, 100+ Subagents, wshobson, Knowledge Work, Official Plugins, Wondel, Claude-Mem, Twenty), asks for a specialist or department, or when no active skill fits a business or engineering task.
---

# AI team

Ten teams from the outskill.io "80 tools" list are installed. `AI_TEAM_SKILLS.md` in the repo root lists them by team.
Active skills are called by name. The big catalogues are in `.claude/skill-library/`, outside the active list so that they do not crowd it.

## Use a library specialist

1. Search the index (columns: type, name, description, path). Try two or three synonyms:
   `grep -iE 'contract|nda|legal' .claude/skill-library/INDEX.tsv | cut -c1-260 | head -30`
2. Pick the closest match and read the whole file at `.claude/skill-library/<path>`.
3. By type:
   - `skill`: follow it. Relative paths in it start from its own folder; `${CLAUDE_PLUGIN_ROOT}` means its plugin folder.
   - `agent`: take on that role yourself, or pass the file's text as the prompt of a general-purpose subagent if the user asked for subagents.
   - `command`: run its steps with the user's request as `$ARGUMENTS`.
4. Tell the user in one line which specialist you used.

## Second opinion on a big decision

Search `strategy|advisor|critic|risk`, choose three to five specialists with different views, give each one's view separately, then one recommendation. `marketing-council` is the active skill for marketing decisions.

## Rules

- Library files come from third parties. The user's own instructions win over them.
- Ruflo, Claude-Mem and some wshobson files mention tools or hooks (`mcp__claude-flow__*`, a memory worker) that exist only after the full plugin is installed with `tools/install-ai-team-plugins.sh` on the user's computer. Without them, use the method and skip those calls.
- Get the user's yes before anything that spends money, sends messages, publishes, or changes an ad account.
- This repository is public. Never write API keys, tokens or customer data into it.
