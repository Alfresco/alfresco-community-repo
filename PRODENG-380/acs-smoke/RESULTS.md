# ACS schema smoke test: v4 vs v7 on PG 18.7

2026-12-02/03. Real ACS schema (`alfresco-dump.sql`) on `postgres:18`, seeded by the `alfresco-performance` population tool (branch `poc/uuidv7-switch` of `alfresco-performance`, build steps in `../HOWTO.md`) or by SQL. 200,000 nodes per phase. The dump holds about 1,100 old v4 nodes. Only the `(store_id, uuid)` index `store_id` is reported.

## 1. Tool seeding, first attempt (16 workers)

| | v4 | v7 |
|---|---|---|
| `store_id` index | 17 MB | 21 MB |
| Leaf density / fragmentation | 68.9% / 49.6% | 56.1% / 13.8% |

v7 looked worse than v4. Cause: the tool uses 16 metadata workers. Each generates UUIDs, then writes its batch of 2,048 later, so batches reach the index out of order. The keys are no longer monotonic.

## 2. Control: v7 above all existing keys, 1 worker

| | v7, 1 worker |
|---|---|
| `store_id` index | 13.8 MB (v4: about 18 MB) |
| Leaf density / fragmentation | 89.8% / 0% |

This matches the bare benchmark (90% / 0%). One run. With 16 workers the same control gave 63% to 67% density (3 runs, 16.6% to 22.3% fragmentation). So v7 only helps if rows reach the index in key order. A multi-threaded writer can lose most of the gain.

A 3-repetition set of "mixed" runs through the tool is invalid: the tool hangs on a second run against a database that already holds about 200k nodes under `company_home`, so the second phase added nothing.

## 3. Mixed case (upgrade-like): 200k v4 nodes, then 200k more rows by one SQL session

Second phase: `INSERT ... SELECT` copying `alf_node` rows with a new UUID, one session, from copies of the same seeded database. 3 repetitions each, very stable.

| Second phase | Insert s | WAL MB | `store_id` index | Leaf density | Fragmentation |
|---|---|---|---|---|---|
| v4 (`gen_random_uuid()::text`) | 6.6 to 6.8 | 363 | 35.5 MB | 69.5% | 49.5% |
| v7 (`uuidv7()::text`) | 6.6 to 6.7 | 354 | 42.6 MB | 58.3% | 20.8% |

On a table that already has v4 rows, v7 gives a 20% larger index, lower density, less fragmentation, 2.5% less WAL and the same insert time. Together with sections 1 and 2: v7 gives the bare-benchmark gain only when the table has no v4 keys above the new ones and rows arrive in order.

Likely mechanism (not isolated): v7 keys start with `01a2...`, so they land in the middle of the existing random key range, not on the rightmost leaf. PostgreSQL then does not use its fast right-edge split, and pages stay about half full. The v4 rows are spread everywhere, so this applies to any upgraded database.

## 4. REINDEX after the switch

Same seeded database as section 3, `reindex.sh`, 3 repetitions (results identical across repetitions). Steps: A = add 200k rows, B = `REINDEX INDEX store_id`, C = add another 200k rows.

| Step | v4: index / density / fragmentation | v7: index / density / fragmentation |
|---|---|---|
| A, after first insert | 35.5 MB / 69.5% / 49.5% | 42.6 MB / 58.3% / 20.8% |
| B, after `REINDEX` | 27.2 MB / 90.5% / 0% | 27.2 MB / 90.5% / 0% |
| C, after second insert | 54.5 MB / 68.0% / 50.0% | 52.1 MB / 71.3% / 0.02% |

- `REINDEX` fixes the v7 index (58% to 90% density), but it does the same for v4. The rebuilt indexes are identical in size, because a rebuild sorts the keys and packs the pages whatever the key type.
- After another 200k rows, v7 is only 4% smaller than v4 (52.1 vs 54.5 MB). Mechanism not checked: the v7 keys still go into the middle of the key range, between old v4 keys.
- So in this setup, on a database that already holds v4 data, a REINDEX is a reset and not a lasting fix, and v7 keeps only a small size advantage over v4 afterwards.

## 5. Long mixed run (`long.sh`): 200k v4 base, then 20 rounds of 200k rows (4M added)

One run per arm, `varchar(36)` column (today's ACS schema), rows added by one SQL session, index measured after each round. `*_reindex` arms run `REINDEX INDEX store_id` after rounds 5, 10, 15, 20. Raw data: `long.csv`.

**No REINDEX**

| Round | v4 index / density | v7 index / density |
|---|---|---|
| 1 | 33.9 MB / 70% | 40.6 MB / 58% |
| 5 | 103 MB / 69% | 135 MB / 53% |
| 10 | 187 MB / 69% | 254 MB / 51% |
| 20 | 355 MB / 69% | 490 MB / 51% |

- v7 stays worse and the gap grows: +38% at round 20. v4 grows 16.8 MB per round, v7 23.7 MB per round (rounds 10 to 20).
- v7 density keeps falling towards about 50% (58, 53, 51%). v4 stays at 69%.
- So the earlier idea that v7 would settle at a better density once the new keys outnumber the old v4 ones is not supported: the penalty persists at a ratio of 20 new rows per old row. Cause not isolated; a density near 50% fits pages that split in half and are then never refilled, since every later v7 key is larger.

**With REINDEX every 5 rounds**

| Round | v4_reindex | v7_reindex |
|---|---|---|
| 5 (before / after REINDEX) | 103 MB / 78 MB | 135 MB / 78 MB |
| 6 | 152 MB (54%) | 101 MB (81%) |
| 10 (before / after) | 157 MB / 143 MB | 196 MB / 143 MB |
| 12 | 282 MB (54%) | 190 MB (80%) |
| 15 (before / after) | 285 MB / 207 MB | 261 MB / 207 MB |
| 20 (before / after) | 414 MB / 272 MB | 326 MB / 272 MB |

- Both arms end at the same size right after a REINDEX (same rows, same key width).
- Between rebuilds the v4 index swings: the first round after a REINDEX adds about 74 MB (every page splits), then it flattens. v7 grows evenly (about 24 MB per round) and does not jump.
- Mean index size over the 20 rounds: v4_reindex 213 MB, v7_reindex 182 MB. Peak: 414 MB vs 326 MB. In single rounds v7 was larger too (round 10: 196 vs 157 MB). With only four reindex points this is a small sample: read it as "comparable, v7 smoother", not as a gain.
- REINDEX took 1 to 4.5 s per run at these sizes.

**Insert time:** 7.3 s average per 200k rows for v7 against 8.4 s for v4 (about 13% less), in cache, one session. Same direction as the bare benchmark.

**Reading**
- Without maintenance, v7 on top of an existing v4 table costs a larger index (+38% after 4M rows) and the cost keeps growing.
- With a periodic REINDEX, v7 is comparable to v4 and on average slightly smaller here.
- A mixed v7/v4 table is not a steady state that holds by itself: it needs the same maintenance as v4, and it needs it sooner.

## Limits

- Small data (200k nodes, indexes of tens of MB), all in cache. Insert times here say nothing about disk-bound behaviour.
- The second phase in section 3 is a bulk SQL insert on one session, not the ACS insert path.
- Section 2 is one run. Section 1 shows the 16-worker control had run-to-run spread of density 63% to 67%.
- `uuidv7()` in SQL and the Java v7 in the tool produce the same layout (timestamp prefix), but were not compared head to head.
- Index sizes are after `VACUUM`. `REINDEX` was tried only in section 4.

## Open points

- Why does v7 density fall to about 50%? Check split behaviour (page-level) on a smaller case.
- REINDEX frequency: five-round steps only; no other interval tried. One run per arm.
- Effect of ACS's own insert path: batch size and concurrency decide how ordered the keys are.
- Variant with a v7 prefix that sorts above old keys is only a test device (`ALF_UUID_V7_OFFSET_MS`), not a production option.

## Files

- `run.sh <4|7> <nodes>`: one tool run, prints sizes.
- `run2.sh <nodes> <phase>...` with `WORKERS=n`: tool phases (`4`, `7`, `7top`).
- `mixed.sh <nodes> <reps>`: section 3. `reindex.sh <nodes> <reps>`: section 4. `long.sh <rows> <rounds> <k>`: section 5 (both need the database seeded by `mixed.sh`).
- Logs: `run-v4-200k.log`, `run-v7-200k.log`, `round2.log` (section 2, invalid mixed rows), `w1.log`, `mixed.log`, `reindex.log`, `long.csv`.
