# Step 1 change log: native `uuid` column, v4, no other change

2026-12-04. Local branch `poc/ACS-13556-uuidv7-ladder` of `alfresco-community-repo` (uncommitted). Goal of the step: find out what it takes to store node ids in a native PostgreSQL `uuid` column, and measure it. Everything below was needed to get ACS to bootstrap and create nodes (`UuidNodeCreationLoadTest`) on PG 18.7.

## Changes made (19 files, none of them tests)

**Schema (2 files)**
- `AlfrescoCreate-RepoTables.sql` (PostgreSQL): `uuid VARCHAR(36) NOT NULL` became `uuid UUID NOT NULL`.
- `Schema-Reference-ALF.xml` (PostgreSQL): `alf_node.uuid` type `varchar(36)` became `uuid`.

**JDBC URL**: `?stringtype=unspecified` added to `db.url` (the test run passes it with `-Ddb.url`). With it, string parameters bound by MyBatis are sent untyped, so `uuid = ?` works without cast changes in the SQL maps. I did not test the run without it.

**Bootstrap XML (10 files)**, `repository/src/main/resources/alfresco/bootstrap/`: each non-UUID `<sys:node-uuid>` replaced with a fixed UUID (UUIDv5 of the old name, so the mapping is reproducible):

| Old id | New id |
|---|---|
| `APP.DEFAULT` | `994b8253-fe4f-5828-835c-d18227f6b5fa` |
| `AUTH.ALF` | `a21e7457-3653-5829-bc94-04ad170156fa` |
| `GROUP_ALFRESCO_ADMINISTRATORS` | `d58f6e1a-c8fc-59d5-bec8-0800c1c857a6` |
| `GROUP_ALFRESCO_MODEL_ADMINISTRATORS` | `b37a9e3f-6c4f-5757-a0d4-5076823e8ebb` |
| `GROUP_ALFRESCO_SEARCH_ADMINISTRATORS` | `0894da4b-beb5-5ad9-a286-90c0ca943080` |
| `GROUP_ALFRESCO_SYSTEM_ADMINISTRATORS` | `2f9441f1-6a74-54d4-9bf4-228a4cfb9709` |
| `GROUP_EMAIL_CONTRIBUTORS` | `5a54b08e-e3c8-5bbc-8cd8-e50ada867892` |
| `GROUP_SITE_ADMINISTRATORS` | `8e400495-4101-5d33-a8a5-5eb5330c6100` |
| `downloads_container` | `d37d5ee4-1554-59cc-a92d-77427f093f0a` |
| `remote_credentials_container` | `f6b6dab4-0259-5d94-9289-e2ece6cca757` |
| `rendering_actions_space` | `dfa5e95f-5aed-5413-bb60-64639156cc10` |
| `replication_actions_space` | `4fb12c43-49ca-5f72-bf73-cf4477aaaba1` |
| `shared_link_expiry_actions_space` | `68fadb12-bd01-5610-9537-53779cd459f5` |
| `solr_facets_root_space` | `a793149e-d6f4-50cf-b54b-f508a68406c9` |
| `syncset_definitions_container` | `7e3a183a-8182-59ef-9e7a-23b09d7d1e56` |
| `tag:tag-root` | `491ccae4-5283-554b-befb-3321c6f5c24e` |
| `wf-email-html-ftl` | `f998f91f-02e7-58cc-8a70-6622618263b4` |

**Hard-coded NodeRefs (7 files)**: the same ids replaced where code builds a NodeRef from them:
- `TaggingService.TAG_ROOT_NODE_REF` (public constant), `ElasticsearchCategoryService`, `pickerchildren.get.js` (all `tag:tag-root`)
- `WorkflowNotificationUtils` (`wf-email-html-ftl`)
- `RenditionDefinitionPersisterImpl`, `ReplicationDefinitionPersisterImpl`, `QuickShareLinkExpiryActionPersisterImpl`

## Found but not changed (not exercised by this test)

- Records Management (`amps/ags/rm-community`): `RMDataDictionaryBootstrap.xml` sets 12 fixed ids, and about 20 hard-coded NodeRefs use them (`RecordsManagementNotificationHelper`, `RecordsManagementAdminBase`, `RecordAspect`, `FilePlanComponentAspect`, `RecordsManagementEventServiceImpl`, `CustomEmailMappingServiceImpl`, `DeclarativeReportGenerator`, patches v21, v22, v32, and two script classes).
- Enterprise: `elasticsearchValidationActionSpace.xml` (`es_validation_action_space`), and `EnterpriseRecordsManagementQueryDAOImpl` (`APP.DEFAULT`, a fixed NodeRef).
- Upgrade script `upgrade/4.1/.../NodeDeleted.sql` creates a `varchar(36)` uuid column. It is only for old upgrades and was not touched.
- Existing databases: a `varchar` column holding non-UUID values cannot be converted to `uuid` in place. The 16 ids above exist in every installation.

## Behaviour change to be aware of

Any lookup by an id that is not in UUID form (a REST path, a URL, a script, or a user-typed NodeRef) now reaches the database with a value `uuid` cannot parse, and PostgreSQL raises `invalid input syntax for type uuid` instead of returning "not found". Seen during the PoC when code looked up `rendering_actions_space`. The same applies to case: a `uuid` column returns the canonical lowercase form. Not tested through REST.

## Not yet checked

SQL maps that compare or concatenate the uuid column with other text columns, `LIKE` on uuid, and the cost of the `uuid` to string conversion on reads. Only the code paths of bootstrap and node creation were exercised.
