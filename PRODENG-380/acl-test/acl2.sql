-- Stage 2: a new version for :pct percent of the ACLs, in random order, as AclDAOImpl does:
-- insert a row with the same acl_id and acl_version + 1, set latest = false on the old row.
\set ON_ERROR_STOP on
CREATE TEMP TABLE sel AS SELECT id, row_number() OVER (ORDER BY random()) rn FROM alf_access_control_list WHERE (hashint8(id) & 2147483647) % 100 < :pct;
CREATE INDEX ON sel (rn);
ANALYZE sel;
SELECT format($f$WITH s AS (SELECT a.* FROM alf_access_control_list a JOIN sel ON sel.id = a.id WHERE sel.rn BETWEEN %s AND %s),
  u AS (UPDATE alf_access_control_list o SET latest = false, version = o.version + 1 FROM s WHERE o.id = s.id
        RETURNING s.acl_id, s.acl_version, s.inherits, s.inherits_from, s.type)
  INSERT INTO alf_access_control_list
  SELECT nextval('alf_access_control_list_seq'), 1, acl_id, true, acl_version + 1, inherits, inherits_from, type, -1, true, false, %s FROM u$f$,
  a, a + :chunk - 1, :rows / 1000 + 2 + (a - 1) / :chunk) FROM generate_series(1, (SELECT count(*) FROM sel)::int, :chunk) a \gexec
