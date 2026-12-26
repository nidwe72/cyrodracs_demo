# cyrodracs demo

A small contact book on the [cyrodracs](https://github.com/nidwe72/cyrodracs)
framework: the framework's second application next to photracs. It shows the
framework's main ideas on a domain everybody knows (persons, organisations,
addresses, phone numbers, countries, tags, employments) and, later, runs the
framework's own tests without photracs.

Documentation: the sibling repo `cyrodracs_demo_docs` (model, data dump,
running, tests, known limits; `../cyrodracs_demo_docs/build.sh build|serve`,
port 8002).

Status: built (playground chain D1a–D10 done 2026-12-22, local; nothing
pushed yet). Phase D1a: the backend with the
seven slice entities and the first database dump (schema and migration
ledger). Phase D1b: the slice's configuration in the dump: 7 forms, 16
entity providers, 4 renderers, 19 expressions and the menu (groups Contacts
with its filter examples and Master data; the welcome and limits pages).
Phase D1c: the hand-written seed (all 249 ISO countries, 10 organisations,
30 persons, 45 addresses, 30 phone numbers, 25 employments, 6 tags) and the
texts of the welcome and limits pages. The facts the tests rely on are listed
in the header of `db/demo.sql`. Phase D1d: the web app (sibling repo
`cyrodracs_demo_frontend`, on a library tag with a committed lock)
and `dev-app.sh`, which runs the demo next to photracs. Phase D4a: the
demo on framework 0.2.0 (web app on library tag v0.2.0) with the framework's
test support; the event entities (`EventSeries`, `Event`, `Registration`)
and the contact's `birthDate` and `createdAt` (ISO text) in the dump through
`db/demo-db.sh add-column`. Phase D4b: the rest of model v5's configuration
(10 forms, 22 providers, 7 renderers, the menu group Events with its filter
examples, 20 lists) and the rest of the seed (4 event series, 8 events, 40
registrations, birth dates and creation times). Phase D8b: the demo on
framework 0.3.0 (web app on library tag v0.3.0), the release that brings
the UI testkit `cyrodracs-testkit`. Phase D9a: the demo's browser tests in
`ui-tests/` on that testkit (app loads, the walk-through), run by the
framework gate `full`. Phase D9b: the form widgets only a browser shows
(check boxes, toggle, slider, rating, date, time and date-time pickers) and
the limits page, which since then names a 19th gap: the menu shows five
levels. Phase D10: the clean-up (photracs holds no framework test any
more; open points for after the playground are listed in the framework's
spec `frameworkSeparation.md`, "Open after the playground"). Phase BR:
the demo on framework 0.4.0 (web app on library tag v0.4.0), the bug-fix
release; `FormWidgetsTest` drives the widgets through the testkit's
`Field`, the demo's own helper `Widgets` is gone. Phase WBR1 (T0):
the demo on framework 0.5.0 (web app on library tag v0.5.0), the first
release of the widget library (app forms unchanged). Phase WBR2 (T0):
the demo on framework 0.6.0 (web app on library tag v0.6.0): the
display elements in the list "Contact overview", the web app hands one
widget to the library's widget registry.

## Layout

| Path | What |
|---|---|
| `src/main/java/demo/DemoApplication.java` | boot class (`@SpringBootApplication` + `@EnableCyrodracs`) |
| `src/main/java/demo/model/` | the entities (setting `cyrodracs.app.model-package=demo.model`) |
| `src/main/resources/application.properties` | port 8091, dev DB `cyrodracs_db/demo.db`, bootstrap `cyrodracs_db/demoBootstrap.db` |
| `db/demo.sql` | the dump: the source of every demo database |
| `db/demo-db.sh` | `build <db>` from the dump, `dump <db>` back into it, `add-column` for new entities and attributes |
| `dev-app.sh` | the demo app in one command: backend on 8091, web app on 8384 (`start`, `status`, `stop`, `reset`, `dump`) |
| `tools/ensure-framework.sh` | installs the framework from `../cyrodracs` and writes the private switch |
| `src/test/java/demo/` | smoke test on a database built from the dump (the framework's `TestDatabaseSession`, `test.db.build` in `pom.xml`): switch-on check, unique indexes, dates stored as ISO text; `SliceConfigurationTests`: no configuration issues, every expression compiles, every list, form and table opens, the validity rules give their messages, `partOfNoCycle` refuses a circle, a new record of every new form saves and its dates come back as ISO text; `SeedTests`: the seed's rows per list, the delete guard on Austria, the seed read through the entities, the seed format (every converted date column ISO text), the welcome and limits texts; `TestConfigurationTests`: the test-only configuration (below) |
| `src/test/java/sciens/cyrodracs/`, `src/test/java/sciens/enablecheck/` | the framework's own Spring tests on the demo's model (moved here from photracs, playground phases D6a–D7e): the test-only boot class `CyrodracsTestApplication`; so far `AppInfoQueryTest`, `ExpressionImportsQueryTest`, `SchemaFrameworkOnlyTest`, `EnableCyrodracsAloneTest` and the framework halves of the nine split classes (`EnableCyrodracsTest`, `EntityTypeRegistryTest`, `EntityTypeNamesQueryTest`, `FrontendOperationsTest` on `cyrodracs_frontend` + `cyrodracs_demo_frontend`, `MigrationsAppliedTest`, `SchemaDriftTest` and `SeederTypesMatchSnapshotTest` against the dump, `StoredExpressionsCompileTest`, `TestDatabaseSessionTest`); photracs keeps an app-side guard of each in `photracs.guards`; since D6c the new tests of the demo: `UniqueConstraintSaveTest` (the four unique constraints, pending duplicates), `DateRoundTripTest` (form, list, filter), `NewRecordDefaultsTest` (a new record keeps the entity's defaults; closed gap 11 in BF4), `ConfigIssueCodesTest` (pins FB11); since D7a the first batch of the framework tests photracs ran on the camera model, rewritten on the demo's forms: `CompileCheckServiceTest`, `ConfigEditorBackendTest`, `ConfigSafetyNetTest`, `EntityTypeNameCheckTest`, `GuideFindingsTest`; since D7b the second batch (form values and rules): `FormValuesEndToEndTest`, `EditabilityTest`, `ValidityRuleTest`, `VisibilityEvaluationEndToEndTest`, `YearPickerTypeTest`, `EnumOptionsTest`; since D7c the third batch (grids and parent references, on the real tables of `contactForm`, `eventSeriesForm`, `eventForm`, `addressForm` and `countryForm`): `GridSurfaceResolverTest`, `GridDataEndToEndTest`, `GridRowFormTest`, `ParentReferenceTest`, `PendingChildrenSaveTest` (a new series with pending events and their pending registrations, three levels), `ReadOnlyGridTest`; since D7d the fourth batch (selects and pickers): `FilteredEntitySelectEndToEndTest` (`employmentForm`'s fixed-filter and filtered selects, the SCALAR_VALUE and LIST_VALUE filter values of `tFilterValues` / `tListValue`, pinning FB10 and gap 5), `LockedSelectEvaluationTest` (`employmentForm` with the employer locked), `SearchableSelectTest` (`tSearch`), `PickerCandidatesEndToEndTest` (column pickers of `contactForm.staff` and `contactForm.registrations`); since D7e the fifth and last batch (lists, delete guard, dotted paths): `ListFilterAndSortTest` (the lists and filter examples: every filter operator, both groups, shown-text sorting), `ListViewExpressionFilterTest` (`tExpressionProviderList`), `EnumValuesServiceTest` (the `type` column of `employments`), `DeleteGuardTest` (contacts, countries, the grids `addresses` and `phones`), `ViewNodeAllowAddTest` (the filtered lists), `PendingDotPathResolverServiceTest` (pending rows of `contactForm.staff` and of registrations) (photracs deleted its copies and keeps the photo app's data they checked in `photracs.guards.PhotoAppDataTest`) |
| `ui-tests/` | the browser tests (Playwright on the framework's testkit `cyrodracs-testkit`, own `pom.xml` and private switch `ui-tests/.mvn/maven.config`, package `demo.tests.ui`): `AppLoadsTest` (menu, title, seed, a static page), `FormWidgetsTest` (CHECKBOX, TOGGLE, SLIDER, RATING, DATE_PICKER, TIME_PICKER, DATE_TIME_PICKER changed on seed records and saved through the testkit's `Field`), `WalkThroughTest`; `ui-tests/run.sh` runs them on 8191/8292 against a database built fresh from the dump |
| `src/test/resources/test-config.sql` | the test-only configuration (forms `tFields`, `tSearch`, `tValidity`, `tLockedPrice`, `tFilterValues`, `tListValue`, menu group "Framework tests"; ids from 100000), applied to the test database only (surefire setting `test.config.sql`) |

## Framework version

`pom.xml` names a released framework from JitPack
(`com.github.nidwe72.cyrodracs:cyrodracs:v0.6.0`, for the tests also
`cyrodracs-test-support`; up to v0.1.0 the group was `com.github.nidwe72`),
so a clone of this repo alone builds:
`./mvnw package -DskipTests`. For local work in the workspace,
`tools/ensure-framework.sh` installs the framework from the sibling
`../cyrodracs` and writes the git-ignored `.mvn/maven.config` (the private
switch) that points the build at that install, and the same switch for the
browser tests, `ui-tests/.mvn/maven.config`. Never commit the switches.

## Running

    ./dev-app.sh start      # backend on 8091, web app on http://localhost:8384

`start` builds `../cyrodracs_db/demo.db` from the dump when it is missing,
installs the framework from `../cyrodracs` when it changed
(`tools/ensure-framework.sh`), builds the backend jar and the web app
(`../cyrodracs_demo_frontend` on the library's working copy
`../cyrodracs_frontend`) only when their code changed, and serves both. It
runs next to photracs' dev app (8090 / 8383) and never touches those ports.
`status` shows what runs, `stop` stops both, `reset` builds `demo.db` again
from the dump (restarting the backend if it ran), `dump` writes the dump back
from `demo.db`. The web app shows the backend's name `cyrodracs demo`.

## Database

The database is not in git; its dump is. `db/demo-db.sh build <db>` reads
`db/demo.sql` into a new file and applies the framework's migration scripts
that are newer than the dump (with `../cyrodracs/tools/apply-migrations.sh`,
backups into a temporary folder). The dev database:

    db/demo-db.sh build ../cyrodracs_db/demo.db

After a change made through the app, write it back with
`db/demo-db.sh dump ../cyrodracs_db/demo.db` and commit `db/demo.sql`.
`dump` refuses test rows (ids from 100000) and a sqlite3 version other than
the pinned one (the dump format changes between versions). The dump is the
backup: the workspace's backup script does not cover the demo databases.

A new entity or attribute needs its table or column in the dump:

    db/demo-db.sh add-column            # shows the diff, asks (or --keep / --drop)

It builds a temporary database from the dump, starts the backend on it once
with `ddl-auto=update` (new tables and columns), adds the unique indexes of
`@UniqueConstraint` that Hibernate leaves out in SQLite, dumps it to
`db/demo.sql.new` and shows the diff. It never renames or removes a column.
Then update the dump's header and run `./dev-app.sh reset`.

## Build and test

    ./mvnw test

The tests build a fresh database from the dump into a temporary folder (the
framework's `TestDatabaseSession`, registered in
`src/test/resources/META-INF/services/`, runs `db/demo-db.sh build {db}`
from the surefire setting `test.db.build`) and apply the test-only
configuration `src/test/resources/test-config.sql` to it (`test.config.sql`);
they never touch the dev database.

Browser tests (Playwright, headless; a Maven project of their own, so
`./mvnw test` never starts a browser):

    ui-tests/run.sh                     # all, with a short summary
    ui-tests/run.sh -- WalkThroughTest  # one class; --help for the options

`run.sh` builds the demo jar and the web app (`../cyrodracs_demo_frontend`
on `../cyrodracs_frontend`, test IDs on) when their code changed, builds a
fresh database from the dump (`db/demo-db.sh build`) with the test-only
configuration, starts the backend on 8191 and the web app on 8292, runs the
tests and stops both. Logs, screenshots and traces: `ui-tests/artifacts/<run>/`.
