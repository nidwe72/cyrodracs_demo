#!/usr/bin/env bash
# side: app
# Browser tests of the cyrodracs demo (playground model v5 4.1-4.3, D9): build
# if needed, start the demo backend and its web build on a database built
# fresh from the dump db/demo.sql plus the test configuration, run the tests,
# stop everything, print a short summary. A copy of photracs_tests_ui/run.sh
# with the demo's ports (8191/8292), database and repos. The framework gate
# (cyrodracs/tools/gate.sh full) runs it. Spec: cyrodracs_docs/docs/specs/testing.md.
set -uo pipefail

HERE="$(CDPATH= cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
# --- workspace (cyrodracs_docs dev/howtos.md, "Find the workspace from a script or test")
find_workspace() {
  if [ -n "${CYRODRACS_WORKSPACE:-}" ]; then
    (CDPATH= cd -- "$CYRODRACS_WORKSPACE" && pwd) && return
    echo "run.sh: CYRODRACS_WORKSPACE=$CYRODRACS_WORKSPACE is not a folder" >&2; return 1
  fi
  local d="$HERE"
  while [ "$d" != / ]; do
    [ -d "$d/cyrodracs_db" ] && { echo "$d"; return 0; }
    d="$(dirname "$d")"
  done
  echo "run.sh: workspace not found (no cyrodracs_db/ above $HERE; set CYRODRACS_WORKSPACE)" >&2; return 1
}
WORKSPACE="$(find_workspace)" || exit 2
FRAMEWORK="$WORKSPACE/cyrodracs"                   # the framework repo (installed as jars)
APP_PROJECT="$(dirname "$HERE")"                   # cyrodracs_demo, the demo backend
FRONTEND_APP="$WORKSPACE/cyrodracs_demo_frontend"  # the demo's web app
FRONTEND_LIB="$WORKSPACE/cyrodracs_frontend"       # the framework library it builds on
FLUTTER="${FLUTTER:-$WORKSPACE/../flutter/bin/flutter}"
[ -x "$FLUTTER" ] || FLUTTER="$(command -v flutter || true)"

BACKEND_PORT=8191
WEB_PORT=8292
BACKEND_URL="http://localhost:$BACKEND_PORT"
APP_URL="http://localhost:$WEB_PORT"
DART_DEFINES=(--dart-define=E2E=true "--dart-define=BACKEND_URL=$BACKEND_URL")

CACHE="$HERE/.cache"
DUMP="$APP_PROJECT/db/demo.sql"
TEST_CONFIG="$APP_PROJECT/src/test/resources/test-config.sql"
RUN_ID="$(date +%Y-%m-%dT%H-%M-%S)"
RUN_DIR="$HERE/artifacts/$RUN_ID"

usage() {
  cat <<'EOF'
Usage: ui-tests/run.sh [options] [-- <JUnit filter>]

Runs the demo's browser tests against a database built fresh from the dump
db/demo.sql (db/demo-db.sh build) with the test configuration
src/test/resources/test-config.sql, and prints a short summary. Builds the
backend and the web app only when their code changed since the last run.

Options:
  --rebuild           build backend and web app even if unchanged
  --headed            show the browser and pause 500 ms after every step and mark clicks,
                      to watch the tests (needs a display)
  --keep-running      leave backend and web app running after the tests
                      (prints URLs and how to stop them)
  --help              this text
  -- <filter>         run only matching tests, e.g. -- AppLoadsTest

Output: one header line (dump, commits), PASS/FAIL counts, and for each
failed test its first message line and its artifacts folder:
screenshot.png and trace.zip (open with `npx playwright show-trace <file>`).
Logs of every run: ui-tests/artifacts/<run>/ (backend.log, web.log, maven.log).

Exit codes: 0 all passed, 1 a test failed, 2 the run itself failed.
Ports: backend 8191, web app 8292 (dev app 8091/8384, photracs 8181/8282).
EOF
}

REBUILD=0; KEEP=0; HEADED=0; FILTER=""
while [ $# -gt 0 ]; do
  case "$1" in
    --rebuild) REBUILD=1 ;;
    --keep-running) KEEP=1 ;;
    --headed) HEADED=1 ;;
    --help|-h) usage; exit 0 ;;
    --) shift; FILTER="${1:-}"; break ;;
    *) echo "unknown option: $1 (see --help)"; exit 2 ;;
  esac
  shift
done

fail() { echo "RUN FAILED: $*"; echo "     logs: $RUN_DIR/"; exit 2; }

short_head() { git -C "$1" rev-parse --short HEAD 2>/dev/null || echo "?"; }
dirty_mark() { [ -n "$(git -C "$1" status --porcelain 2>/dev/null)" ] && echo "+changes" || true; }

mkdir -p "$RUN_DIR" "$CACHE"
[ -f "$DUMP" ] || fail "no dump $DUMP"
[ -f "$TEST_CONFIG" ] || fail "no $TEST_CONFIG"
[ -n "$FLUTTER" ] || fail "flutter not found (set FLUTTER=/path/to/flutter)"

# --- ports ----------------------------------------------------------------
port_busy() { (echo > "/dev/tcp/127.0.0.1/$1") 2>/dev/null; }
for p in $BACKEND_PORT $WEB_PORT; do
  port_busy "$p" && fail "port $p is in use (an earlier --keep-running run?)"
done

# --- builds, only when the code changed -----------------------------------
# Key: HEAD + uncommitted diff + untracked files (of the given paths) + extra.
code_key() {
  local repo="$1" extra="$2"; shift 2
  {
    git -C "$repo" rev-parse HEAD
    git -C "$repo" diff HEAD -- "$@"
    git -C "$repo" ls-files --others --exclude-standard -z -- "$@" | (cd "$repo" && xargs -0 -r sha256sum)
    echo "$extra"
  } | sha256sum | cut -c1-16
}

# Backend: the demo jar on the installed framework jar. One key over both
# repos, so a framework-only change rebuilds too; the demo's key leaves out
# ui-tests/ (a changed test needs no new backend; HEAD is in the key anyway).
for r in "$FRAMEWORK" "$APP_PROJECT"; do
  [ -d "$r/.git" ] || fail "repo $r not found"
done
BACKEND_JAR="$CACHE/backend.jar"
key="$(echo "$(code_key "$FRAMEWORK" "" .) $(code_key "$APP_PROJECT" "" . ':!ui-tests')" | sha256sum | cut -c1-16)"
if [ $REBUILD = 1 ] || [ ! -f "$BACKEND_JAR" ] || [ "$(cat "$CACHE/backend.key" 2>/dev/null)" != "$key" ]; then
  echo "building backend ..."
  { "$APP_PROJECT/tools/ensure-framework.sh" $([ $REBUILD = 1 ] && echo --force) \
      && (cd "$APP_PROJECT" && ./mvnw -q package -DskipTests); } > "$RUN_DIR/backend-build.log" 2>&1 \
    || fail "backend build (see backend-build.log)"
  jar="$(ls "$APP_PROJECT"/target/cyrodracs-demo-*.jar 2>/dev/null | grep -v plain | head -1)"
  [ -n "$jar" ] || fail "backend build produced no jar"
  cp "$jar" "$BACKEND_JAR" && echo "$key" > "$CACHE/backend.key"
fi

# Web app: cyrodracs_demo_frontend on the library cyrodracs_frontend through
# the app's ignored pubspec_overrides.yaml. One key over app, library, the
# override's content (ignored, so code_key misses it) and the defines;
# tools/prepare-build.sh writes the override if missing and copies the
# library HEAD's lock before pub get; afterwards prepare-build.sh --restore
# puts back the app's committed lock, so git status stays clean (as dev-app.sh).
[ -d "$FRONTEND_APP/.git" ] || fail "repo $FRONTEND_APP not found"
WEB_DIR="$CACHE/web"
web_key() {
  echo "$(code_key "$FRONTEND_APP" "" .) $(code_key "$FRONTEND_LIB" "" .)" \
    "$(cat "$FRONTEND_APP/pubspec_overrides.yaml" 2>/dev/null || echo no-override)" \
    "${DART_DEFINES[*]}" | sha256sum | cut -c1-16
}
key="$(web_key)"
if [ $REBUILD = 1 ] || [ ! -f "$WEB_DIR/index.html" ] || [ "$(cat "$CACHE/web.key" 2>/dev/null)" != "$key" ]; then
  echo "building web app ..."
  { FLUTTER="$FLUTTER" "$FRONTEND_APP/tools/prepare-build.sh" \
      && (cd "$FRONTEND_APP" && "$FLUTTER" build web --release "${DART_DEFINES[@]}" --output "$WEB_DIR"); } \
    > "$RUN_DIR/web-build.log" 2>&1
  wrc=$?
  "$FRONTEND_APP/tools/prepare-build.sh" --restore >> "$RUN_DIR/web-build.log" 2>&1 \
    || fail "could not restore cyrodracs_demo_frontend/pubspec.lock (see web-build.log)"
  [ $wrc = 0 ] || fail "web build (see web-build.log)"
  web_key > "$CACHE/web.key"
fi

# --- fresh DB from the dump + test configuration + start --------------------
TMP="$(mktemp -d "${TMPDIR:-/tmp}/demo-ui.XXXXXX")"
BACKEND_PID=""; WEB_PID=""
cleanup() {
  [ $KEEP = 1 ] && return
  [ -n "$BACKEND_PID" ] && kill "$BACKEND_PID" 2>/dev/null
  [ -n "$WEB_PID" ] && kill "$WEB_PID" 2>/dev/null
  wait 2>/dev/null
  rm -rf "$TMP"
}
trap cleanup EXIT
trap 'exit 130' INT TERM

# db/demo-db.sh build: the dump, then the framework V scripts newer than it
# (model v5 5.2); the same build the Spring tests' TestDatabaseSession runs
"$APP_PROJECT/db/demo-db.sh" build "$TMP/demo.db" > "$RUN_DIR/db-build.log" 2>&1 \
  || fail "db/demo-db.sh build failed (see db-build.log)"
# test configuration (model v5 section 3): only in this database, never in the
# dump or the dev database; the row count check as in TestDatabaseSession
check="$(sqlite3 -bail -separator ' ' "$TMP/demo.db" < "$TEST_CONFIG" 2>&1)" \
  || fail "test-config.sql failed: $check"
read -r want got <<< "$(echo "$check" | sed -n 's/^test-config rows //p')"
[ -n "${want:-}" ] && [ "$want" = "${got:-}" ] \
  || fail "test-config.sql: expected ${want:-?} rows, inserted ${got:-?} (unknown type code?)"

# The bootstrap DB does not exist yet: the backend creates it pointing at
# app.default-db.url (BootstrapDataSourceConfig).
java -jar "$BACKEND_JAR" --server.port=$BACKEND_PORT \
  "--app.bootstrap.path=$TMP/bootstrap.db" \
  "--app.default-db.url=jdbc:sqlite:$TMP/demo.db" \
  > "$RUN_DIR/backend.log" 2>&1 &
BACKEND_PID=$!
python3 -m http.server $WEB_PORT --bind 127.0.0.1 --directory "$WEB_DIR" > "$RUN_DIR/web.log" 2>&1 &
WEB_PID=$!

ready=0
for _ in $(seq 1 60); do
  code="$(curl -s -o /dev/null -w '%{http_code}' -X POST -H 'Content-Type: application/json' \
          -d '{"query":"{__typename}"}' "$BACKEND_URL/graphql" || true)"
  [ "$code" = 200 ] && { ready=1; break; }
  kill -0 "$BACKEND_PID" 2>/dev/null || break
  sleep 1
done
[ $ready = 1 ] || fail "backend did not answer on $BACKEND_URL/graphql (see backend.log)"

# Catch "silently created an empty DB": the bootstrap must point at our database.
url="$(python3 -c 'import sqlite3,sys; print(sqlite3.connect(sys.argv[1]).execute("select jdbc_url from APP_CONFIG_DATABASE where active=1").fetchone()[0])' "$TMP/bootstrap.db" 2>/dev/null)"
[ "$url" = "jdbc:sqlite:$TMP/demo.db" ] || fail "backend uses DB '$url', expected the fresh build"

# --- tests ------------------------------------------------------------------
# The tests use the framework's UI testkit (cyrodracs-testkit):
# ensure-framework.sh installs it with the framework when the framework
# changed and writes this folder's private switch .mvn/maven.config (the
# local install instead of the release in pom.xml).
"$APP_PROJECT/tools/ensure-framework.sh" > "$RUN_DIR/testkit-install.log" 2>&1 \
  && [ -f "$HERE/.mvn/maven.config" ] \
  || fail "framework/testkit install or the private switch failed (see testkit-install.log)"
rm -rf "$HERE/target/surefire-reports"
START=$(date +%s)
MVN_ARGS=(-B test "-Dapp.url=$APP_URL" "-Dbackend.url=$BACKEND_URL" "-Dartifacts.dir=$RUN_DIR")
[ $HEADED = 1 ] && MVN_ARGS+=(-Dui.headed=true -Dui.slowmo=500)
[ -n "$FILTER" ] && MVN_ARGS+=("-Dtest=$FILTER" -Dsurefire.failIfNoSpecifiedTests=false)
(cd "$HERE" && PLAYWRIGHT_SKIP_BROWSER_DOWNLOAD=1 mvn "${MVN_ARGS[@]}") > "$RUN_DIR/maven.log" 2>&1
MVN_RC=$?
SECS=$(( $(date +%s) - START ))

# --- summary from the surefire reports -------------------------------------
echo "UI tests (demo)  dump $(sha256sum "$DUMP" | cut -c1-12)  framework $(short_head "$FRAMEWORK")$(dirty_mark "$FRAMEWORK")  demo $(short_head "$APP_PROJECT")$(dirty_mark "$APP_PROJECT")  web app $(short_head "$FRONTEND_APP")$(dirty_mark "$FRONTEND_APP")  library $(short_head "$FRONTEND_LIB")$(dirty_mark "$FRONTEND_LIB")"
python3 - "$HERE/target/surefire-reports" "$RUN_DIR" "$SECS" <<'PY'
import glob, os, sys, xml.etree.ElementTree as ET
reports, run_dir, secs = sys.argv[1], sys.argv[2], sys.argv[3]
passed = failed = skipped = 0
fails = []
for f in sorted(glob.glob(os.path.join(reports, "TEST-*.xml"))):
    for tc in ET.parse(f).getroot().iter("testcase"):
        cls = tc.get("classname", "").rsplit(".", 1)[-1]
        meth = (tc.get('name') or '').split('(')[0]
        name = f"{cls}.{meth}" if meth else f"{cls} (setup)"
        # an invocation of a parameterized test: "walk(View)[3]"; its
        # artifacts folder adds the display name: "Class.walk[3_contacts]"
        inv = (tc.get('name') or '').rsplit(')', 1)[-1]
        if inv.startswith("[") and meth:
            hits = glob.glob(os.path.join(run_dir, glob.escape(f"{name}{inv[:-1]}_") + "*"))
            name = os.path.basename(hits[0]) if hits else name + inv
        bad = tc.find("failure") if tc.find("failure") is not None else tc.find("error")
        if bad is not None:
            failed += 1
            lines = (bad.get("message") or bad.text or "").strip().splitlines()
            m = next((l.split("message='", 1)[1] for l in lines if "message='" in l), None)
            msg = (m if m is not None else (lines[0] if lines else ""))[:160]
            loc = next((l.strip(" -") for l in lines if l.strip().startswith("- Assert")), "")
            if loc:
                msg += "  [" + loc.replace("Assert ", "", 1)[:140] + "]"
            fails.append((name, msg))
        elif tc.find("skipped") is not None:
            skipped += 1
        else:
            passed += 1
print(f"PASS {passed}  FAIL {failed}  SKIP {skipped}   {secs} s")
for name, msg in fails:
    print(f"FAIL {name}")
    if msg: print(f"     {msg}")
    d = os.path.join(run_dir, name)
    if os.path.isdir(d): print(f"     artifacts: {os.path.relpath(d, os.path.dirname(os.path.dirname(run_dir)))}/")
sys.exit(1 if failed else (0 if passed else 3))
PY
SUM_RC=$?

if [ $KEEP = 1 ]; then
  echo "still running: app $APP_URL  backend $BACKEND_URL  (stop: kill $BACKEND_PID $WEB_PID; DB in $TMP)"
fi
case $SUM_RC in
  0) exit 0 ;;
  1) exit 1 ;;
  *) [ $MVN_RC = 0 ] && { echo "RUN FAILED: no tests ran"; exit 2; }
     fail "maven failed before tests ran (see maven.log)" ;;
esac
