# ACL table (`alf_access_control_list`) test: varchar vs uuid v4 vs uuid v7

2026-12-10. Bare PostgreSQL 18.7 (`postgres:18`, same image digest as the ACS ladder), own container per run (4 GB memory limit, `shared_buffers=512MB`, `max_wal_size=8GB`, autovacuum off), no ACS. Scripts: `acl.sh`, `acl.sql`, `acl2.sql`, `matrix.sh`, `matrix20m.sh`. Raw lines: `results.txt`. One run per case.

## Why this table

`alf_access_control_list.acl_id` is `varchar(36)` with the unique index `acl_id (acl_id, latest, acl_version)`, filled with `GUID.generate()` (`AclDAOImpl`). MNT-26068 reports one ACL change set with 21.8M ACLs, so this table can be very large. `alf_acl_member` (the other big ACL table) holds only bigint ids.

A permission change on a versioned ACL does not edit the row (`AclDAOImpl`, around line 530): it inserts a new row with the same `acl_id` and `acl_version + 1` and sets `latest = false` on the old one. That new row and the changed `latest` value land next to the old `acl_id` in the index, not at its right edge.

## What the test does

Table and the five indexes as in `AlfrescoCreate-RepoTables.sql` (PostgreSQL dialect), without the foreign key to the change set table.
1. **Insert:** N new ACLs, 10,000 rows per transaction. 1 in 5 has no parent, the others point to a random earlier ACL; 1,000 ACLs per change set.
2. **Versioning:** 20% of the ACLs, in random order, 5,000 per transaction: new row with the same `acl_id`, `acl_version + 1`, `latest = true`; the old row gets `latest = false` and `version + 1`.
Sizes are read after `VACUUM` and `CHECKPOINT`. WAL is per stage.

The 20% share is an assumption. It is not known how many rows of a real ACL change set are new ACLs and how many are new versions.

## 1M ACLs (before and after versioning 200,000 of them)

| | `varchar` (today) | `uuid` v4 | `uuid` v7 |
|---|---|---|---|
| Insert time | 7.0 s | 5.8 s | 4.7 s |
| `acl_id` index / density after insert | 83.6 MiB / 70.0% | 62.4 MiB / 68.3% | 47.3 MiB / 89.9% |
| WAL after insert | 581 MiB | 539 MiB | 515 MiB |
| `acl_id` index / density after versioning | 118.7 MiB / 59.4% | 84.9 MiB / 60.2% | 94.6 MiB / 54.1% |
| All indexes after versioning | 219.1 MiB | 185.5 MiB | 195.2 MiB |
| Table after versioning | 165.5 MiB | 145.6 MiB | 145.6 MiB |

Time grows linearly from 200k to 1M rows (insert 1.0 to 1.3 s at 200k).

## 20M ACLs (the size of the MNT-26068 change set), then 4M new versions

| | `varchar` (today) | `uuid` v4 | `uuid` v7 |
|---|---|---|---|
| Insert time | 352 s | 276 s | 111 s |
| `acl_id` index / density after insert | 1,678 MiB / 69.8% | 1,222 MiB / 69.7% | 946 MiB / 89.9% |
| All indexes / table after insert | 3,360 / 2,660 MiB | 2,902 / 2,367 MiB | 2,625 / 2,367 MiB |
| WAL after insert | 17.0 GiB | 14.2 GiB | 12.4 GiB |
| Versioning time (4M new versions) | 1,575 s | 1,796 s | 2,354 s |
| `acl_id` index / density after versioning | 2,359 MiB / 59.7% | 1,730 MiB / 59.2% | 1,892 MiB / 54.1% |
| All indexes after versioning | 4,346 MiB | 3,716 MiB | 3,878 MiB |
| Table after versioning | 3,276 MiB | 2,880 MiB | 2,880 MiB |
| WAL after versioning | 72.4 GiB | 62.2 GiB | 61.2 GiB |
| Total time | 1,927 s | 2,072 s | 2,465 s |

Reading:
- Insert-only: v7 is the clear winner. Insert time is 2.5x faster than `uuid` v4 and 3.2x faster than today; the `acl_id` index is 23% smaller than `uuid` v4 and 44% smaller than today; WAL is 13% and 27% lower. This is the first place where v7 shows a speed gain, because the index no longer fits in the 512 MB buffer and `uuid` v4's random inserts cost real I/O.
- The native `uuid` column alone: index 27% smaller, table 11% smaller, insert 22% faster, WAL 16% lower than today.
- After versioning 20% of the ACLs the picture reverses. The v7 index is packed full after the insert, so every version entry that lands in the middle splits a full page. v7 density falls to 54.1% (the same value at 20k, 1M and 20M rows); `uuid` v4 starts at about 70% and ends at about 59%. The v7 index ends 9% larger than `uuid` v4 and is still 20% smaller than today. The whole `acl_id` index is 20% smaller than today with v7 and 27% smaller with `uuid` v4.
- Versioning is much more expensive at 20M than at 1M: 4M new versions took 26 to 39 minutes (about 2,000 to 2,500 versions per second against about 42,000 per second at 1M) and wrote about 50 GiB of WAL. The updates touch random pages of a 2.4 GB table and 2.6 GB of indexes with 512 MB of buffer, so the stage is I/O bound.
- The order of versioning times (`varchar` fastest, v7 slowest) is not what the index sizes alone would predict, and the stage is I/O bound with one run per variant. Treat the 20% to 40% differences in versioning time as indicative.
- Whole sequence: `varchar` 1,927 s, `uuid` v4 2,072 s, `uuid` v7 2,465 s. How v7 compares depends on the share of ACLs that get a new version: with fewer, its insert advantage dominates; with more, `uuid` v4 gains.

## Not covered
- The real mix of new ACLs and new versions in an ACS change set, and whether a 21.8M change set is mostly new ACLs.
- The foreign key to `alf_acl_change_set`, concurrent writers, and reads of ACLs by `acl_id`.
- The code change in ACS: `acl_id` is read and written as a string in `AclDAOImpl` and the Solr tracker API path was not checked.
- Single runs; the 20M numbers have I/O noise.
