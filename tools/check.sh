#!/usr/bin/env bash
# Checks community scripts: folder layout, script.properties, compile against the API stub, bytecode scan, minimum API.
# Usage: bash tools/check.sh [--build] [--base <git ref>] [name ...]   (no names = every folder in scripts/)
#   --build: also write out/community-<name>.jar to test in your own client (see README, "Test in the client").
#   --base:  compare with that commit (e.g. origin/main): a changed script needs a higher version.
# Needs JDK 21: javac, java and jar on PATH (or JAVA_HOME set).
set -uo pipefail
cd "$(dirname "$0")/.."

JAVAC=javac; JAVA=java; JAR=jar
if [ -n "${JAVA_HOME:-}" ]; then JAVAC="$JAVA_HOME/bin/javac"; JAVA="$JAVA_HOME/bin/java"; JAR="$JAVA_HOME/bin/jar"; fi
STUB=sdk/djurs-api-stub.jar
HISTORY=sdk/api-history.txt
[ -f "$STUB" ] && [ -f "$HISTORY" ] || { echo "missing $STUB or $HISTORY"; exit 2; }
API_VERSION="$(tr -d ' \r\n' < sdk/API-VERSION)"
RELEASE="$(tr -d ' \r\n' < sdk/RELEASE 2>/dev/null || true)"

BUILD=0
BASE=""
while [ $# -gt 0 ]; do
  case "$1" in
    --build) BUILD=1; shift ;;
    --base) BASE="${2:-}"; shift 2 ;;
    *) break ;;
  esac
done
if [ $# -eq 0 ]; then set -- $(ls scripts); fi

# MAJOR.MINOR.PATCH from the @ScriptManifest in the given files (empty if none)
manifest_version() { grep -h -A3 "@ScriptManifest" "$@" 2>/dev/null | grep -oE 'version *= *"[^"]*"' | head -1 | sed -E 's/.*"(.*)"/\1/'; }
# true if $1 > $2 (both MAJOR.MINOR.PATCH)
version_gt() {
  local IFS=.; local -a a=($1) b=($2); local i
  for i in 0 1 2; do
    [ "${a[$i]:-0}" -gt "${b[$i]:-0}" ] && return 0
    [ "${a[$i]:-0}" -lt "${b[$i]:-0}" ] && return 1
  done
  return 1
}

failed=0
fail() { echo "FAIL $name: $*"; [ -n "${GITHUB_ACTIONS:-}" ] && echo "::error::$name: $*"; failed=1; }
warn() { echo "WARN $name: $*"; [ -n "${GITHUB_ACTIONS:-}" ] && echo "::warning::$name: $*"; }

echo "API stub: version $API_VERSION${RELEASE:+ (DjuRSBot $RELEASE)}"
for name in "$@"; do
  name="${name%/}"; name="${name#scripts/}"
  dir="scripts/$name"
  echo "== $name"
  if ! [[ "$name" =~ ^[a-z0-9]+(-[a-z0-9]+)*$ ]]; then fail "folder name must be lowercase letters, digits and dashes"; continue; fi
  [ -d "$dir" ] || { fail "no folder $dir"; continue; }
  [ -f "$dir/README.md" ] || fail "README.md missing"
  props="$dir/script.properties"
  tested=""
  if [ -f "$props" ]; then
    prop() { grep -E "^$1=" "$props" | head -1 | cut -d= -f2- | tr -d '\r' | sed 's/^ *//;s/ *$//'; }
    [ -n "$(prop authors)" ] || fail "script.properties: authors= is empty"
    case "$(prop membership)" in f2p|members) ;; *) fail "script.properties: membership= must be f2p or members";; esac
    [ -n "$(prop xp)" ] || fail "script.properties: xp= is empty (use none if the script gives no xp)"
    tested="$(prop tested-api)"
    [[ "$tested" =~ ^[0-9]+$ ]] || fail "script.properties: tested-api= must be the API version you last ran the script on"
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
  version="$(manifest_version "${sources[@]}")"
  if ! [[ "$version" =~ ^[0-9]+\.[0-9]+\.[0-9]+$ ]]; then
    fail "@ScriptManifest version must be MAJOR.MINOR.PATCH (e.g. 1.0.0), found '${version}'"
  else
    echo "version $version"
    if [ ! -f "$dir/CHANGELOG.md" ]; then
      fail "CHANGELOG.md missing"
    else
      top="$(grep -m1 -E '^## ' "$dir/CHANGELOG.md" | sed -E 's/^## +//; s/[[:space:]]+$//')"
      [ "$top" = "$version" ] || fail "CHANGELOG.md must start with a section '## $version' (found '## $top')"
    fi
    # Against the base (pull request): changed code needs a higher version
    if [ -n "$BASE" ] && git cat-file -e "$BASE:$dir" 2>/dev/null; then
      if ! git diff --quiet "$BASE" -- "$dir" ':(exclude)'"$dir/README.md"; then
        basev="$(git grep -h -A3 "@ScriptManifest" "$BASE" -- "$dir/src" 2>/dev/null | grep -oE 'version *= *"[^"]*"' | head -1 | sed -E 's/.*"(.*)"/\1/')"
        if [ -n "$basev" ] && ! version_gt "$version" "$basev"; then
          fail "the script changed but its version did not go up (base $basev, now $version): raise it and add a CHANGELOG.md section"
        else
          echo "version ${basev:-new} -> $version"
        fi
      fi
    fi
  fi
  if find "$dir" \( -name '*.jar' -o -name '*.class' -o -name '*.dll' -o -name '*.exe' -o -name '*.so' -o -name '*.dylib' \) | grep -q .; then
    fail "binary files (jar/class/dll/exe/so/dylib) are not accepted; send source code only"
  fi
  out="$(mktemp -d)"
  if ! "$JAVAC" --release 21 -encoding UTF-8 -proc:none -Xlint:-options -cp "$STUB" -d "$out" "${sources[@]}"; then
    fail "does not compile against $STUB (API $API_VERSION)"
    rm -rf "$out"; continue
  fi
  while IFS= read -r c; do
    case "$c" in "$out/$pkg/"*) ;; *) fail "class ${c#$out/} is outside package ${pkg//\//.}";; esac
  done < <(find "$out" -name '*.class')
  if [ -d "$dir/resources" ]; then cp -r "$dir/resources/." "$out/"; fi
  if ! "$JAVA" tools/ScriptScan.java "$out"; then fail "bytecode scan refused it (see DENY lines above)"; fi
  minapi="$("$JAVA" tools/ScriptScan.java --min-api "$STUB" "$HISTORY" "$out" | grep '^min-api' | head -1)"
  need="$(echo "$minapi" | awk '{print $2}')"
  echo "needs API $need or newer${minapi#min-api $need}"
  if [ "$tested" = "0" ]; then
    warn "tested-api=0: not run in a client yet"
  elif [[ "$tested" =~ ^[0-9]+$ ]]; then
    if [ "$tested" -gt "$API_VERSION" ]; then
      warn "tested-api=$tested is newer than the released API $API_VERSION"
    elif [ "$tested" -lt "$API_VERSION" ]; then
      warn "last tested on API $tested; the newest release has API $API_VERSION: run it in the client again and raise tested-api"
    fi
    if [ -n "$need" ] && [ "$tested" -lt "$need" ]; then
      fail "uses API $need but tested-api=$tested: you cannot have run it on that API"
    fi
  fi
  if [ $BUILD -eq 1 ] && [ $failed -eq 0 ]; then
    mkdir -p out
    mf="$(mktemp)"
    printf 'Djurs-Min-Api: %s\nDjurs-Community: %s\nDjurs-Community-Version: %s\n' "${need:-0}" "$name" "$version" > "$mf"
    rm -f "out/community-$name.jar"
    if "$JAR" --create --file "out/community-$name.jar" --manifest "$mf" -C "$out" .; then
      echo "built out/community-$name.jar"
    else
      fail "could not build the jar"
    fi
    rm -f "$mf"
  fi
  rm -rf "$out"
done

if [ $failed -ne 0 ]; then echo "checks failed"; exit 1; fi
echo "all checks passed"
