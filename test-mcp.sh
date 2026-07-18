#!/bin/bash
# SPDX-FileCopyrightText: 2026 Emre Gülay
# SPDX-License-Identifier: PolyForm-Noncommercial-1.0.0

set -euo pipefail

BASE_URL="${BASE_URL:-http://localhost:8080}"
MCP_ENDPOINT="${MCP_ENDPOINT:-/mcp}"
MCP_URL="${BASE_URL}${MCP_ENDPOINT}"

TMP_DIR="$(mktemp -d)"
HEADERS_FILE="$TMP_DIR/headers.txt"
BODY_FILE="$TMP_DIR/body.txt"
TOOLS_FILE="$TMP_DIR/tools.txt"
SESSION_ID=""

cleanup() {
  rm -rf "$TMP_DIR"
}

trap cleanup EXIT

require_command() {
  if ! command -v "$1" >/dev/null 2>&1; then
    printf '❌ Required command is unavailable: %s\n' "$1" >&2
    exit 1
  fi
}

print_separator() {
  printf '%s\n' \
    "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"
}

post_mcp() {
  local payload="$1"

  : > "$HEADERS_FILE"
  : > "$BODY_FILE"

  if [[ -n "$SESSION_ID" ]]; then
    curl -sS --fail-with-body \
      --max-time 10 \
      -D "$HEADERS_FILE" \
      -o "$BODY_FILE" \
      -X POST "$MCP_URL" \
      -H "Content-Type: application/json" \
      -H "Accept: application/json, text/event-stream" \
      -H "Mcp-Session-Id: $SESSION_ID" \
      -d "$payload"
  else
    curl -sS --fail-with-body \
      --max-time 10 \
      -D "$HEADERS_FILE" \
      -o "$BODY_FILE" \
      -X POST "$MCP_URL" \
      -H "Content-Type: application/json" \
      -H "Accept: application/json, text/event-stream" \
      -d "$payload"
  fi
}

json_responses() {
  if jq -e . "$BODY_FILE" >/dev/null 2>&1; then
    cat "$BODY_FILE"
    return
  fi

  awk '
    /^data:/ {
      value = substr($0, 6)
      sub(/^[[:space:]]+/, "", value)
      if (value != "") {
        print value
      }
    }
  ' "$BODY_FILE"
}

require_command curl
require_command jq

printf '🚀 Testing MCP Streamable HTTP endpoint: %s\n' "$MCP_URL"
printf '📤 Initializing MCP session...\n'

post_mcp '{
  "jsonrpc": "2.0",
  "id": 1,
  "method": "initialize",
  "params": {
    "protocolVersion": "2024-11-05",
    "capabilities": {},
    "clientInfo": {
      "name": "bash-mcp-test",
      "version": "1.0.0"
    }
  }
}'

SESSION_ID="$(
  awk -F ': *' 'tolower($1) == "mcp-session-id" {
    value = $2
    sub(/\r$/, "", value)
    print value
    exit
  }' "$HEADERS_FILE"
)"

if [[ -z "$SESSION_ID" ]]; then
  printf '❌ Initialize succeeded but no Mcp-Session-Id header was returned.\n' >&2
  printf '\nResponse headers:\n'
  cat "$HEADERS_FILE"
  printf '\nResponse body:\n'
  cat "$BODY_FILE"
  exit 1
fi

if ! json_responses | jq -e 'select(.id == 1 and .result != null)' >/dev/null; then
  printf '❌ MCP initialize response was not successful.\n' >&2
  cat "$BODY_FILE"
  exit 1
fi

printf '✅ MCP session established: %s\n' "$SESSION_ID"
printf '📤 Sending initialized notification...\n'

post_mcp '{
  "jsonrpc": "2.0",
  "method": "notifications/initialized",
  "params": {}
}'

printf '🔧 Listing MCP tools...\n'

post_mcp '{
  "jsonrpc": "2.0",
  "id": 2,
  "method": "tools/list",
  "params": {}
}'

json_responses | jq -r '
  select(.id == 2 and (.result.tools | type) == "array")
  | .result.tools[].name
' > "$TOOLS_FILE"

TOOLS_FOUND="$(wc -l < "$TOOLS_FILE" | tr -d '[:space:]')"

printf '\n'
print_separator
printf '🧰 MCP Tools (%s)\n' "$TOOLS_FOUND"
print_separator

if [[ "$TOOLS_FOUND" -eq 0 ]]; then
  printf '❌ No MCP tools were returned.\n' >&2
  printf '\nRaw response:\n'
  cat "$BODY_FILE"
  exit 1
fi

awk '{ printf "%2d. %s\n", NR, $0 }' "$TOOLS_FILE"
print_separator
printf '✅ MCP Streamable HTTP test completed successfully\n'
