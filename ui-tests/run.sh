#!/usr/bin/env bash
# side: app
# Browser tests of the cyrodracs demo (playground model v5 4.1-4.3, D9): build
# if needed, start the demo backend and its web build on a database built
# fresh from the dump db/demo.sql plus the test configuration, run the tests,
# stop everything, print a short summary. A copy of photracs_tests_ui/run.sh
# with the demo's ports (8191/8292), database and repos. The framework gate
# (cyrodracs/tools/gate.sh full) runs it. Spec: cyrodracs_docs/docs/specs/testing.md.
# Since impl-speed GS3 it can also build only (--build-only) and test only
# (--no-build) on other ports (--ports) with its own reports folder; two such
# runs share nothing but the read-only builds in .cache/ and the compiled
# tests (each has its own database, ports, reports, artifacts folder). The
# shards of photracs_tests_ui/run.sh (--shard, --plan-shards) are not copied:
# the demo suite is short.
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

DEFAULT_BACKEND_PORT=8191
DEFAULT_WEB_PORT=8292
BACKEND_PORT=$DEFAULT_BACKEND_PORT
WEB_PORT=$DEFAULT_WEB_PORT

CACHE="$HERE/.cache"
DUMP="$APP_PROJECT/db/demo.sql"
TEST_CONFIG="$APP_PROJECT/src/test/resources/test-config.sql"
RUN_ID="$(date +%Y-%m-%dT%H-%M-%S)"
KEEP_RUNS="${UI_ARTIFACTS_KEEP:-3}"   # artifacts of the last N runs (G5 = A)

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
  --build-only        build what changed (backend jar, the web app for the
                      given ports, testkit install, test classes) and exit
  --no-build          build nothing: test with .cache/ and the compiled tests
                      as they are (refuses if something is missing; warns if
                      a build is older than the code). Two --no-build runs on
                      different ports may run at the same time
  --ports <backend> <web>
                      other ports (default 8191 8292); the web app is built
                      for its backend port into .cache/web-<backend> (own key)
  --reports-dir <dir> surefire reports folder (default target/surefire-reports)
  --run-id <id>       name of the artifacts folder (default: the start time,
                      yyyy-mm-ddThh-mm-ss); other ports add -p<backend>,
                      --build-only -build
  --help              this text
  UI_ARTIFACTS_KEEP=<n>   (environment) artifacts of the last n runs are kept
                      (default 3; folders of one run id count as one run; 0 keeps all)
  -- <filter>         run only matching tests, e.g. -- AppLoadsTest

Output: one header line (dump, commits), PASS/FAIL counts, and for each
failed test its first message line and its artifacts folder:
screenshot.png and trace.zip (open with `npx playwright show-trace <file>`).
Logs of every run: ui-tests/artifacts/<run>/ (backend.log, web.log, maven.log);
older runs are deleted, the last 3 are kept.

Exit codes: 0 all passed, 1 a test failed, 2 the run itself failed.
Ports: backend 8191, web app 8292 (dev app 8091/8384, photracs 8181/8282).
EOF
}

REBUILD=0; KEEP=0; HEADED=0; FILTER=""; BUILD_ONLY=0; NO_BUILD=0
REPORTS=""; PORTS_GIVEN=0
need() { [ $# -ge 2 ] && [ -n "$2" ] || { echo "option $1 needs a value (see --help)"; exit 2; }; }
while [ $# -gt 0 ]; do
  case "$1" in
    --rebuild) REBUILD=1 ;;
    --keep-running) KEEP=1 ;;
    --headed) HEADED=1 ;;
    --build-only) BUILD_ONLY=1 ;;
    --no-build) NO_BUILD=1 ;;
    --ports) need "$1" "${2:-}"; need "$1" "${3:-}"; BACKEND_PORT="$2"; WEB_PORT="$3"; PORTS_GIVEN=1; shift 2 ;;
    --reports-dir) need "$1" "${2:-}"; REPORTS="$2"; shift ;;
    --run-id) need "$1" "${2:-}"; RUN_ID="$2"; shift ;;
    --help|-h) usage; exit 0 ;;
    --) shift; FILTER="${1:-}"; break ;;
    *) echo "unknown option: $1 (see --help)"; exit 2 ;;
  esac
  shift
done

for p in "$BACKEND_PORT" "$WEB_PORT"; do
  [[ "$p" =~ ^[0-9]+$ ]] || { echo "--ports: '$p' is not a port number"; exit 2; }
done
[ "$BACKEND_PORT" != "$WEB_PORT" ] || { echo "--ports: backend and web app need two ports"; exit 2; }
[ $BUILD_ONLY = 1 ] && [ $NO_BUILD = 1 ] && { echo "--build-only and --no-build exclude each other"; exit 2; }
[ $NO_BUILD = 1 ] && [ $REBUILD = 1 ] && { echo "--rebuild and --no-build exclude each other"; exit 2; }
[[ "$RUN_ID" =~ ^[A-Za-z0-9._-]+$ ]] || { echo "--run-id: only letters, digits, . _ -"; exit 2; }

BACKEND_URL="http://localhost:$BACKEND_PORT"
APP_URL="http://localhost:$WEB_PORT"
DART_DEFINES=(--dart-define=E2E=true "--dart-define=BACKEND_URL=$BACKEND_URL")
# the web build of the default backend port stays in .cache/web (as before);
# every other backend port has its own build and key (the define differs)
if [ "$BACKEND_PORT" = "$DEFAULT_BACKEND_PORT" ]; then WEB_NAME=web; else WEB_NAME="web-$BACKEND_PORT"; fi
WEB_DIR="$CACHE/$WEB_NAME"
[ -n "$REPORTS" ] || REPORTS="$HERE/target/surefire-reports"
[[ "$REPORTS" = /* ]] || REPORTS="$PWD/$REPORTS"

# --- the run's artifacts folder; older runs are deleted (G5 = A) ----------------
# (other ports add -p<backend port>, a build -build; mkdir claims the name,
# so two runs never share a folder)
RUN_NAME="$RUN_ID"
[ "$BACKEND_PORT" != "$DEFAULT_BACKEND_PORT" ] && RUN_NAME="$RUN_NAME-p$BACKEND_PORT"
[ $BUILD_ONLY = 1 ] && RUN_NAME="$RUN_NAME-build"
mkdir -p "$HERE/artifacts" "$CACHE" || { echo "RUN FAILED: cannot create artifacts/ or .cache/"; exit 2; }
base="$RUN_NAME"; i=1
until mkdir "$HERE/artifacts/$RUN_NAME" 2>/dev/null; do
  i=$((i + 1)); RUN_NAME="$base-$i"
  [ $i -gt 50 ] && { echo "RUN FAILED: cannot create artifacts/$base"; exit 2; }
done
RUN_DIR="$HERE/artifacts/$RUN_NAME"
echo $$ > "$RUN_DIR/.running"
# Runs are grouped by the time stamp the folder name starts with (a run id
# and its -build folder are one run); the newest KEEP_RUNS groups stay, so
# do folders of a run still going (.running).
prune_artifacts() {
  [ "$KEEP_RUNS" -gt 0 ] 2>/dev/null || return 0
  local groups g d pid n=0
  groups="$(ls -1 "$HERE/artifacts" 2>/dev/null | grep -oE '^[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}-[0-9]{2}-[0-9]{2}' | sort -ru)"
  for g in $groups; do
    n=$((n + 1)); [ $n -le "$KEEP_RUNS" ] && continue
    for d in "$HERE/artifacts/$g"*; do
      [ -d "$d" ] || continue
      pid="$(cat "$d/.running" 2>/dev/null)"
      [ -n "$pid" ] && kill -0 "$pid" 2>/dev/null && continue
      rm -rf -- "$d"
    done
  done
}
prune_artifacts

fail() { echo "RUN FAILED: $*"; echo "     logs: $RUN_DIR/"; exit 2; }

short_head() { git -C "$1" rev-parse --short HEAD 2>/dev/null || echo "?"; }
dirty_mark() { [ -n "$(git -C "$1" status --porcelain 2>/dev/null)" ] && echo "+changes" || true; }

[ -f "$DUMP" ] || fail "no dump $DUMP"
[ -f "$TEST_CONFIG" ] || fail "no $TEST_CONFIG"
[ -n "$FLUTTER" ] || [ $NO_BUILD = 1 ] || fail "flutter not found (set FLUTTER=/path/to/flutter)"

# --- ports ----------------------------------------------------------------
port_busy() { (echo > "/dev/tcp/127.0.0.1/$1") 2>/dev/null; }
if [ $BUILD_ONLY = 0 ]; then
  for p in $BACKEND_PORT $WEB_PORT; do
    port_busy "$p" && fail "port $p is in use (an earlier --keep-running run, or a run on the same ports?)"
  done
fi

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
# The key also holds the hash of the installed framework jar (BF1a = A,
# ../../cyrodracs/tools/app-jar.sh), taken after ensure-framework.sh; the
# build goes through app-jar.sh package, which deletes an old target jar
# holding another framework jar (package without clean kept it) and checks
# the new jar holds the installed one.
for r in "$FRAMEWORK" "$APP_PROJECT"; do
  [ -d "$r/.git" ] || fail "repo $r not found"
done
BACKEND_JAR="$CACHE/backend.jar"
APP_JAR="$FRAMEWORK/tools/app-jar.sh"
backend_key() { echo "$(code_key "$FRAMEWORK" "" .) $(code_key "$APP_PROJECT" "" . ':!ui-tests') fw-jar $("$APP_JAR" hash "$APP_PROJECT")" | sha256sum | cut -c1-16; }

# Web app: cyrodracs_demo_frontend on the library cyrodracs_frontend through
# the app's ignored pubspec_overrides.yaml. One key over app, library, the
# override's content (ignored, so code_key misses it) and the defines;
# tools/prepare-build.sh writes the override if missing and copies the
# library HEAD's lock before pub get; afterwards prepare-build.sh --restore
# puts back the app's committed lock, so git status stays clean (as dev-app.sh).
[ -d "$FRONTEND_APP/.git" ] || fail "repo $FRONTEND_APP not found"
web_key() {
  echo "$(code_key "$FRONTEND_APP" "" .) $(code_key "$FRONTEND_LIB" "" .)" \
    "$(cat "$FRONTEND_APP/pubspec_overrides.yaml" 2>/dev/null || echo no-override)" \
    "${DART_DEFINES[*]}" | sha256sum | cut -c1-16
}
if [ $NO_BUILD = 1 ]; then
  # --no-build: everything must be there; a stale build is only a warning
  [ -f "$BACKEND_JAR" ] || fail "--no-build: no .cache/backend.jar (ui-tests/run.sh --build-only first)"
  [ -f "$WEB_DIR/index.html" ] || fail "--no-build: no .cache/$WEB_NAME (ui-tests/run.sh --build-only$([ $PORTS_GIVEN = 1 ] && echo " --ports $BACKEND_PORT $WEB_PORT") first)"
  [ -f "$HERE/.mvn/maven.config" ] || fail "--no-build: no private switch .mvn/maven.config (ui-tests/run.sh --build-only first)"
  [ -d "$HERE/target/test-classes" ] || fail "--no-build: no compiled tests target/test-classes (ui-tests/run.sh --build-only first)"
  [ "$(cat "$CACHE/backend.key" 2>/dev/null)" = "$(backend_key)" ] \
    || echo "note: --no-build: .cache/backend.jar is older than the code of cyrodracs/cyrodracs_demo"
  [ "$(cat "$CACHE/$WEB_NAME.key" 2>/dev/null)" = "$(web_key)" ] \
    || echo "note: --no-build: .cache/$WEB_NAME is older than the code of the web app or library"
else
  # the framework first: the key holds the installed framework jar's hash
  "$APP_PROJECT/tools/ensure-framework.sh" $([ $REBUILD = 1 ] && echo --force) > "$RUN_DIR/framework-install.log" 2>&1 \
    || fail "framework install (see framework-install.log)"
  key="$(backend_key)"
  if [ $REBUILD = 1 ] || [ ! -f "$BACKEND_JAR" ] || [ "$(cat "$CACHE/backend.key" 2>/dev/null)" != "$key" ]; then
    echo "building backend ..."
    "$APP_JAR" package "$APP_PROJECT" cyrodracs-demo > "$RUN_DIR/backend-build.log" 2>&1 \
      || fail "backend build (see backend-build.log)"
    jar="$(ls "$APP_PROJECT"/target/cyrodracs-demo-*.jar 2>/dev/null | grep -v plain | head -1)"
    [ -n "$jar" ] || fail "backend build produced no jar"
    cp "$jar" "$BACKEND_JAR.tmp.$$" && mv "$BACKEND_JAR.tmp.$$" "$BACKEND_JAR" && echo "$key" > "$CACHE/backend.key"
  fi

  key="$(web_key)"
  if [ $REBUILD = 1 ] || [ ! -f "$WEB_DIR/index.html" ] || [ "$(cat "$CACHE/$WEB_NAME.key" 2>/dev/null)" != "$key" ]; then
    echo "building web app ($WEB_NAME, backend $BACKEND_URL) ..."
    { FLUTTER="$FLUTTER" "$FRONTEND_APP/tools/prepare-build.sh" \
        && (cd "$FRONTEND_APP" && "$FLUTTER" build web --release "${DART_DEFINES[@]}" --output "$WEB_DIR"); } \
      > "$RUN_DIR/web-build.log" 2>&1
    wrc=$?
    "$FRONTEND_APP/tools/prepare-build.sh" --restore >> "$RUN_DIR/web-build.log" 2>&1 \
      || fail "could not restore cyrodracs_demo_frontend/pubspec.lock (see web-build.log)"
    [ $wrc = 0 ] || fail "web build (see web-build.log)"
    web_key > "$CACHE/$WEB_NAME.key"
  fi

  # The tests use the framework's UI testkit (cyrodracs-testkit):
  # ensure-framework.sh installs it with the framework when the framework
  # changed and writes this folder's private switch .mvn/maven.config (the
  # local install instead of the release in pom.xml).
  "$APP_PROJECT/tools/ensure-framework.sh" > "$RUN_DIR/testkit-install.log" 2>&1 \
    && [ -f "$HERE/.mvn/maven.config" ] \
    || fail "framework/testkit install or the private switch failed (see testkit-install.log)"
  # the tests are compiled once here; the test run itself (surefire:test)
  # compiles nothing, so several runs can share target/test-classes
  (cd "$HERE" && PLAYWRIGHT_SKIP_BROWSER_DOWNLOAD=1 mvn -B -q test-compile) > "$RUN_DIR/compile.log" 2>&1 \
    || fail "test-compile of the tests failed (see compile.log)"
fi

if [ $BUILD_ONLY = 1 ]; then
  echo "built: backend .cache/backend.jar, web app .cache/$WEB_NAME (backend $BACKEND_URL), test classes (logs: ui-tests/artifacts/$RUN_NAME/)"
  rm -f "$RUN_DIR/.running"
  exit 0
fi

# --- fresh DB from the dump + test configuration + start --------------------
TMP="$(mktemp -d "${TMPDIR:-/tmp}/demo-ui.XXXXXX")"
BACKEND_PID=""; WEB_PID=""
cleanup() {
  rm -f "$RUN_DIR/.running"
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
# surefire:test only (the tests were compiled above or by --build-only); its
# reports and its temporary files go to folders of this run
mkdir -p "$REPORTS" || fail "cannot create the reports folder $REPORTS"
rm -f "$REPORTS"/TEST-*.xml "$REPORTS"/*.txt "$REPORTS"/*.dump "$REPORTS"/*.dumpstream
START=$(date +%s)
MVN_ARGS=(-B surefire:test "-Dapp.url=$APP_URL" "-Dbackend.url=$BACKEND_URL" "-Dartifacts.dir=$RUN_DIR"
          "-Dui.reports.dir=$REPORTS" "-DtempDir=surefire-$BACKEND_PORT")
[ $HEADED = 1 ] && MVN_ARGS+=(-Dui.headed=true -Dui.slowmo=500)
[ -n "$FILTER" ] && MVN_ARGS+=("-Dtest=$FILTER" -Dsurefire.failIfNoSpecifiedTests=false)
(cd "$HERE" && PLAYWRIGHT_SKIP_BROWSER_DOWNLOAD=1 mvn "${MVN_ARGS[@]}") > "$RUN_DIR/maven.log" 2>&1
MVN_RC=$?
SECS=$(( $(date +%s) - START ))

# --- summary from the surefire reports -------------------------------------
echo "UI tests (demo)  dump $(sha256sum "$DUMP" | cut -c1-12)  framework $(short_head "$FRAMEWORK")$(dirty_mark "$FRAMEWORK")  demo $(short_head "$APP_PROJECT")$(dirty_mark "$APP_PROJECT")  web app $(short_head "$FRONTEND_APP")$(dirty_mark "$FRONTEND_APP")  library $(short_head "$FRONTEND_LIB")$(dirty_mark "$FRONTEND_LIB")"
echo "artifacts: $RUN_DIR/  reports: $REPORTS/"
python3 - "$REPORTS" "$RUN_DIR" "$SECS" <<'PY'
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
