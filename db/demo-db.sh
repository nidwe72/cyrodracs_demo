#!/usr/bin/env bash
# side: app
# The demo's database comes from a dump in git (playground model v5, section 5;
# decisions DB = C, QD = A): db/demo.sql is the `sqlite3 .dump` of a complete
# demo database (schema, configuration, seed, migration ledger) with a header
# comment that names the sqlite3 version and the seed facts. The demo has no
# A migration scripts.
#
#   db/demo-db.sh build <db>   build <db> from the dump (replaces <db>), then
#                              apply the framework V scripts newer than the dump
#   db/demo-db.sh dump <db>    write the dump back from <db> (keeps the header);
#                              refuses test rows (id >= 100000)
#   db/demo-db.sh add-column [--keep|--drop]
#                              new entities or attributes into the dump (model
#                              v5 5.5, decision QD = A): builds a temporary DB
#                              from the dump, starts the demo backend on it once
#                              with ddl-auto=update (Hibernate adds the new
#                              tables and columns, the seeder their
#                              configuration types), adds the unique indexes of
#                              @UniqueConstraint that Hibernate's update does not
#                              create in SQLite, dumps it to db/demo.sql.new and
#                              shows the diff. Keep it (replaces db/demo.sql) or
#                              drop it: --keep / --drop, else asked on a
#                              terminal, else db/demo.sql.new stays for a look.
#                              Never renames or removes a column. Runs
#                              tools/ensure-framework.sh (the private switch) and
#                              builds the demo jar (../cyrodracs/tools/app-jar.sh package).
#
# build, step by step (model v5 5.2):
#   1. sqlite3 <new db> < demo.sql (into a temporary file, moved into place
#      only when every step worked)
#   2. ../cyrodracs/tools/apply-migrations.sh <db> without an app folder, with
#      BACKUPS=<temporary folder> (no backup files in cyrodracs_db/backups: the
#      dump is the backup). The runner comes from the framework's working tree,
#      so the script warns when the demo's private switch is off and
#      ../cyrodracs/pom.xml carries another version than the one pom.xml names.
#   3. Workaround of the .py predecessor rule (model v5 5.4, a framework bug
#      fixed after the playground): a framework V<n> .py script needs number
#      n-1 in the ledger, of any letter, and stops with "V<n>: needs <n-1>" when
#      n-1 is an application number the demo does not have. Then this script
#      inserts a temporary ledger row A<n-1>, runs V<n> directly (it writes its
#      own ledger row), deletes the temporary row and runs the runner again.
#      The temporary row never stays (the runner refuses rows without a file).
#
# sqlite3 is pinned (REAL and multi-line string formats of .dump changed
# between releases): dump refuses another version (override:
# DEMO_DB_ANY_SQLITE=1), build only warns.
# Environment: CYRODRACS_WORKSPACE (else the workspace is found by walking up
# to the folder that holds cyrodracs_db/).
# Exit: 0 ok (add-column: kept, dropped or left for a look), 1 usage or a
# refused dump, 2 a step failed.
set -uo pipefail

SQLITE_PIN="3.41.2"
TEST_ROW_ID=100000

HERE="$(CDPATH= cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
APP="$(dirname "$HERE")"           # cyrodracs_demo
DUMP="$HERE/demo.sql"

die() { echo "demo-db: $1" >&2; exit "${2:-2}"; }

# temporary folders and processes, removed / stopped on exit
TMP_FOLDERS=()
BACKEND_PID=""
cleanup() {
  [ -n "$BACKEND_PID" ] && kill "$BACKEND_PID" 2>/dev/null && wait "$BACKEND_PID" 2>/dev/null
  local d; for d in "${TMP_FOLDERS[@]}"; do rm -rf "$d"; done
}
trap cleanup EXIT
new_tmp() {   # sets NEW_TMP to a new temporary folder that is removed on exit (no subshell)
  NEW_TMP="$(mktemp -d "${TMPDIR:-/tmp}/demo-db.XXXXXX")" || die "no temporary folder"
  TMP_FOLDERS+=("$NEW_TMP")
}

usage() {
  sed -n '2,/^set -uo/p' "${BASH_SOURCE[0]}" | grep '^#' | sed 's/^# \{0,1\}//' >&2
  exit 1
}

# --- workspace (dev/howtos.md, "Find the workspace from a script or test") --
find_workspace() {
  if [ -n "${CYRODRACS_WORKSPACE:-}" ]; then
    (CDPATH= cd -- "$CYRODRACS_WORKSPACE" && pwd) && return
    echo "demo-db: CYRODRACS_WORKSPACE=$CYRODRACS_WORKSPACE is not a folder" >&2; return 1
  fi
  local d; d="$HERE"
  while [ "$d" != / ]; do
    [ -d "$d/cyrodracs_db" ] && { echo "$d"; return 0; }
    d="$(dirname "$d")"
  done
  echo "demo-db: workspace not found (no cyrodracs_db/ above this script; set CYRODRACS_WORKSPACE)" >&2; return 1
}

sqlite_version() { sqlite3 --version | cut -d' ' -f1; }

check_sqlite() {   # $1 = warn | refuse
  command -v sqlite3 > /dev/null || die "sqlite3 not found"
  local v; v="$(sqlite_version)"
  [ "$v" = "$SQLITE_PIN" ] && return 0
  if [ "$1" = refuse ] && [ -z "${DEMO_DB_ANY_SQLITE:-}" ]; then
    die "sqlite3 $v, the dump is pinned to $SQLITE_PIN (its .dump format); set DEMO_DB_ANY_SQLITE=1 to dump anyway" 1
  fi
  echo "demo-db: note: sqlite3 $v, the dump was made with $SQLITE_PIN" >&2
}

# the framework version the demo names (pom.xml, without the leading v)
named_version() {
  python3 - "$APP/pom.xml" <<'PY'
import sys, xml.etree.ElementTree as ET
ns = {"m": "http://maven.apache.org/POM/4.0.0"}
v = ET.parse(sys.argv[1]).getroot().find("m:properties/m:cyrodracs.version", ns)
print(v.text.strip().lstrip("v") if v is not None and v.text else "")
PY
}

# the version of the framework's working tree (../cyrodracs/pom.xml)
framework_version() {
  python3 - "$1/pom.xml" <<'PY'
import sys, xml.etree.ElementTree as ET
ns = {"m": "http://maven.apache.org/POM/4.0.0"}
v = ET.parse(sys.argv[1]).getroot().find("m:version", ns)
print(v.text.strip() if v is not None and v.text else "")
PY
}

# The runner comes from the framework's working tree: it should be the
# framework the demo runs on (the switch on, or the version the demo names).
check_runner_version() {
  local fw="$1" switch="$APP/.mvn/maven.config"
  if grep -q -- '-Dcyrodracs.groupId=sciens' "$switch" 2>/dev/null; then
    return 0
  fi
  local named have
  named="$(named_version)"; have="$(framework_version "$fw")"
  if [ "$named" != "$have" ]; then
    echo "demo-db: warning: the private switch is off and the demo names framework $named," \
         "but the migration runner comes from ../cyrodracs at $have" >&2
  fi
}

# runner output on the .py predecessor stop: "V0067: needs 0066"
PRED_STOP='^V([0-9]{4}): needs ([0-9]{4})$'

build() {
  local target="$1" ws fw runner tmpdb out code pass=0
  [ -f "$DUMP" ] || die "dump $DUMP not found"
  check_sqlite warn
  ws="$(find_workspace)" || exit 2
  fw="$ws/cyrodracs"
  runner="$fw/tools/apply-migrations.sh"
  [ -x "$runner" ] || die "framework runner $runner not found"
  check_runner_version "$fw"
  mkdir -p "$(dirname -- "$target")" || die "cannot create the folder of $target"
  local tmpdir; new_tmp; tmpdir="$NEW_TMP"
  tmpdb="$tmpdir/$(basename -- "$target")"
  sqlite3 -bail "$tmpdb" < "$DUMP" || die "reading the dump failed"
  while :; do
    out="$(BACKUPS="$tmpdir/backups" "$runner" "$tmpdb" 2>&1)"; code=$?
    printf '%s\n' "$out" | grep -v '^backup ' | sed 's/^/  /'
    [ "$code" -eq 0 ] && break
    local stop; stop="$(printf '%s\n' "$out" | grep -E "$PRED_STOP" | head -1)"
    [ -n "$stop" ] || die "the migration runner failed (exit $code)"
    pass=$((pass + 1)); [ "$pass" -le 20 ] || die "the .py workaround loops"
    local n prev script
    n="$(printf '%s' "$stop" | sed -E "s/$PRED_STOP/\1/")"
    prev="$(printf '%s' "$stop" | sed -E "s/$PRED_STOP/\2/")"
    script="$(ls "$fw"/framework/src/main/resources/db/migrations/V"$n"__*.py 2>/dev/null | head -1)"
    [ -n "$script" ] || die "V$n stopped with 'needs $prev', but no V$n .py script was found"
    echo "  workaround (.py predecessor rule): temporary ledger row A$prev, run $(basename "$script") directly"
    sqlite3 -bail "$tmpdb" "INSERT INTO db_migration(version, name, sha256, applied_at)
        VALUES ('A$prev', 'demo_db_temporary_predecessor', '-', datetime('now'));" \
      || die "cannot insert the temporary ledger row A$prev"
    PYTHONDONTWRITEBYTECODE=1 python3 "$script" "$tmpdb"; code=$?
    sqlite3 -bail "$tmpdb" "DELETE FROM db_migration WHERE version = 'A$prev';" \
      || die "cannot delete the temporary ledger row A$prev from $tmpdb"
    [ "$code" -eq 0 ] || die "$(basename "$script") failed"
  done
  mv -f "$tmpdb" "$target" || die "cannot move the new database to $target"
  echo "demo-db: built $target from $(basename "$DUMP")"
}

dump() {   # $1 = database, $2 = output file (default: the dump itself)
  local source="$1" out="${2:-$DUMP}" tables t n header body
  [ -f "$source" ] || die "database $source not found" 1
  check_sqlite refuse
  # test rows (the test configuration uses ids >= 100000) never go into the dump
  tables="$(sqlite3 "$source" "SELECT name FROM sqlite_master WHERE type = 'table' AND name NOT LIKE 'sqlite_%'")"
  for t in $tables; do
    sqlite3 "$source" "SELECT 1 FROM pragma_table_info('$t') WHERE name = 'id'" | grep -q 1 || continue
    n="$(sqlite3 "$source" "SELECT COUNT(*) FROM \"$t\" WHERE id >= $TEST_ROW_ID")"
    [ "$n" = 0 ] || die "$t holds $n test rows (id >= $TEST_ROW_ID): never dump a test database" 1
  done
  # the header: the leading comment lines of the old dump, with the sqlite3 line renewed
  header="$( [ -f "$DUMP" ] && sed -n '/^--/!q;p' "$DUMP" | grep -v '^-- sqlite3: ' )"
  body="$(sqlite3 "$source" .dump)" || die "sqlite3 .dump failed"
  {
    printf '%s\n' "-- sqlite3: $(sqlite_version) (dump made with this version; db/demo-db.sh pins it)"
    [ -n "$header" ] && printf '%s\n' "$header"
    printf '%s\n' "$body"
  } > "$out.tmp" && mv -f "$out.tmp" "$out" || die "cannot write $out"
  echo "demo-db: wrote $out from $source"
}

# The unique constraints of the entities (@UniqueConstraint in src/main/java)
# that the database lacks, as CREATE UNIQUE INDEX statements: Hibernate's
# ddl-auto=update creates them neither for new tables nor for new columns in
# SQLite (phase D1a). The index name is the constraint's name, so every
# constraint needs one (and explicit column names, model v5 1.3).
missing_unique_indexes() {   # $1 = database
  python3 - "$APP/src/main/java" "$1" <<'PY'
import re, sqlite3, sys
from pathlib import Path
src, db = Path(sys.argv[1]), sys.argv[2]
con = sqlite3.connect(db)
have = {r[0] for r in con.execute("SELECT name FROM sqlite_master WHERE type = 'index'")}
tables = {r[0].lower() for r in con.execute("SELECT name FROM sqlite_master WHERE type = 'table'")}
uc = re.compile(r'@UniqueConstraint\s*\(([^)]*)\)', re.S)
bad = 0
for f in sorted(src.rglob("*.java")):
    text = f.read_text(encoding="utf-8")
    if "@UniqueConstraint" not in text:
        continue
    t = re.search(r'@Table\s*\(\s*name\s*=\s*"([^"]+)"', text)
    for m in uc.finditer(text):
        name = re.search(r'name\s*=\s*"([^"]+)"', m.group(1))
        c = re.search(r'columnNames\s*=\s*\{([^}]*)\}', m.group(1)) or re.search(r'columnNames\s*=\s*("[^"]+")', m.group(1))
        cols = re.findall(r'"([^"]+)"', c.group(1)) if c else []
        if not t or not name or not cols:
            print(f"demo-db: {f.name}: a @UniqueConstraint without table name, name or columnNames", file=sys.stderr)
            bad = 1
            continue
        table = t.group(1).lower()
        if table not in tables:
            print(f"demo-db: {f.name}: table {table} not in the database", file=sys.stderr)
            bad = 1
            continue
        if name.group(1) not in have:
            print(f"CREATE UNIQUE INDEX {name.group(1)} ON {table} ({', '.join(cols)});")
sys.exit(bad)
PY
}

add_column() {   # $1 = keep | drop | ask
  local choice="$1" ws tmpdir tmpdb jar log ready=0 sql candidate="$DUMP.new"
  check_sqlite refuse
  ws="$(find_workspace)" || exit 2
  # the backend runs on the framework of ../cyrodracs (the private switch)
  "$APP/tools/ensure-framework.sh" || die "framework install failed"
  echo "demo-db: building the demo jar (./mvnw package -DskipTests) ..."
  # app-jar.sh: an old target jar on another framework jar is deleted first (BF1a)
  "$ws/cyrodracs/tools/app-jar.sh" package "$APP" cyrodracs-demo || die "the demo build failed"
  jar="$(ls "$APP"/target/cyrodracs-demo-*.jar 2>/dev/null | grep -v plain | head -1)"
  [ -n "$jar" ] || die "the build produced no jar"
  new_tmp; tmpdir="$NEW_TMP"; tmpdb="$tmpdir/demo.db"; log="$tmpdir/backend.log"
  build "$tmpdb"
  echo "demo-db: starting the backend once with ddl-auto=update on the temporary DB ..."
  java -jar "$jar" --server.port=0 --spring.jpa.hibernate.ddl-auto=update \
    "--app.default-db.url=jdbc:sqlite:$tmpdb" "--app.bootstrap.path=$tmpdir/bootstrap.db" \
    > "$log" 2>&1 < /dev/null &
  BACKEND_PID=$!
  for _ in $(seq 1 180); do
    grep -q 'Started DemoApplication' "$log" && { ready=1; break; }
    kill -0 "$BACKEND_PID" 2>/dev/null || break
    sleep 1
  done
  kill "$BACKEND_PID" 2>/dev/null; wait "$BACKEND_PID" 2>/dev/null; BACKEND_PID=""
  [ $ready = 1 ] || { tail -40 "$log" >&2; die "the backend did not start on the temporary DB (log above)"; }
  sql="$(missing_unique_indexes "$tmpdb")" || die "reading the @UniqueConstraint annotations failed"
  if [ -n "$sql" ]; then
    echo "demo-db: unique indexes Hibernate did not create:"; printf '%s\n' "$sql" | sed 's/^/  /'
    sqlite3 -bail "$tmpdb" "$sql" || die "creating the unique indexes failed"
  fi
  dump "$tmpdb" "$candidate"
  if cmp -s "$DUMP" "$candidate"; then
    rm -f "$candidate"; echo "demo-db: nothing changed"; return 0
  fi
  diff -u "$DUMP" "$candidate"
  if [ "$choice" = ask ]; then
    if [ -t 0 ]; then
      local answer; read -r -p "Keep this dump (replaces db/demo.sql)? [y/N] " answer
      case "$answer" in y|Y|yes) choice=keep ;; *) choice=drop ;; esac
    else
      echo "demo-db: left $candidate for a look; keep it with mv, or run again with --keep / --drop"
      return 0
    fi
  fi
  if [ "$choice" = keep ]; then
    mv -f "$candidate" "$DUMP" || die "cannot replace $DUMP"
    echo "demo-db: kept: $DUMP replaced (review it with git diff, then commit)"
  else
    rm -f "$candidate"; echo "demo-db: dropped"
  fi
}

case "${1:-}" in
  build) [ $# -eq 2 ] || usage; build "$2" ;;
  dump)  [ $# -eq 2 ] || usage; dump "$2" ;;
  add-column)
    case "$#:${2:-}" in
      1:)       add_column ask ;;
      2:--keep) add_column keep ;;
      2:--drop) add_column drop ;;
      *)        usage ;;
    esac ;;
  *) usage ;;
esac
