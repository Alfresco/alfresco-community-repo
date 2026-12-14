-- Shape of alf_access_control_list (PostgreSQL dialect). Variables: coltype, genexpr, rows, chunk, pct, stage (1 insert, 2 versioning).
\set ON_ERROR_STOP on
\if :{?stage2}
\else
DROP TABLE IF EXISTS alf_access_control_list; DROP SEQUENCE IF EXISTS alf_access_control_list_seq;
CREATE SEQUENCE alf_access_control_list_seq;
CREATE TABLE alf_access_control_list
(
    id INT8 NOT NULL, version INT8 NOT NULL, acl_id :coltype NOT NULL, latest BOOL NOT NULL, acl_version INT8 NOT NULL,
    inherits BOOL NOT NULL, inherits_from INT8, type INT4 NOT NULL, inherited_acl INT8, is_versioned BOOL NOT NULL,
    requires_version BOOL NOT NULL, acl_change_set INT8, PRIMARY KEY (id)
);
CREATE UNIQUE INDEX acl_id ON alf_access_control_list (acl_id, latest, acl_version);
CREATE INDEX idx_alf_acl_inh ON alf_access_control_list (inherits, inherits_from);
CREATE INDEX fk_alf_acl_acs ON alf_access_control_list (acl_change_set);
CREATE INDEX idx_alf_acl_acs ON alf_access_control_list (acl_change_set, id);
-- Stage 1: new ACLs, one transaction per chunk. 1 in 5 has no parent, the others point at a random earlier ACL.
SELECT format($f$INSERT INTO alf_access_control_list
  SELECT g, 1, %s, true, 1, (g %% 5) <> 0, CASE WHEN g %% 5 = 0 THEN NULL ELSE 1 + (random() * g)::int8 END, (g %% 4)::int, -1, true, false, g / 1000 + 1
  FROM generate_series(%s, %s) g$f$, :'genexpr', a, least(a + :chunk - 1, :rows)) FROM generate_series(1, :rows, :chunk) a \gexec
SELECT setval('alf_access_control_list_seq', :rows);
\endif
