# UUIDv7 PoC for ACS on PostgreSQL 18: report

Status: 2026-12-11, draft. A one-page version with the evidence per claim is `SUMMARY.md`. Jira: PRODENG-380, epic ACS-13554, stories ACS-13555 (bare benchmark) and ACS-13556 (ACS prototype).

## Question

Would storing ACS node ids (`alf_node.uuid`) as time-ordered UUIDv7, and/or in a native PostgreSQL `uuid` column, bring a measurable benefit, and how much would have to change in Alfresco?

## Answer in short

**Scope.** The PoC changes one column: `alf_node.uuid` (a second candidate, `alf_access_control_list.acl_id`, is point 8). It is stored in the `alf_node` table and in one of its indexes, the unique index `store_id (store_id, uuid)`. Percentages below are about that table or that index, not the whole database. The UUID index is one of the secondary indexes on `alf_node`: about 12% of their bytes today (17.1 of 144.9 MiB) and 7% to 8% with `uuid`. The effect on the database as a whole is small (not measured).

1. **Speed: no practical change.** Creating 200,000 nodes through the real ACS node code takes 409 to 417 s in all variants. The differences are within the run-to-run spread of 1% to 7% on this machine.
2. **The native `uuid` column is the main size gain, and it does not need v7.** With `uuid` instead of `varchar(36)` the UUID index is about 40% smaller and the `alf_node` table about 12% smaller. It needs code changes in ACS (point 3).
3. **Native `uuid` needs code changes:** the 16 non-UUID ids are set on purpose in bootstrap XML and hard-coded in code. See `acs-ladder/step1-changes.md`.
4. **v7 shrinks the index further only if two conditions hold. Both are fragile in ACS.**
   - **The fixed ids must sort before every v7 key.** A plain bootstrap has 32 fixed ids in `workspace://SpacesStore` (16 non-UUID names such as `APP.DEFAULT`, 16 legacy v1 UUIDs). They sort above v7 keys, so new keys never reach the end of the index, pages stay half full, and the v7 index ends up about 40% larger than `uuid` v4. With the fixed ids mapped to a low prefix (`00000000-...`) pages are 90% full and the index is about 25% smaller than `uuid` v4 (21% in the shifted-timestamp control) and about 54% smaller than today.
   - **Rows must be inserted and then left alone.** For versioned content ACS updates nodes right after creating them (adding the `cm:versionable` aspect, creating versions); plain creates alone reach 90%. In the realistic test the updates bring v7 back to 40% to 50% full, so the v7 advantage is gone: its index is 25% larger than `uuid` v4 at 10,000 nodes and 34% larger at 100,000 nodes. Property updates of old nodes and deletes did not do this; why is not explained. In this test every node is versionable (chosen by the test author); how many nodes in real installations get aspects or versions after creation is not known.
5. **WAL:** 11% to 25% lower at 1.2M rows for plain node creation, mostly fewer full-page images. In the realistic shape 6% lower than today and 4% lower than `uuid` v4.
6. **Existing databases:** a table that already holds v4 rows and then gets v7 rows ends with a 20% to 38% larger index in synthetic tests. `REINDEX` resets it but is not a lasting fix.
7. **Parallel writers do not change the picture.** With 8 writer threads and 2 reader threads in the realistic-shape test (100,000 nodes), the v7 index has 48% density against 46% with one thread, and is still 32% larger than `uuid` v4. WAL is 9% to 10% lower for v7. Index lookups by uuid are equally fast for all variants (everything is in cache). See `acs-ladder/RESULTS.md`.
8. **`alf_access_control_list.acl_id` is a second candidate, and the table can be huge** (MNT-26068 mentions one change set with 21.8M ACLs). Bare PostgreSQL test with 20M ACLs: for insert only, v7 is 2.5x faster than `uuid` v4, 3.2x faster than today, and its `acl_id` index is 44% smaller than today. When 20% of the ACLs then get a new version (as `AclDAOImpl` does: a new row with the same `acl_id`), v7 density falls from 90% to 54%, its index ends 9% larger than `uuid` v4 (20% smaller than today), and the total time for the sequence is the longest of the three. The `uuid` column alone gives a 27% smaller index and 11% smaller table. The share of versioned ACLs is an assumption. See `acl-test/RESULTS.md`.

## ACS results (the main evidence)

Real ACS code (`NodeService.createNode`), fresh PostgreSQL 18.7 (image digest `sha256:c69930...`) per run, 200,000 content nodes into `workspace://SpacesStore`, one thread, 1,000 nodes per transaction, medians of 3 runs unless stated. Other load was running on the machine at times. Sizes in MiB. Details: `acs-ladder/RESULTS.md`.

| Step | Column / UUID | Time s | Nodes/s | WAL | UUID index | Table | All indexes | Density % | Fragmentation % |
|---|---|---|---|---|---|---|---|---|---|
| 0 | `varchar(36)`, v4 (today) | 409.5 | 489 | 756 | 17.1 | 38.3 | 144.9 | 69.1 | 49.8 |
| 1 | `uuid`, v4 | 413.7 | 484 | 740 | 9.9 | 33.4 | 137.7 | 71.0 | 49.8 |
| 2 | `varchar(36)`, v7 | 412.4 | 485 | 752 | 23.3 | 38.3 | 151.1 | 50.8 | 0.03 |
| 3 | `uuid`, v7 | 416.9 | 480 | 738 | 14.0 | 33.4 | 141.7 | 50.4 | 0.06 |
| Control A (1 run) | `varchar(36)`, v7 above all fixed keys | 413.8 | 484 | 743 | 13.1 | 38.3 | 140.9 | 89.7 | 0.06 |
| Control B (1 run) | `uuid`, v7 above all fixed keys | 415.0 | 482 | 732 | 7.8 | 33.4 | 135.6 | 89.9 | 0.10 |

Notes: step 2's median (412.4 s) leaves out a first disturbed attempt (463.6 s); with it the median of four runs is 425 s. Steps 1 and 3 and control B also use `?stringtype=unspecified` on the JDBC URL, step 0 does not, so column type and bind mode are not separated in the timings. The control shifts v7 timestamps so new keys start with `ffff...`; it is a test device, not a production option. Control A also replaces the 16 non-UUID ids with hex ones.

**Why 32 fixed keys matter.** PostgreSQL splits the rightmost index page 90/10, so the right page keeps the newest 10% of the keys (about 22 keys in a `uuid` index page, about 13 in a `varchar(36)` one). While the fixed keys above are fewer than that, the right page still holds the newest v7 keys, so new keys keep landing on the rightmost page and stay at 90%. Once the fixed keys outnumber that tail, the right page after a split holds only fixed keys, new keys go to the page on its left, that page is no longer rightmost, and every later split is 50/50. Left halves are never refilled because new keys are always larger. Tested on bare PostgreSQL: with 1,000,000 v7 inserts the `uuid` index stays at 90% with up to 20 fixed keys above and is at 50% with 24 or more (38.8 MiB against 69.6 MiB). A 300,000-row run narrowed the `uuid` boundary to 23/25 and found `varchar(36)` at 13/15. ACS has 32 (recounted in `acs-ladder/magic-ids.md`), so both are past the cliff. Details in `acs-ladder/RESULTS.md`.

### Larger scale (phase 3)

1,000,000 `alf_node` rows seeded by SQL, a checkpoint, then 200,000 nodes through ACS on top; one run per variant, default PostgreSQL settings. WAL and full-page images (FPI) are for the ACS load only.

| Variant | Time s | WAL MiB | FPI | UUID index MiB | All indexes MiB | Density % |
|---|---|---|---|---|---|---|
| `varchar`, v4 (today) | 416.4 | 1093 | 53,888 | 102.0 | 859.5 | 69.3 |
| `uuid`, v4 | 418.9 | 980 | 36,480 | 62.5 | 817.2 | 67.2 |
| `varchar`, v7 | 413.6 | 938 | 25,351 | 139.5 | 897.0 | 50.8 |
| `uuid`, v7 | 426.0 | 904 | 22,754 | 83.6 | 837.7 | 50.4 |
| `varchar`, v7 shifted (control) | 416.8 | 938 | 26,588 | 78.4 | 836.0 | 89.8 |
| `uuid`, v7 shifted (control) | 416.8 | 900 | 22,895 | 46.5 | 800.7 | 90.1 |

These single runs did not record checkpoint counts. The repeat below uses a fixed checkpoint schedule.

### Credibility rerun (25 runs, interleaved, fixed checkpoints)

Same setup, 5 variants x 5 repetitions in rotating order, a checkpoint every 100 s (3 or 4 per run), v7 variants use the node-ids-only patch. Medians; details in `acs-ladder/RESULTS.md`.

| Variant | Time s | WAL MiB | FPI | UUID index MiB | Table MiB |
|---|---|---|---|---|---|
| `varchar` v4 (today) | 410 | 1260 | 82,432 | 101.7 | 224.0 |
| today + `stringtype=unspecified` | 422 | 1262 | 83,120 | 101.9 | 224.0 |
| `uuid` v4 | 420 | 1124 | 61,956 | 62.1 | 197.6 |
| `varchar` v7 | 407 | 979 | 31,373 | 139.5 | 224.0 |
| `uuid` v7 | 414 | 943 | 28,523 | 83.6 | 197.6 |

Time: no difference (ranges overlap; spread per variant 3% to 12%, 400 to 450 s). The bind-mode setting alone gave 410 vs 422 s (medians), within that spread. Sizes repeat within 1 MiB. WAL for the load is 11% (`uuid` v4), 22% (`varchar` v7) and 25% (`uuid` v7) lower than today, so the WAL effect holds under a fixed checkpoint schedule.

**Scale (a linear extrapolation from the 200k plain-create ladder, not measured):** 17.1 MiB per 200k nodes is about 8.4 GiB of UUID index at 100M nodes, about 4.8 GiB for `uuid` v4, about 3.8 GiB for `uuid` v7 with the fixed ids out of the way. The last figure is not reached when nodes are updated after creation. Disk is cheap, but index size matters for how much of the index fits in memory and for backup and replication volume.

## Supporting tests (not the ACS code path)

- **Bare PostgreSQL benchmark** (`~/repositories/uuidv7-postgres-benchmark`, `docs/findings.md`): 10M rows, `varchar`/`uuid`, v4/v7, `bigint` baseline, 1 and 8 sessions. It was written to check the claims of the article "PostgreSQL 18: The AIO Revolution, UUIDv7 and the Path to Unprecedented Performance" (dev.to, 2025-09-28). Native `uuid` plus v7 gave a 1.3x to 2.2x smaller UUID index than v4 and about 12% to 28% less insert time on an `alf_node`-like table. The article's 3 to 4x ratios were not reproduced. Its best-case size ratios match the ACS controls. Its insert-time gains did not carry over to ACS.
- **Population tool and SQL on the ACS schema** (`acs-smoke/RESULTS.md`): with 16 concurrent workers writing batches, v7 lost its ordering benefit (63% to 67% density); with one worker it reached 90%. Adding v7 rows on top of 200k v4 rows gave a 20% larger index (3 runs), and 20 more rounds of 200k rows gave +38% without REINDEX. REINDEX resets both v4 and v7 to the same size; it is not a lasting fix.

## What changing ACS would need

- **v7 for node ids (`varchar(36)` or `uuid`):** `GUID.generate()` has 81 call sites in 63 main-code files, and some make security tokens (login tickets, password-reset tokens, invitation tickets, password salts). The v7 generator in `java-uuid-generator` 5.1.0 (already in `core`) has fewer random bits and gives ids created in the same millisecond that differ only in the last byte (`acs-ladder/same-millisecond-check.md`), so it must not replace `GUID.generate()`. The ladder's step 2 patch did exactly that; it is kept only because the measurements used it. The safe form is `acs-ladder/patches/step2-v7-node-ids-only.patch`: a new `GUID.generateTimeOrdered()` used in `AbstractNodeDAOImpl.newNodeImpl` and `CopyServiceImpl` only. It was used for the v7 variants of the 25-run rerun. On a plain bootstrap 1,668 of 1,707 `SpacesStore` nodes got v7 ids; the rest are the 32 fixed ids and 7 nodes with random v4 ids (action and condition nodes: `ActionServiceImpl` sets their ids from `GUID.generate()`, so new action nodes keep v4 ids and the top of the index is not fully cleared by handling the 32). Also untested: contention on the single shared generator with many threads (the original uses a pool of 256 `SecureRandom` to avoid blocking), and the copy path.
- **Native `uuid`:** schema script and reference schema, `?stringtype=unspecified` on the JDBC URL (tested only on the paths exercised; it applies to every string bind on the connection), 10 bootstrap XML files, 7 files with hard-coded NodeRefs, plus Records Management and enterprise files not changed here. Lookups by a non-UUID id would raise a database error instead of "not found". Existing databases cannot be converted in place without handling the 16 non-UUID ids (not tested; replacing them with generated UUIDs, as the PoC does, would change those node ids). See `acs-ladder/step1-changes.md`, `acs-ladder/magic-ids.md`, `acs-ladder/patches/`.
- **DB-side generation:** not tested. The node insert already uses a `selectKey` for the id, so it looks possible for the default path, but copy, import, actions and versions need the id in Java before the insert.

## Not covered

- **Other stores:** the ladder writes only into `workspace://SpacesStore`, which has the highest store id; the shape test (see `acs-ladder/RESULTS.md`) measured the version store (v7 50.6% density at 10k, 100k and with 8 writers) and a too-small archive store. The index is `(store_id, uuid)` and PostgreSQL's 90% fill-factor split applies only to the rightmost leaf of the whole index, so nodes in a store that is not last in the index split 50/50 with v7 even with no fixed keys. That is measured for the version store; other tenants and a large archive store are deduced from the PostgreSQL source, not measured.
- **Realistic data:** the main ladder creates plain `cm:content` nodes only. A separate shape test adds versions, copies, updates and deletes at 10,000 and 100,000 nodes, with one thread and with 8 writers plus 2 readers. It was not run at 1,000,000 nodes (dropped by choice, the trend was the same from 10k to 100k). Other shapes are not covered.
- **Reads:** only direct SQL lookups by uuid, in cache (point 7). Range scans, lookups through ACS and disk-bound reads were not measured.
- **Concurrent writers through ACS:** covered only by the shape test at 100,000 nodes with 8 writers (point 7). Other thread counts and the plain-node ladder were not run concurrently. In the population-tool tests concurrency decided how much of v7's ordering survived.
- **Existing databases through the ACS path**, delete churn, vacuum behaviour, long-term maintenance.
- **Multi-node clusters:** v7 ordering across JVMs and clock skew.
- **Other risks, untested:** v7 timestamps are visible in node ids.
- **Scale:** through ACS up to 1.2M rows; bare PostgreSQL up to 10M rows (benchmark) and 20M rows (ACL table). 100M and larger are extrapolations only.
- **ACL table:** the share of versioned ACLs (20% in the test) is an assumption, and no other share was run. The ACS code that uses `acl_id` as a string was not checked.
- Where the 16 legacy v1 UUIDs are defined (inside the bootstrap packages; not found in text files) and whether they can be regenerated.

## Files

| File | Content |
|---|---|
| `PRODENG-380/REPORT.md` | this report |
| `SUMMARY.md`, `HOWTO.md` | compact summary with evidence; how to apply the patches and rerun the tests |
| `acs-ladder/RESULTS.md` | all ACS tests: ladder, control, 1.2M rows, 25-run rerun, low-prefix ids, realistic shape at 10k and 100k, parallel writers, fixed-key test |
| `acs-ladder/step1-changes.md`, `magic-ids.md` | scope of changes for the native `uuid` column |
| `acs-ladder/patches/` | `step1-native-uuid.patch` (and `make-step1.py`), `step2-v7-java.patch` (global, unsafe), `step2-v7-node-ids-only.patch`, `step1-low-prefix.patch`, `step3-combined.patch`, `control-v7-time-offset.diff` |
| `acs-ladder/run-step.sh`, `phase3.sh`, `credibility.sh`, `lowtest.sh`, `shape.sh`, `scale.sh`, `parallel.sh` | runners |
| `acs-ladder/results*.txt`, `v7-offset.txt` | raw result lines, shift value |
| `repository/src/test/java/org/alfresco/repo/node/UuidNodeCreationLoadTest.java` | the load test (on branch `poc/ACS-13556-uuidv7-ladder`) |
| `repository/src/test/java/org/alfresco/repo/node/UuidMixedShapeLoadTest.java` | the realistic-shape test (versions, copies, updates, deletes; threads and readers) |
| `acs-smoke/RESULTS.md` | population tool and mixed-data tests |
| `acl-test/RESULTS.md`, `verify-updates/` | ACL table test; bare PostgreSQL check of the update explanation |
| `~/repositories/uuidv7-postgres-benchmark` | bare benchmark repository |
