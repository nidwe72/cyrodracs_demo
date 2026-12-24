#!/usr/bin/env bash
# side: app
# The demo app in one command (playground model v5 4.4; a copy of
# photracs/dev-app.sh with the demo's ports, files and parley services):
#
#   cyrodracs_demo/dev-app.sh start    (re)start backend on 8091 and web app on 8384
#   cyrodracs_demo/dev-app.sh status   what listens on 8091 / 8384, backend ready?
#   cyrodracs_demo/dev-app.sh stop     stop both
#   cyrodracs_demo/dev-app.sh reset    build cyrodracs_db/demo.db again from the dump
#   cyrodracs_demo/dev-app.sh dump     write the dump db/demo.sql back from demo.db
#
# start:
#   1. stop whatever listens on 8091 and 8384 (never photracs' 8090 / 8383)
#   2. build cyrodracs_db/demo.db from the dump when it is missing
#      (db/demo-db.sh build). No backup step: the dump is the backup.
#   3. tools/ensure-framework.sh (private switch + framework install when the
#      framework changed); build the demo jar only when the cyrodracs or the
#      cyrodracs_demo repo changed (one key over both) and run it from its own
#      copy cyrodracs_demo/.cache/dev-backend.jar (tests never touch it);
#      log: cyrodracs_demo/backend.log
#   4. wait until POST /graphql {__typename} answers
#   5. build the web app cyrodracs_demo_frontend
#      (BACKEND_URL=http://localhost:8091) into cyrodracs_demo/.cache/dev-web
#      only when the app, the library cyrodracs_frontend or the app's
#      pubspec_overrides.yaml changed (one key); before the build the app's
#      tools/prepare-build.sh writes the override if missing (only when the
#      library exists) and copies the library HEAD's pubspec.lock; after it
#      prepare-build.sh --restore puts back the app's committed lock, so git
#      status stays clean; serve it with python3 -m http.server on
#      127.0.0.1:8384; log: .cache/dev-web.log
#   6. register both with parley (services demo-backend, demo-webapp), if
#      parley is installed
# reset: stops the backend if it runs, builds demo.db again from the dump
#   (db/demo-db.sh build) and starts the backend again if it was running.
# dump: db/demo-db.sh dump demo.db (refuses test rows, id >= 100000); commit
#   db/demo.sql afterwards.
# status and stop find the processes by their port, never by class name.
# A code change needs "cyrodracs_demo/dev-app.sh start" again (no hot reload).
#
# Environment: CYRODRACS_WORKSPACE, FLUTTER, DEV_BACKEND_PORT (8091),
# DEV_WEB_PORT (8384), PARLEY (path of parley.sh; empty = do not register).
# Exit 0 = ok, 1 = failed, 2 = usage.
set -uo pipefail

# --- workspace (dev/howtos.md, "Find the workspace from a script or test") --
find_workspace() {
  if [ -n "${CYRODRACS_WORKSPACE:-}" ]; then
    (CDPATH= cd -- "$CYRODRACS_WORKSPACE" && pwd) && return
    echo "dev-app: CYRODRACS_WORKSPACE=$CYRODRACS_WORKSPACE is not a folder" >&2; return 1
  fi
  local d; d="$(CDPATH= cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
  while [ "$d" != / ]; do
    [ -d "$d/cyrodracs_db" ] && { echo "$d"; return 0; }
    d="$(dirname "$d")"
  done
  echo "dev-app: workspace not found (no cyrodracs_db/ above this script; set CYRODRACS_WORKSPACE)" >&2; return 1
}
WS="$(find_workspace)" || exit 2
FRAMEWORK="$WS/cyrodracs"
APP="$WS/cyrodracs_demo"
FRONTEND_APP="$WS/cyrodracs_demo_frontend"   # the demo's web app
FRONTEND_LIB="$WS/cyrodracs_frontend"        # the framework library it builds on
DB="$WS/cyrodracs_db/demo.db"
CACHE="$APP/.cache"
BACKEND_PORT="${DEV_BACKEND_PORT:-8091}"
WEB_PORT="${DEV_WEB_PORT:-8384}"
BACKEND_URL="http://localhost:$BACKEND_PORT"
APP_URL="http://localhost:$WEB_PORT"
DART_DEFINES=("--dart-define=BACKEND_URL=$BACKEND_URL")
JAR="$CACHE/dev-backend.jar"
WEB_DIR="$CACHE/dev-web"
BACKEND_LOG="$APP/backend.log"
WEB_LOG="$CACHE/dev-web.log"
BUILD_LOG="$CACHE/dev-build.log"
FLUTTER="${FLUTTER:-$WS/../flutter/bin/flutter}"
[ -x "$FLUTTER" ] || FLUTTER="$(command -v flutter || true)"
PARLEY="${PARLEY-$WS/../parley/parley.sh}"

usage() { sed -n '3,11p' "${BASH_SOURCE[0]}" | sed 's/^# \{0,1\}//'; }
die() { echo "dev-app: $*" >&2; exit 1; }

# pid listening on a TCP port (empty when the port is free)
port_pid() { ss -ltnpH "sport = :$1" 2>/dev/null | grep -oE 'pid=[0-9]+' | head -1 | cut -d= -f2; }
port_busy() { ss -ltnH "sport = :$1" 2>/dev/null | grep -q .; }
pid_cmd() { tr '\0' ' ' < "/proc/$1/cmdline" 2>/dev/null; }

backend_ready() {
  [ "$(curl -s -o /dev/null -w '%{http_code}' -X POST -H 'Content-Type: application/json' \
        -d '{"query":"{__typename}"}' "$BACKEND_URL/graphql" 2>/dev/null)" = 200 ]
}

parley_service() {  # start|stop name [text]
  [ -n "$PARLEY" ] && [ -x "$PARLEY" ] || return 0
  if [ "$1" = stop ]; then  # "no service <name>" when it was not registered: fine
    "$PARLEY" service list 2>/dev/null | grep -q "^$2"$'\t' || return 0
  fi
  "$PARLEY" service "$@" > /dev/null 2>&1 || echo "dev-app: note: parley.sh service $1 $2 failed" >&2
}

stop_port() {  # port label
  local port="$1" label="$2" pid
  port_busy "$port" || { echo "$label ($port): not running"; return 0; }
  pid="$(port_pid "$port")"
  [ -n "$pid" ] || die "$label: port $port is in use by a process of another user; stop it by hand"
  kill "$pid" 2>/dev/null
  for _ in $(seq 1 30); do port_busy "$port" || break; sleep 0.5; done
  if port_busy "$port"; then kill -9 "$pid" 2>/dev/null; sleep 1; fi
  port_busy "$port" && die "$label: port $port still in use (pid $pid)"
  echo "$label ($port): stopped (pid $pid)"
}

# Same key as photracs/dev-app.sh: HEAD + uncommitted diff + untracked files + extra.
code_key() {
  { git -C "$1" rev-parse HEAD
    git -C "$1" diff HEAD
    git -C "$1" ls-files --others --exclude-standard -z | (cd "$1" && xargs -0 -r sha256sum)
    echo "${2:-}"
  } | sha256sum | cut -c1-16
}

# The backend jar holds framework and demo: one key over both repos and the
# hash of the installed framework jar (BF1a = A, taken after
# ensure-framework.sh; ../cyrodracs/tools/app-jar.sh package deletes an old
# target jar holding another framework jar and checks the new one).
APP_JAR="$FRAMEWORK/tools/app-jar.sh"
backend_key() { echo "$(code_key "$FRAMEWORK") $(code_key "$APP") fw-jar $("$APP_JAR" hash "$APP")" | sha256sum | cut -c1-16; }
# The web build holds app and library (through the ignored override, whose
# content code_key misses): one key over both + the override + the defines.
web_key() {
  echo "$(code_key "$FRONTEND_APP") $(code_key "$FRONTEND_LIB")" \
    "$(cat "$FRONTEND_APP/pubspec_overrides.yaml" 2>/dev/null || echo no-override)" \
    "${DART_DEFINES[*]}" | sha256sum | cut -c1-16
}

stop_backend() { stop_port "$BACKEND_PORT" "backend"; parley_service stop demo-backend; }

do_stop() {
  stop_port "$WEB_PORT" "web app"; parley_service stop demo-webapp
  stop_backend
}

do_status() {
  local port label pid rc=0
  for port in "$BACKEND_PORT" "$WEB_PORT"; do
    label="web app"; [ "$port" = "$BACKEND_PORT" ] && label="backend"
    if port_busy "$port"; then
      pid="$(port_pid "$port")"
      echo "$label ($port): running, pid ${pid:-?}: $( [ -n "$pid" ] && pid_cmd "$pid" | cut -c1-120 )"
    else
      echo "$label ($port): not running"; rc=1
    fi
  done
  if port_busy "$BACKEND_PORT"; then
    if backend_ready; then echo "backend: answers on $BACKEND_URL/graphql"; else echo "backend: not answering (yet); see $BACKEND_LOG"; rc=1; fi
  fi
  [ -f "$DB" ] || echo "note: $DB is missing; cyrodracs_demo/dev-app.sh start builds it from the dump"
  [ "$(cat "$CACHE/dev-backend.key" 2>/dev/null)" = "$(backend_key)" ] \
    || echo "note: backend code changed since the last build; cyrodracs_demo/dev-app.sh start rebuilds"
  [ "$(cat "$CACHE/dev-web.key" 2>/dev/null)" = "$(web_key)" ] \
    || echo "note: frontend code changed since the last build; cyrodracs_demo/dev-app.sh start rebuilds"
  [ $rc = 0 ] && echo "app: $APP_URL"
  return $rc
}

build_db() {
  echo "database: building $DB from the dump ..."
  "$APP/db/demo-db.sh" build "$DB" >> "$BUILD_LOG" 2>&1 || die "building $DB failed (see $BUILD_LOG)"
  echo "database: $DB built from db/demo.sql"
}

start_backend() {
  [ -f "$JAR" ] || die "no backend jar $JAR; run cyrodracs_demo/dev-app.sh start"
  # detached: keeps running after this script ends
  setsid nohup java -jar "$JAR" "--server.port=$BACKEND_PORT" \
    > "$BACKEND_LOG" 2>&1 < /dev/null &
  local bpid=$!
  echo "backend: starting on $BACKEND_PORT (log $BACKEND_LOG) ..."
  local ready=0
  for _ in $(seq 1 120); do
    backend_ready && { ready=1; break; }
    kill -0 "$bpid" 2>/dev/null || break
    sleep 1
  done
  [ $ready = 1 ] || die "backend did not answer on $BACKEND_URL/graphql (see $BACKEND_LOG)"
  echo "backend: ready on $BACKEND_URL/graphql"
  parley_service start demo-backend "demo backend $BACKEND_PORT"
}

do_start() {
  mkdir -p "$CACHE"
  [ -d "$FRAMEWORK/.git" ] || die "framework repo $FRAMEWORK not found"
  [ -d "$FRONTEND_APP/.git" ] || die "web app repo $FRONTEND_APP not found"
  [ -n "$FLUTTER" ] || die "flutter not found (set FLUTTER)"
  do_stop

  : > "$BUILD_LOG"
  [ -f "$DB" ] || build_db

  "$APP/tools/ensure-framework.sh" || die "framework install failed"
  local key
  key="$(backend_key)"
  if [ ! -f "$JAR" ] || [ "$(cat "$CACHE/dev-backend.key" 2>/dev/null)" != "$key" ]; then
    echo "building backend ..."
    "$APP_JAR" package "$APP" cyrodracs-demo >> "$BUILD_LOG" 2>&1 \
      || die "backend build failed (see $BUILD_LOG)"
    local jar; jar="$(ls "$APP"/target/cyrodracs-demo-*.jar 2>/dev/null | grep -v plain | head -1)"
    [ -n "$jar" ] || die "backend build produced no jar"
    cp "$jar" "$JAR.tmp" && mv "$JAR.tmp" "$JAR" && echo "$key" > "$CACHE/dev-backend.key"
  else
    echo "backend: code unchanged, using $JAR"
  fi

  key="$(web_key)"
  if [ ! -f "$WEB_DIR/index.html" ] || [ "$(cat "$CACHE/dev-web.key" 2>/dev/null)" != "$key" ]; then
    echo "building web app ..."
    FLUTTER="$FLUTTER" "$FRONTEND_APP/tools/prepare-build.sh" 2>&1 | tee -a "$BUILD_LOG" | grep '^prepare-build:'
    if [ "${PIPESTATUS[0]}" != 0 ]; then
      "$FRONTEND_APP/tools/prepare-build.sh" --restore >> "$BUILD_LOG" 2>&1
      die "web app preparation failed (see $BUILD_LOG)"
    fi
    (cd "$FRONTEND_APP" && "$FLUTTER" build web --release "${DART_DEFINES[@]}" --output "$WEB_DIR") \
      >> "$BUILD_LOG" 2>&1
    local wrc=$?
    # put back the app's committed pubspec.lock before the key is taken
    "$FRONTEND_APP/tools/prepare-build.sh" --restore 2>&1 | tee -a "$BUILD_LOG" | grep '^prepare-build:'
    [ "${PIPESTATUS[0]}" = 0 ] || die "could not restore cyrodracs_demo_frontend/pubspec.lock (see $BUILD_LOG)"
    [ $wrc = 0 ] || die "web build failed (see $BUILD_LOG)"
    web_key > "$CACHE/dev-web.key"
  else
    echo "web app: code unchanged, using $WEB_DIR"
  fi

  start_backend

  setsid nohup python3 -m http.server "$WEB_PORT" --bind 127.0.0.1 --directory "$WEB_DIR" \
    > "$WEB_LOG" 2>&1 < /dev/null &
  local ok=0
  for _ in $(seq 1 20); do
    [ "$(curl -s -o /dev/null -w '%{http_code}' "$APP_URL/" 2>/dev/null)" = 200 ] && { ok=1; break; }
    sleep 0.5
  done
  [ $ok = 1 ] || die "web server did not answer on $APP_URL (see $WEB_LOG)"
  parley_service start demo-webapp "demo web app $WEB_PORT"
  echo "app: $APP_URL"
}

do_reset() {
  mkdir -p "$CACHE"; : > "$BUILD_LOG"
  local was_running=0
  port_busy "$BACKEND_PORT" && was_running=1
  [ $was_running = 1 ] && stop_backend
  build_db
  if [ $was_running = 1 ]; then start_backend; fi
}

do_dump() {
  [ -f "$DB" ] || die "$DB not found"
  "$APP/db/demo-db.sh" dump "$DB" || exit 1
  echo "dump: commit db/demo.sql (git -C cyrodracs_demo diff --stat)"
}

case "${1:-}" in
  start)  do_start ;;
  stop)   do_stop ;;
  status) do_status ;;
  reset)  do_reset ;;
  dump)   do_dump ;;
  -h|--help|help) usage ;;
  *) usage; exit 2 ;;
esac
