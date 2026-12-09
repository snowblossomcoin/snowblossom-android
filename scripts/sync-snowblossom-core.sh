#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
PROJECT_DIR="$(cd "$SCRIPT_DIR/.." && pwd)"
SNOWBLOSSOM_DIR="${SNOWBLOSSOM_DIR:-$HOME/git/snowblossom.git}"
LIBS_DIR="$PROJECT_DIR/app/libs"

TARGETS=(
  "//client:client_android"
  "//lib:lib_android"
  "//protolib:protogrpc"
  "//protolib:snow_java_proto"
  "@duckutil//:duckutil_lib"
  "@duckutil//:lobstack_lib"
  "@duckutil//:duckutil_jsonrpc_lib"
)

echo "Building SnowBlossom Android core targets in $SNOWBLOSSOM_DIR..."
(
  cd "$SNOWBLOSSOM_DIR"
  bazel build "${TARGETS[@]}"
)

mkdir -p "$LIBS_DIR"

QUERY="set(${TARGETS[*]})"
mapfile -t OUTPUT_FILES < <(
  cd "$SNOWBLOSSOM_DIR"
  bazel cquery --output=files "$QUERY" 2>/dev/null
)

COPIED=0
for rel_path in "${OUTPUT_FILES[@]}"; do
  case "$rel_path" in
    *-src.jar) continue ;;
    *.jar) ;;
    *) continue ;;
  esac

  src="$SNOWBLOSSOM_DIR/$rel_path"
  base="$(basename "$rel_path")"
  dst="$LIBS_DIR/$base"
  tmp="$LIBS_DIR/.${base}.tmp.$$"

  cp "$src" "$tmp"
  chmod 0644 "$tmp"
  mv "$tmp" "$dst"
  echo "Synced $base"
  COPIED=$((COPIED + 1))
done

if [ "$COPIED" -eq 0 ]; then
  echo "ERROR: No jars were synced!" >&2
  exit 1
fi

echo "Done! Synced $COPIED jars into $LIBS_DIR."
