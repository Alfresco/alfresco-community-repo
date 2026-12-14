# How to use the PoC branch

Branch: `poc/ACS-13556-uuidv7-ladder`, based on `alfresco-community-repo` master at 26.3.0.128 (commit `4a71f540c7`). For reference only, not for merging.

## What the branch holds

- Source tree at baseline (stock ACS). The code variants are **patches**, not commits, so the runners can switch between them.
- Two load tests: `UuidNodeCreationLoadTest` (plain nodes) and `UuidMixedShapeLoadTest` (versions, copies, updates, deletes; threads and readers).
- `PRODENG-380/`: report, results, runners, patches.

## Code variants (`acs-ladder/patches/`)

| Patch | Result |
|---|---|
| `step1-native-uuid.patch` | `alf_node.uuid` becomes native `uuid`; non-UUID bootstrap ids replaced (16 in a plain bootstrap, 17 mapped by the patch) |
| `step2-v7-node-ids-only.patch` | v7 ids for new nodes only (`GUID.generateTimeOrdered()`), safe form |
| `step2-v7-java.patch` | v7 for every `GUID.generate()`. Unsafe, only used for measurements |
| `step1-low-prefix.patch` | fixed ids mapped to a `00000000-` prefix |
| `step3-combined.patch` | step 1 + step 2 |
| `control-v7-time-offset.diff` | test device: shifts v7 timestamps above all fixed ids |

Apply on a clean tree: `git apply PRODENG-380/acs-ladder/patches/<name>.patch`. Undo: `git apply -R ...` or `git checkout -- .`. Check `step1-changes.md` for the list of touched files.

## Requirements

JDK 21 (`java-21`), Docker, Maven. PostgreSQL image `postgres:18` (results used digest `sha256:c69930...`; the runners check it). Free ports: 5433 (compose DB).

## Run

All commands from the repo root, with the tree at baseline or at the variant you want to measure.

1. Plain node creation, one run: `PRODENG-380/acs-ladder/run-step.sh <label> 200000 1`
   - Native `uuid` variants need `DB_URL_SUFFIX='?stringtype=unspecified'`.
   - Extra Maven args via `EXTRA_MVN_ARGS`, for example `-Duuidload.seedrows=1000000`.
   - Result lines go to `acs-ladder/results.txt`.
2. Full ladder (patches applied and reverted by the script): `phase3.sh`, `credibility.sh` (REPS, SEED_ROWS, NODES, CP_SECS env). They leave the tree in step 3 state, so run `git checkout -- . ` afterwards.
3. Realistic shape: `acs-ladder/shape.sh`, `shape-run.sh`; scale and parallel: `scale.sh`, `parallel.sh`. Test options: `-Duuidmix.nodes`, `threads`, `readers`, `deletepct`, `lowids`, `noupdates`, `checkpointsecs`.
4. Bare PostgreSQL (no ACS): `~/repositories/uuidv7-postgres-benchmark` (see its `RUNNING.md`), `acl-test/matrix.sh` and `matrix20m.sh` (ACL table, 20M takes about 3 hours), `verify-updates/bare.sh`, `acs-smoke/*.sh`.

## Gotchas

- The runners reset the tree with `git diff --name-only | xargs git checkout --`, so **the committed state must be stock ACS**. If the tree is in step 3 state, run `git apply -R PRODENG-380/acs-ladder/patches/step3-combined.patch` before committing.
- Runs take about 7 min per 200k nodes. Other load on the machine moves times by 1% to 7%; compare interleaved runs only.
- Scripts hold absolute paths to `~/repositories/alfresco-community-repo` and a Corretto 21 path (`JAVA_HOME` can override).
- `docker rm -f` leaves anonymous volumes; use `docker rm -fv`.
- Raw results: `acs-ladder/results*.txt`, `acl-test/results.txt`. Analysis: `REPORT.md`, `acs-ladder/RESULTS.md`, `acs-smoke/RESULTS.md`, `acl-test/RESULTS.md`.

## `acs-smoke`: population tool inputs (not committed)

The `acs-smoke` tests use the `alfresco-performance` tool, which writes nodes straight into PostgreSQL. Its PoC change lives on a branch of its own: `poc/uuidv7-switch` in `Alfresco/alfresco-performance`, one commit (`3b46d70`) on top of `main` (`0d7b2ca`). It makes `createFolder` and `createContent` take their uuid from a new `NodeUuids.next()`: random v4 by default, v7 when `ALF_UUID_VERSION=7` (optional `ALF_UUID_V7_OFFSET_MS` shifts the timestamp, a test device only).

1. **Tool:** `cd ~/repositories/alfresco-performance && git switch poc/uuidv7-switch`.
2. **Build the jar:** `cd alf-load && mvn clean package -pl cmd -am -DskipTests`, then `cp cmd/target/cmd-*.jar <community repo>/PRODENG-380/acs-smoke/app.jar`.
3. **Content file:** run `docker/content/generate-content-source.sh all.utf8` in `alfresco-performance` (about 5 MB) and copy the result to `acs-smoke/all.utf8`. Any large text file works, the tests do not depend on its content.
4. **Database dump:** `acs-smoke/alfresco-dump.sql` is a PostgreSQL dump of a bootstrapped ACS database (the one used came from PG 11.7, ACS version not recorded). Any bootstrapped ACS schema should do; the results depend on the schema and the roughly 1,100 bootstrap nodes. Put it next to `docker-compose.yml`, which also needs `zz-bump-sequences.sql` (committed).
5. **Config:** copy `config.template.json` to `config.json` and replace `__N__` (nodes, 200000 in the tests), `__W__` (workers: 16 in the first attempt, 1 for the control) and `<DBPASS>` (the DB password, `alfresco` by default; the scripts do this with `sed`).
6. Run `mixed.sh`, `reindex.sh`, `long.sh` or `run.sh` as described in `acs-smoke/RESULTS.md`. The DB password defaults to the local test value `alfresco`; override with `POSTGRES_PASSWORD`.

These files are not committed here because they are built or downloaded (`app.jar`, `all.utf8`), large (`alfresco-dump.sql`) or filled in from the template (`config.json`).
