#!/usr/bin/env bash
# Checks community scripts: folder layout, script.properties, compile against the API stub, bytecode scan.
# Usage: bash tools/check.sh [name ...]   (no names = every folder in scripts/)
# Needs JDK 21: javac and java on PATH (or JAVA_HOME set).
set -uo pipefail
cd "$(dirname "$0")/.."

JAVAC=javac
JAVA=java
if [ -n "${JAVA_HOME:-}" ]; then JAVAC="$JAVA_HOME/bin/javac"; JAVA="$JAVA_HOME/bin/java"; fi
STUB=sdk/djurs-api-stub.jar
[ -f "$STUB" ] || { echo "missing $STUB"; exit 2; }

if [ $# -eq 0 ]; then
  set -- $(ls scripts)
fi

failed=0
fail() { echo "FAIL $name: $*"; failed=1; }

for name in "$@"; do
  name="${name%/}"; name="${name#scripts/}"
  dir="scripts/$name"
  echo "== $name"
  if ! [[ "$name" =~ ^[a-z0-9]+(-[a-z0-9]+)*$ ]]; then fail "folder name must be lowercase letters, digits and dashes"; continue; fi
  [ -d "$dir" ] || { fail "no folder $dir"; continue; }
  [ -f "$dir/README.md" ] || fail "README.md missing"
  props="$dir/script.properties"
  if [ -f "$props" ]; then
    prop() { grep -E "^$1=" "$props" | head -1 | cut -d= -f2- | tr -d '\r' | sed 's/^ *//;s/ *$//'; }
    [ -n "$(prop authors)" ] || fail "script.properties: authors= is empty"
    case "$(prop membership)" in f2p|members) ;; *) fail "script.properties: membership= must be f2p or members";; esac
    [ -n "$(prop xp)" ] || fail "script.properties: xp= is empty (use none if the script gives no xp)"
  else
    fail "script.properties missing"
  fi
  pkg="community/${name//-/}"
  [ -d "$dir/src" ] || { fail "src/ missing"; continue; }
  mapfile -t sources < <(find "$dir/src" -name '*.java' | sort)
  [ ${#sources[@]} -gt 0 ] || { fail "no .java files in src/"; continue; }
  for s in "${sources[@]}"; do
    case "$s" in "$dir/src/$pkg/"*) ;; *) fail "$s is outside src/$pkg/ (package ${pkg//\//.})";; esac
  done
  grep -lq "@ScriptManifest" "${sources[@]}" || fail "no class with @ScriptManifest"
  if find "$dir" \( -name '*.jar' -o -name '*.class' -o -name '*.dll' -o -name '*.exe' -o -name '*.so' -o -name '*.dylib' \) | grep -q .; then
    fail "binary files (jar/class/dll/exe/so/dylib) are not accepted; send source code only"
  fi
  out="$(mktemp -d)"
  if ! "$JAVAC" --release 21 -encoding UTF-8 -proc:none -Xlint:-options -cp "$STUB" -d "$out" "${sources[@]}"; then
    fail "does not compile against $STUB"
    rm -rf "$out"; continue
  fi
  while IFS= read -r c; do
    case "$c" in "$out/$pkg/"*) ;; *) fail "class ${c#$out/} is outside package ${pkg//\//.}";; esac
  done < <(find "$out" -name '*.class')
  if [ -d "$dir/resources" ]; then cp -r "$dir/resources/." "$out/"; fi
  if ! "$JAVA" tools/ScriptScan.java "$out"; then fail "bytecode scan refused it (see DENY lines above)"; fi
  rm -rf "$out"
done

if [ $failed -ne 0 ]; then echo "checks failed"; exit 1; fi
echo "all checks passed"
