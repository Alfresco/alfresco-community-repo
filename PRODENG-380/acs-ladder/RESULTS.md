# ACS ladder: node creation through the real ACS code on PG 18.7

Each step: fresh PG18 (`postgres:18`), `UuidNodeCreationLoadTest`, 200,000 content nodes (+200 folders) into `workspace://SpacesStore`, one thread, 1,000 nodes per transaction, 3 runs per step (other load was running on the machine at times, see the notes per step). Raw lines: `results.txt`. Index = `store_id` on `alf_node (store_id, uuid)`; sizes in MiB.

## Step 0: stock ACS (v4, Java-generated, `varchar(36)`)

| Run | Time s | Nodes/s | Batch p50 / p99 ms | WAL MiB | Index MiB | Density % | Fragmentation % |
|---|---|---|---|---|---|---|---|
| 1 | 409.5 | 489 | 2041 / 2206 | 756 | 17.1 | 69.1 | 49.8 |
| 2 | 411.3 | 487 | 2044 / 2757 | 757 | 16.9 | 69.7 | 49.8 |
| 3 | 406.7 | 492 | 2022 / 2646 | 756 | 17.1 | 68.9 | 49.7 |
| median | 409.5 | 489 | 2041 / 2646 | 756 | 17.1 | 69.1 | 49.8 |

Spread of total time: 1.1%. Table 38.3 MiB, all `alf_node` indexes 144.9 MiB.

Reading: this is the reference for the next steps. The layout is what the synthetic tests showed for random v4 keys (about 69% density, 50% fragmentation). Node creation costs about 2 s per 1,000 nodes, so the UUID index is a small share of the work.

## Step 1: v4 in a native `uuid` column (changes in `step1-changes.md`)

| Run | Time s | Nodes/s | Batch p50 / p99 ms | WAL MiB | Index MiB | Density % | Fragmentation % |
|---|---|---|---|---|---|---|---|
| 1 | 413.7 | 484 | 2055 / 2854 | 740 | 10.1 | 69.4 | 49.8 |
| 2 | 414.7 | 483 | 2049 / 2594 | 740 | 9.8 | 71.5 | 50.0 |
| 3 | 411.5 | 486 | 2047 / 2525 | 740 | 9.9 | 71.0 | 49.6 |
| median | 413.7 | 484 | 2049 / 2594 | 740 | 9.9 | 71.0 | 49.8 |

Table 33.4 MiB, all `alf_node` indexes 137.7 MiB. Spread of total time 0.8%.

**Against step 0 (medians):**

| Metric | Step 0 | Step 1 | Change |
|---|---|---|---|
| Time for 200k nodes | 409.5 s | 413.7 s | +1.0% (about the spread of the runs) |
| Nodes/s | 489 | 484 | -1.0% |
| WAL | 756 MiB | 740 MiB | -2.1% |
| `store_id` index | 17.1 MiB | 9.9 MiB | -42% |
| `alf_node` table | 38.3 MiB | 33.4 MiB | -12.7% |
| All `alf_node` indexes | 144.9 MiB | 137.7 MiB | -5.0% |
| Density / fragmentation | 69.1% / 49.8% | 71.0% / 49.8% | same layout |

Reading: the native type shrinks the UUID index by 42% and the table by 13%, and cuts WAL by about 2%, without changing the layout (v4 still fragments the same). Node-creation speed does not change. The other `alf_node` indexes are untouched, so all indexes together shrink by 5%.

## Step 2: v7 generated in Java (`GUID.generate()`), `varchar(36)` column (patch `patches/step2-v7-java.patch`)

| Run | Time s | Nodes/s | Batch p50 / p99 ms | WAL MiB | Index MiB | Density % | Fragmentation % |
|---|---|---|---|---|---|---|---|
| 1 | 412.4 | 485 | 2048 / 2792 | 751 | 23.3 | 50.8 | 0.03 |
| 2 | 438.0 | 457 | 2202 / 2815 | 752 | 23.3 | 50.8 | 0.03 |
| 3 | 409.9 | 488 | 2041 / 2297 | 752 | 23.3 | 50.8 | 0.03 |
| median | 412.4 | 485 | 2048 / 2792 | 752 | 23.3 | 50.8 | 0.03 |

Table 38.3 MiB, all `alf_node` indexes 151.1 MiB. Spread of total time 6.8% (run 2 was slow while the machine was busy; load average 4 to 5). The index size was identical in all runs. The median above excludes the first, disturbed attempt (label `step2-v7-varchar-attempt1-rep1`, 463.6 s); the median over all four runs would be 425 s. That attempt was disturbed by machine load, and its second run's JVM exited without an error; it was not repeated in the rerun.

**Against step 0 (medians):**

| Metric | Step 0 | Step 2 | Change |
|---|---|---|---|
| Time for 200k nodes | 409.5 s | 412.4 s | +0.7% (within noise) |
| Nodes/s | 489 | 485 | -0.8% |
| WAL | 756 MiB | 752 MiB | -0.5% |
| `store_id` index | 17.1 MiB | 23.3 MiB | +36% |
| `alf_node` table | 38.3 MiB | 38.3 MiB | same |
| All `alf_node` indexes | 144.9 MiB | 151.1 MiB | +4.3% |
| Density / fragmentation | 69.1% / 49.8% | 50.8% / 0.03% | fragmentation gone, pages half full |

Reading: with v7 in the existing column, the UUID index is larger, not smaller. Fragmentation disappears, but pages are only about half full. In the bootstrapped SpacesStore, many keys sort after the new v7 keys (the 16 non-UUID ids such as `APP.DEFAULT` and `GROUP_*`, and hundreds of fixed UUIDs from the 2007 bootstrap data such as `05590cd0-607e-11dc-...`, `1e18a751-...`, `a9a9f477-...`), so new keys never reach the end of the index and pages split half-and-half. This is the same effect as the mixed-data test. Not isolated with a control run. Node-creation speed is unchanged.

## Step 3: v7 in a native `uuid` column (patches 1 and 2 together: `patches/step3-combined.patch`)

| Run | Time s | Nodes/s | Batch p50 / p99 ms | WAL MiB | Index MiB | Density % | Fragmentation % |
|---|---|---|---|---|---|---|---|
| 1 | 417.6 | 479 | 2075 / 2567 | 738 | 14.0 | 50.4 | 0.06 |
| 2 | 416.9 | 480 | 2070 / 2467 | 738 | 14.0 | 50.4 | 0.06 |
| 3 | 413.5 | 484 | 2061 / 2368 | 738 | 14.0 | 50.4 | 0.06 |
| median | 416.9 | 480 | 2070 / 2467 | 738 | 14.0 | 50.4 | 0.06 |

## The ladder, medians of 3 runs each (200k nodes, fresh PG 18.7, one thread)

| Step | Column / UUID | Time s | Nodes/s | WAL MiB | `store_id` index MiB | Table MiB | All indexes MiB | Density % | Fragmentation % |
|---|---|---|---|---|---|---|---|---|---|
| 0 | `varchar(36)`, v4 (today) | 409.5 | 489 | 756 | 17.1 | 38.3 | 144.9 | 69.1 | 49.8 |
| 1 | `uuid`, v4 | 413.7 | 484 | 740 | 9.9 | 33.4 | 137.7 | 71.0 | 49.8 |
| 2 | `varchar(36)`, v7 | 412.4 | 485 | 752 | 23.3 | 38.3 | 151.1 | 50.8 | 0.03 |
| 3 | `uuid`, v7 | 416.9 | 480 | 738 | 14.0 | 33.4 | 141.7 | 50.4 | 0.06 |

**Step 3 against the others:**

| Compared with | Time | `store_id` index | Table | All indexes | WAL |
|---|---|---|---|---|---|
| Step 0 (today) | +1.8% | -18% | -12.7% | -2.2% | -2.4% |
| Step 1 (`uuid`, v4) | +0.8% | +41% | same | +2.9% | -0.3% |
| Step 2 (`varchar`, v7) | +1.1% | -40% | -12.8% | -6.2% | -1.9% |

## Reading the ladder

- **Node-creation speed is the same in all four steps** (409 to 417 s, within about 2%, which is inside the run-to-run noise on this machine). The UUID type and version do not change how fast ACS creates nodes.
- **The native `uuid` type is what saves space:** the `uuid` steps have a 13% smaller table and a smaller UUID index for the same version (9.9 vs 17.1 MiB with v4, 14.0 vs 23.3 MiB with v7).
- **v7 makes the UUID index larger than v4 of the same column type:** +36% in `varchar`, +41% in `uuid`. Fragmentation drops to about 0, but density falls from about 70% to about 50%. Cause (checked in the database, not isolated by a control run): fixed keys from the bootstrap data sort after v7 keys (`APP.DEFAULT`, `GROUP_*`, other non-UUID ids, and legacy v1 UUIDs such as `05590cd0-607e-11dc-...`, `1e18a751-...`), so new keys never reach the end of the index and pages split in half.
- **Total index size changes little** (-5% to +4%), since the UUID index is one of about 14 indexes on `alf_node`.
- Best step in this test: step 1 (native `uuid`, v4), mainly on size.

## Limits

200,000 nodes, everything in cache, one thread, one machine with other load running. Node creation only: no reads, no concurrent writers, no existing data.

## Control: v7 timestamps shifted above all fixed bootstrap keys (one run each)

New keys start with `ffff...` (test-only offset in `GUID`, `patches/control-v7-time-offset.diff`), so no existing key sorts after them. Control A keeps the `varchar(36)` column and also replaces the 16 non-UUID bootstrap ids with hex ones (otherwise they would still sort after any hex string); control B is the native `uuid` column (step 3 plus the shift).

| Run | Time s | Nodes/s | WAL MiB | `store_id` index MiB | Table MiB | All indexes MiB | Density % | Fragmentation % |
|---|---|---|---|---|---|---|---|---|
| Control A: `varchar(36)`, v7 shifted | 413.8 | 484 | 743 | 13.1 | 38.3 | 140.9 | 89.7 | 0.06 |
| Control B: `uuid`, v7 shifted | 415.0 | 482 | 732 | 7.8 | 33.4 | 135.6 | 89.9 | 0.10 |

**Against the ladder (UUID index):**

| Column | v4 (steps 0, 1) | v7 as it runs (steps 2, 3) | v7 shifted (control) |
|---|---|---|---|
| `varchar(36)` | 17.1 MiB | 23.3 MiB (+36%) | 13.1 MiB (-23%) |
| `uuid` | 9.9 MiB | 14.0 MiB (+41%) | 7.8 MiB (-21%) |

Reading:
- Density comes back to about 90% and fragmentation stays near 0, so the fixed keys at the end of the index explain the half-empty pages seen in steps 2 and 3. They are the whole explanation at this size.
- If new v7 keys reach the end of the index, the UUID index is 23% smaller than v4 in `varchar` and 21% smaller in `uuid`. Against today's step 0, the native `uuid` with v7 shifted is 54% smaller (7.8 vs 17.1 MiB). These ratios match the bare benchmark (varchar v7 vs v4: -23%; native v7 vs varchar v7: -41%).
- Total index size shrinks 3% (`varchar`) and 6% (`uuid`) against step 0. Node-creation speed is unchanged (413 to 415 s).
- The shift is a test device, not a production option. The real question is how the fixed keys sort: they are 32 rows (the 16 non-UUID ids plus 16 fixed legacy v1 UUIDs such as `05590cd0-607e-11dc-...`; recount in `magic-ids.md`), and every v7 key made this century sorts before them.

## Phase 3: 1,000,000 seeded rows, then 200,000 nodes through ACS (about 1.2M rows)

`phase3.sh`, one run per variant, same PostgreSQL 18.7 image (digest `sha256:c699303802...`), default PostgreSQL settings (128 MB shared buffers, 5 min checkpoints, 1 GB max WAL). The seed is a SQL copy of bare `alf_node` rows (one session, v7 in key order), then a checkpoint, then the measured ACS load. Raw lines: `results.txt` (labels `p3-seed1000000-*`). Shift value: `v7-offset.txt`. Sizes in MiB; WAL and full-page images (FPI) are for the 200k ACS load only.

| Variant | Time s | Nodes/s | WAL MiB | FPI | UUID index | Table | All indexes | Density % | Fragmentation % |
|---|---|---|---|---|---|---|---|---|---|
| s0 `varchar`, v4 (today) | 416.4 | 481 | 1093 | 53,888 | 102.0 | 226.2 | 859.5 | 69.3 | 49.6 |
| s1 `uuid`, v4 | 418.9 | 478 | 980 | 36,480 | 62.5 | 197.5 | 817.2 | 67.2 | 50.0 |
| s2 `varchar`, v7 | 413.6 | 484 | 938 | 25,351 | 139.5 | 226.2 | 897.0 | 50.8 | 0.01 |
| s3 `uuid`, v7 | 426.0 | 470 | 904 | 22,754 | 83.6 | 197.6 | 837.7 | 50.4 | 0.01 |
| cA `varchar`, v7 shifted | 416.8 | 480 | 938 | 26,588 | 78.4 | 226.2 | 836.0 | 89.8 | 0.01 |
| cB `uuid`, v7 shifted | 416.8 | 480 | 900 | 22,895 | 46.5 | 197.6 | 800.7 | 90.1 | 0.02 |

**Against s0 (today):**

| Variant | UUID index | All indexes | Table | WAL | FPI | Time |
|---|---|---|---|---|---|---|
| s1 `uuid`, v4 | -38.7% | -4.9% | -12.7% | -10.3% | -32% | +0.6% |
| s2 `varchar`, v7 | +36.8% | +4.4% | 0% | -14.2% | -53% | -0.7% |
| s3 `uuid`, v7 | -18.0% | -2.5% | -12.7% | -17.3% | -58% | +2.3% |
| cA `varchar`, v7 shifted | -23.1% | -2.7% | 0% | -14.2% | -51% | +0.1% |
| cB `uuid`, v7 shifted | -54.4% | -6.8% | -12.7% | -17.7% | -58% | +0.1% |

**Index ratios against s0 at 1.2M and at 200k nodes:**

| Variant | 200k (ladder) | 1.2M (phase 3) |
|---|---|---|
| `uuid`, v4 | 0.58 | 0.61 |
| `varchar`, v7 | 1.36 | 1.37 |
| `uuid`, v7 | 0.82 | 0.82 |
| `varchar`, v7 shifted | 0.77 | 0.77 |
| `uuid`, v7 shifted | 0.46 | 0.46 |

Reading:
- **The index ratios hold at scale.** The v7 effect (larger index while fixed keys sort above it, 23% to 54% smaller once they do not) is the same at 1.2M rows as at 200k. This confirms the control claim at a larger size.
- **WAL differences grow with scale.** At 200k nodes WAL was within 2.4% across variants. After a 1M seed it is 14% to 18% lower for v7 and `uuid`. `wal_records` is the same in all runs (7.97M to 7.98M), so the difference is full-page images: 53.9k for v4 `varchar` against 22.8k to 26.6k for the v7 variants. This supports the review's argument that full-page writes matter more as the index outgrows the pages touched between checkpoints. At 1.2M rows it is a 14% to 18% effect, not the 2x to 3x guessed for 100M rows, which is not measured.
- **Even the unshifted v7 variants have fewer full-page images and less WAL** than v4, despite the larger index (s2, s3). Ordered inserts re-touch the same pages.
- **Node-creation time stays within about 2% of s0** (413.6 to 426.0 s). The slowest, s3 at +2.3%, is one run and within the spread seen in earlier steps (up to 7%).
- Seeding 1M rows took 28 to 33 s in every variant.

Caveats: one run per variant. FPI counts depend on how many checkpoints fall inside a run. Runs that write more WAL reach `max_wal_size` (1 GB) sooner and checkpoint more often, so part of the FPI gap may be a side effect of the WAL volume. Checkpoint counts were not recorded; they should be in the next run. The seeded rows are bare `alf_node` rows.

## Credibility rerun (item 3)

`credibility.sh`: 5 variants x 5 repetitions, interleaved (order rotated each repetition), 25 runs, all kept (`results-cred.txt`, `cred.log`). Fresh PG 18.7 per run (image digest checked), 1,000,000 seeded rows, then 200,200 nodes through ACS, one thread. `max_wal_size=64GB`, `checkpoint_timeout=1d`, and a `CHECKPOINT` every 100 s, so every run had the same checkpoint schedule (3 or 4 checkpoints, recorded). v7 variants use the node-ids-only patch. Medians (min to max). Sizes in MiB.

| Variant | Time s | WAL MiB | FPI | UUID index | Table | All indexes | Density % |
|---|---|---|---|---|---|---|---|
| s0 `varchar` v4 (today) | 410.0 (403-419) | 1260 (1231-1271) | 82,432 | 101.7 | 224.0 | 875.5 | 69.4 |
| s0u today + `?stringtype=unspecified` | 422.4 (400-441) | 1262 (1217-1278) | 83,120 | 101.9 | 224.0 | 875.7 | 69.3 |
| s1 `uuid` v4 | 420.4 (405-426) | 1124 (1114-1131) | 61,956 | 62.1 | 197.6 | 816.7 | 67.6 |
| s2n `varchar` v7 | 407.2 (402-416) | 979 (976-991) | 31,373 | 139.5 | 224.0 | 913.3 | 50.8 |
| s3n `uuid` v7 | 413.8 (402-450) | 943 (933-949) | 28,523 | 83.6 | 197.6 | 837.7 | 50.4 |

- **Bind mode does nothing visible**: s0 and s0u have the same sizes and WAL; the time difference (422 vs 410 s) is inside the ranges that overlap.
- **Time**: all medians within 407 to 422 s; ranges overlap everywhere. No speed effect.
- **Sizes** are almost identical between repetitions (index within 1 MiB), so they are solid. UUID index: `uuid` v4 -39%, `varchar` v7 +37%, `uuid` v7 -18% against today. Table: `uuid` -12%.
- **WAL** with a fixed checkpoint schedule: `uuid` v4 -11%, `varchar` v7 -22%, `uuid` v7 -25%. Mostly fewer full-page images. The effect is real and larger than in the single-run phase 3 table (that run had unrecorded checkpoint counts). Absolute WAL is higher here than in phase 3 because of the 100 s checkpoints.
- Reading: a v7 index with 50% density still writes less WAL than v4. Sequential v7 inserts touch fewer different pages, so fewer pages get a full-page image after each checkpoint.

## Low-prefix bootstrap ids (cheap test)

`lowtest.sh`: same setup as the credibility rerun (1M seeded v7 rows, 200,200 nodes via ACS, checkpoint every 100 s, 4 checkpoints per run), 3 repetitions per variant, interleaved. Before seeding, every bootstrap id in `workspace://SpacesStore` that is not v7 is moved to a low-prefix id (`00000000-...`), followed by `VACUUM` and `REINDEX INDEX store_id` (test option `uuidload.lowids=true`). For `uuid`, the patch `step1-low-prefix.patch` also maps the 17 named ids to low-prefix values. Medians; sizes in MiB. Raw lines: `results-low.txt`.

| Variant | Time s | WAL MiB | FPI | UUID index | All indexes | Density % |
|---|---|---|---|---|---|---|
| today `varchar` v4 (s0, from the credibility run) | 410 | 1260 | 82,432 | 101.7 | 875.5 | 69.4 |
| `uuid` v4 (s1) | 420 | 1124 | 61,956 | 62.1 | 816.7 | 67.6 |
| `varchar` v7, fixed ids as they are (s2n) | 407 | 979 | 31,373 | 139.5 | 913.3 | 50.8 |
| `uuid` v7, fixed ids as they are (s3n) | 414 | 943 | 28,523 | 83.6 | 837.7 | 50.4 |
| **`varchar` v7, low-prefix ids (s2low)** | 436 (416-478) | 982 | 33,056 | **78.4** | 835.1 | 89.8 |
| **`uuid` v7, low-prefix ids (s3low)** | 413 (411-463) | 947 | 29,898 | **46.5** | 801.2 | 90.1 |

- With all fixed ids before the v7 range, density goes from 50% to 90% and fragmentation to 0, for both column types.
- UUID index against today: `uuid` v7 -54%, `varchar` v7 -23%. Against `uuid` v4: -25% (`uuid` v7). All indexes of `alf_node`: -8.5% (`uuid` v7), -4.6% (`varchar` v7).
- WAL is the same as with the fixed ids in place (the WAL gain does not depend on the ids).
- Time: medians 413 s and 436 s, but the first repetition of each variant was slower (463 s, 478 s) and the ranges overlap the baseline; not investigated, so no speed effect is claimed.
- Test shortcut: the remap is an SQL update after bootstrap plus a `REINDEX` on a small index. A real fix would change the ids in the bootstrap data. Not solved: where the 16 legacy v1 ids are defined, existing databases, other stores.

## Realistic data shape (item 4)

`shape.sh`, test `UuidMixedShapeLoadTest`: 10,000 versionable content nodes through ACS (create with `cm:versionable`, a second version each, copy 10%, update properties on 20%, delete 10% to the archive store, random order), one thread, fresh PG 18.7 per run, no seed, default PostgreSQL settings. 4 variants x 3 repetitions, interleaved. About 45,700 `alf_node` rows at the end (version store 33,001, `SpacesStore` 11,727, archive 1,002). Raw lines: `results-shape.txt`. Medians. Density per store is taken from `pageinspect` (each leaf page counts for the store of its first item), so it is approximate. Sizes in MiB.

| Variant | Time s (sum of phases) | `store_id` index | Index density % | All `alf_node` indexes | Table |
|---|---|---|---|---|---|
| s0 today `varchar` v4 | 261 | 4.46 | 60.4 | 40.4 | 10.2 |
| s1 `uuid` v4 | 266 | 2.77 | 58.3 | 38.6 | 9.0 |
| s3n `uuid` v7, fixed ids as they are | 254 | 3.45 | 46.8 | 39.3 | 8.9 |
| s3low `uuid` v7, low-prefix ids | 257 | 3.48 | 46.2 | 39.5 | 8.9 |

Leaf density per store, end of run (leaf pages in brackets):

| Store | s0 | s1 | s3n | s3low |
|---|---|---|---|---|
| version store (33,001 rows) | 66.5% (370) | 63.3% (232) | 50.6% (292) | 50.6% (292) |
| `workspace://SpacesStore` (11,727 rows) | 52.1% (169) | 50.6% (103) | 41.1% (128) | 39.8% (132) |

`SpacesStore` density by phase: after create 72.5 / 68.6 / 53.6 / 48.2%, after versions 66.8 / 63.8 / 56.4 / 53.0%, before delete 52.1 / 50.6 / 41.1 / 39.8% (s0 / s1 / s3n / s3low). The archive store ends with 1,002 rows and 29% to 31% density in all variants (too small to read anything from).

- **v7 is worse than native `uuid` v4 in this shape**: the `store_id` index is 25% larger (3.45 to 3.48 against 2.77 MiB); it is still 22% smaller than today (`varchar` v4), because of the narrower column.
- **The low-prefix ids do not help here** (3.48 against 3.45 MiB). The density gain seen with plain creates (90%) is gone: `SpacesStore` is already at 48% to 54% after the create phase.
- **Version store**: 50.6% for v7 from the first phase on, as predicted for a store that is not at the right edge of the index. `uuid` v4 63%, today 66%.
- **Time**: no difference (254 to 266 s). **All `alf_node` indexes** together differ by 2% between variants (38.6 to 40.4 MiB). WAL was not recorded in this test.
- Every run had about 59,500 row updates and none was a HOT update (`tup_hot_upd=0`), for 45,700 rows.
- Mechanism, not isolated: ACS appears to update every new node (aspects, versions, properties) after it was inserted, and each non-HOT update adds an index entry at the old key position. For v7 that is the middle of the range, and PostgreSQL splits those pages 50/50. I did not check this by turning the updates off or reading the split code.
- Limits: 10,000 nodes, small indexes (a few MiB), one thread, no autovacuum control, delete share and update share chosen by me.

### Same shape without updates (control)

Same test with `-Duuidmix.noupdates=true` (`PREFIX=noupd`): no `cm:versionable` aspect, no versions, no property updates; creates, copies (10%) and deletes (10%) remain. 10,000 nodes, 3 interleaved runs per variant, 12,739 `alf_node` rows at the end. Medians, sizes in MiB.

| Variant | `store_id` index | `SpacesStore` density, after create | `SpacesStore` density, end | All `alf_node` indexes | Time s |
|---|---|---|---|---|---|
| s0 today `varchar` v4 | 1.27 | 69.4% | 66.2% | 10.4 | 34 |
| s1 `uuid` v4 | 0.73 | 67.8% | 70.6% | 9.8 | 35 |
| s3n `uuid` v7, fixed ids as they are | 0.95 | 51.0% | 50.3% | 10.0 | 34 |
| s3low `uuid` v7, low-prefix ids | 0.62 | 90.2% | 89.2% | 9.7 | 34 |

- Without the post-insert updates, `uuid` v7 with low-prefix ids is back at 90% density and gives the smallest index (0.62 MiB: -51% against today, -15% against `uuid` v4). The 10% random deletes did not lower it (89.9% before, 89.2% after).
- With the fixed ids left as they are (s3n) it stays at 50%, as in the ladder.
- This supports the explanation for the full shape test: the updates that ACS makes to nodes after inserting them (aspects, versions, properties) are what removes the v7 gain. About 5,000 updates remain here (0 HOT) from other steps; their source was not traced.
- Not isolated further: which update type matters most, and whether ACS could avoid or batch them.

## Verification of the update explanation (two parts)

### A. Plain PostgreSQL, no ACS (`verify-updates/bare.sh`, raw lines `verify-updates/bare-results.txt`)

Table shaped like `alf_node`: unique index `(store_id, uuid)` plus a second index on `txn`, so every update of `txn` is a non-HOT update (0 HOT in all runs). 200,000 rows in batches of 500 (one transaction per batch), PostgreSQL 18.7. Split counts are B-tree `SPLIT_L` + `SPLIT_R` WAL records for that index. One run per row (the same single-session SQL, so no spread was measured). `SPLIT_L` and `SPLIT_R` do not tell right-edge splits from middle splits, so only the total is used.

| Keys | Updates | Index MiB | Leaf density % | Splits |
|---|---|---|---|---|
| v7 | none | 7.8 | 90.0 | 990 |
| v7 | 30% of rows, same transaction | 13.6 | 51.4 | 1,743 |
| v7 | 30%, next transaction | 14.2 | 49.5 | 1,808 |
| v7 | 100%, same transaction | 15.2 | 46.1 | 1,944 |
| v7 | 100%, next transaction | 15.5 | 45.3 | 1,979 |
| v4 | none | 9.5 | 73.6 | 1,213 |
| v4 | 30%, same transaction | 12.5 | 56.2 | 1,592 |
| v4 | 30%, next transaction | 12.5 | 56.1 | 1,597 |
| v4 | 100%, same transaction | 14.0 | 50.1 | 1,789 |
| v4 | 100%, next transaction | 16.5 | 42.4 | 2,112 |
| v7, index fillfactor 70 | 100%, same transaction | 16.8 | 41.8 | 2,145 |
| v4, index fillfactor 70 | 100%, same transaction | 16.6 | 42.3 | 2,120 |

- Non-HOT updates of existing rows raise the number of page splits and bring v7 from 90% to about 50% density. v4 is hurt as well (+31% to +74% index size). With 30% of rows updated, v7 is 9% to 14% larger than v4; with all rows updated they are about equal.
- A lower index fillfactor does not help (bigger indexes).

### B. Through ACS (`verify.sh`, 10,000 nodes, checkpoint every 60 s, fresh PG 18.7 per run)

Update types one at a time. 3 runs per variant for `vfull` and `vnone`, 2 for the others. Medians. `SpacesStore` leaf density and pages at the end of the run; sizes in MiB; splits from the WAL for the `store_id` index; WAL and FPI for the whole run (including deletes).

| Config | Variant | `store_id` index | All indexes | WAL MiB | FPI | Splits | `SpacesStore` density % |
|---|---|---|---|---|---|---|---|
| none | today | 1.26 | 10.4 | 63 | 449 | 149 | 66.2 |
| none | `uuid` v4 | 0.73 | 9.8 | 62 | 432 | 86 | 67.8 |
| none | `uuid` v7 low | 0.62 | 9.7 | 62 | 401 | 73 | 89.2 |
| property updates only | `uuid` v4 | 0.74 | 10.1 | 68 | 440 | 86 | 68.8 |
| property updates only | `uuid` v7 low | 0.60 | 10.0 | 68 | 410 | 71 | 89.2 |
| versionable aspect only | `uuid` v4 | 2.22 | 27.5 | 499 | 10,361 | 274 | 50.0 |
| versionable aspect only | `uuid` v7 low | 2.78 | 28.1 | 492 | 9,266 | 349 | 39.8 |
| aspect + second version | `uuid` v4 | 2.59 | 37.9 | 907 | 29,564 | 322 | 52.2 |
| aspect + second version | `uuid` v7 low | 3.47 | 39.0 | 901 | 28,610 | 438 | 39.6 |
| all updates | today | 4.49 | 40.6 | 967 | 34,808 | 561 | 51.8 |
| all updates | `uuid` v4 | 2.80 | 38.7 | 966 | 38,070 | 349 | 48.4 |
| all updates | `uuid` v7 low | 3.48 | 39.5 | 926 | 31,941 | 438 | 39.5 |

Row updates counted per phase (`tup_upd`, same in every variant): adding `cm:versionable` at creation about 2 per node (20,000 for 10,000 nodes), a second version about 3 per node (30,000), a property update 1 each, a delete about 5 per deleted node (5,100 for 1,000). None was a HOT update.

- **Correction to the earlier explanation:** it is not true that any update after the insert hurts the v7 index in ACS. The 2,000 property updates on older nodes and the 5,100 updates caused by deletes did not change density (89%) or the split count (71 against 73). The updates made while adding the aspect and creating versions did: index 0.62 to 2.78 MiB (v7), 0.73 to 2.22 MiB (`uuid` v4). Why those and not the others is not explained; the plain PostgreSQL test shows updates of old rows hurting, so something in the ACS case (timing, bottom-up index deletion or duplicate merging in the unique index) differs, and I did not test it.
- **`uuid` v4 is hurt by the same updates** (about 3 times larger index with the aspect). v7 ends 25% to 34% larger than `uuid` v4 in the configs with the aspect, but both are far above the no-update case.
- **What v7 keeps in this shape:** WAL 4% lower than today and than `uuid` v4 (926 against 966 and 967 MiB), FPI 8% lower than today and 16% lower than `uuid` v4. The 25% WAL gain of the plain-create test is mostly gone. Index size is worse than `uuid` v4. Time is unchanged. Not measured here: cache and disk behaviour at large size.
- Limits: 10,000 nodes, a few MiB per index, 2 to 3 runs per config. Scale-up not done yet.

## Fixed keys above v7 keys, bare PostgreSQL (how many are enough?)

Bare `postgres:18`, table `(id, store_id, uuid)` with unique index `(store_id, uuid)`. First N fixed keys `ffffffff-0000-0000-0000-...` (sort above all v7 keys), then v7 keys from `uuidv7()` in one INSERT...SELECT. One run per case.

| Fixed keys above | 10,000 v7 rows | 1,000,000 v7 rows |
|---|---|---|
| 0 | 416 KiB, 88.8% | 38.7 MiB, 90.1% |
| 1, 2, 3, 5, 8, 16, 20 | not run | 38.8 MiB, 90.1% |
| 24, 28, 30, 32 | 32: 728 KiB, 50.2% | 69.6 MiB, 50.3% |
| 32 below (`00000000-...`) | 416 KiB, 89.0% | 38.8 MiB, 90.1% |

A single fixed key above does not hurt; 24 or more do, and the same cliff shows at 10,000 and 1,000,000 rows. An earlier statement that one key does the same damage as 32 was wrong.

Explanation (checked with page dumps and a prediction test). A rightmost-page split leaves about 10% of the items on the new right page (a `uuid` index page holds about 226 items, so about 22; a `varchar(36)` page about 136, so about 13). If the fixed keys above are fewer than that, the right page still contains the newest v7 keys and stays the target of new inserts: 90% density. If there are more, the right page holds only fixed keys, new keys go to the left page, which is not rightmost, and splits there are 50/50 (leaf pages dumped with `bt_page_stats`: 204 items per page with 20 keys above, 114 with 24). Prediction from this: `uuid` cliff near 23 to 25, `varchar(36)` near 13 to 15. Measured at 300,000 v7 rows:

| Column | Keys above | Items per full leaf page | Density |
|---|---|---|---|
| `uuid` | 21, 22, 23 | 204 | 90.1% |
| `uuid` | 25 | 213 (half-full pages) | 50.3% |
| `varchar(36)` | 8, 11, 13 | 122 | 89.8% |
| `varchar(36)` | 15, 18 | 109 to 112 | 50.1% |

ACS has 32 fixed ids in `SpacesStore`, so it is past the cliff for both column types. One table shape and one run per case. From reading `nbtsplitloc.c` (PostgreSQL 18), the "split after new item" heuristic for composite indexes should not apply here because these index tuples are wider than it allows. That is my reading of the code and was not tested.

## Realistic data shape at 100,000 nodes (scale-up of item 4)

Same test as the 10,000-node shape test (`UuidMixedShapeLoadTest`, 500 nodes per folder and 100 per batch, `cm:versionable` aspect, second version, 10% copies, 20% property updates, 10% deletes), one thread, 1 run per variant, fresh PostgreSQL 18.7 per run, 2026-12-09. Raw lines in `results-shape.txt` (labels `scale100k-*`), runner `scale.sh` (its 1M part was stopped before it finished and dropped).

| Variant | `store_id` index MiB | Density | Table MiB | All `alf_node` indexes MiB | WAL GiB | Full-page images | Page splits | Run time s |
|---|---|---|---|---|---|---|---|---|
| today (`varchar(36)`, v4) | 41.5 | 64.0% | 94.5 | 389 | 11.2 | 660,911 | 5,301 | 2,805 |
| `uuid` v4 | 25.6 | 61.6% | 83.9 | 375 | 11.0 | 623,649 | 3,269 | 2,836 |
| `uuid` v7, low-prefix ids | 34.3 | 46.2% | 82.7 | 381 | 10.5 | 543,582 | 4,381 | 2,840 |

Rows: 450,919 in `alf_node` in every run. Leaf density per store at the end:

| Store | today | `uuid` v4 | `uuid` v7 low-prefix |
|---|---|---|---|
| version store | 70.0% | 68.0% | 50.6% |
| `SpacesStore` | 60.4% | 52.5% | 38.8% |
| archive store | 21.6% | 31.4% | 31.8% |

Reading:
- The result at 10,000 nodes holds at ten times the size. `uuid` v7 has a 34% larger index than `uuid` v4 (10k: 25%) and is still 17% smaller than today. `SpacesStore` is at 40.4% density right after node creation, so the damage comes from the aspect and version updates, not from the later phases.
- `uuid` v4 against today: index 38% smaller (10k: 38%), table 11% smaller.
- WAL: v7 4% below `uuid` v4 and 6% below today; full-page images 13% and 18% lower. At 10k it was about 4%.
- Table, all `alf_node` indexes together (within 2%) and run time do not separate the variants.
- One run per variant. Run-to-run spread at 10k was a few percent, so the differences in index size are well outside it, but the WAL differences are small.

## Parallel writers at 100,000 nodes (item 5)

Same shape test as the 100k run above, now with `-Duuidmix.threads=8` (every phase on 8 writer threads, one transaction per folder of 500 nodes or per batch of 100) and `-Duuidmix.readers=2` (two threads that look up random known node uuids directly in `alf_node`, bypassing the ACS cache, during the create and version phases and for 30 s after the load). 1 run per variant, 2026-12-10, runner `acs-ladder/parallel.sh`, raw lines in `results-shape.txt` (labels `par8-*`, `UUIDMIX_READS` lines for the lookups).

| Variant | Time s (all phases) | `store_id` index MiB | Density | Table MiB | All `alf_node` indexes MiB | WAL GiB | Full-page images | Page splits |
|---|---|---|---|---|---|---|---|---|
| today (`varchar(36)`, v4) | 902 | 42.4 | 62.7% | 94.7 | 396 | 11.7 | 751,947 | 5,413 |
| `uuid` v4 | 787 | 24.8 | 63.7% | 82.7 | 379 | 11.6 | 725,242 | 3,158 |
| `uuid` v7, low-prefix ids | 790 | 32.8 | 48.3% | 83.0 | 386 | 10.5 | 555,050 | 4,186 |

Index lookups by uuid (2 reader threads, one prepared statement each):

| Variant | During writes: per s / p50 / p99 | After the load: per s / p50 / p99 |
|---|---|---|
| today | 5,066 / 0.35 ms / 1.0 ms | 13,635 / 0.14 ms / 0.19 ms |
| `uuid` v4 | 6,004 / 0.31 ms / 0.68 ms | 13,352 / 0.14 ms / 0.23 ms |
| `uuid` v7 | 5,906 / 0.31 ms / 0.68 ms | 13,863 / 0.14 ms / 0.20 ms |

Reading:
- 8 writers make the run about 3.1x faster than one thread (today: 902 s against 2,805 s).
- Concurrent writers did not make v7 worse: index 32.8 MiB against 34.3 MiB single-threaded, density 48.3% against 46.2%. The update damage stays the dominant effect. Against `uuid` v4 the v7 index is 32% larger.
- WAL: v7 10% below today and 9% below `uuid` v4; full-page images 26% and 23% lower. Single-threaded it was 6% and 4%. One run each, so treat it as a possible modest gain.
- Lookup latency is the same for all three variants. Everything is in cache on this machine, so this says nothing about disk-bound reads.
- Final density per store for v7: `SpacesStore` 45.4%, version store 50.6%, archive store 32.7%.
