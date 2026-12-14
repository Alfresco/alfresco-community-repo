# Non-UUID node ids ("magic values") in `alf_node.uuid`: read-only findings

2026-12-04. Read-only search of `alfresco-community-repo` and `alfresco-enterprise-repo` (main code and config), plus a query of the database left by the step 0 run (ACS repository bootstrap on PG 18.7). Nothing was changed.

## What is in the database after a plain repository bootstrap

16 of 200,917 nodes have a non-UUID `uuid`, all in `workspace://SpacesStore`:

`APP.DEFAULT`, `AUTH.ALF`, `downloads_container`, `GROUP_ALFRESCO_ADMINISTRATORS`, `GROUP_ALFRESCO_MODEL_ADMINISTRATORS`, `GROUP_ALFRESCO_SEARCH_ADMINISTRATORS`, `GROUP_ALFRESCO_SYSTEM_ADMINISTRATORS`, `GROUP_EMAIL_CONTRIBUTORS`, `GROUP_SITE_ADMINISTRATORS`, `remote_credentials_container`, `rendering_actions_space`, `replication_actions_space`, `solr_facets_root_space`, `syncset_definitions_container`, `tag:tag-root`, `wf-email-html-ftl`.

`shared_link_expiry_actions_space` is also defined in a bootstrap file but was not in this database, so a full install has at least one more.

## Where they are set

- Community, `repository/src/main/resources/alfresco/bootstrap/`: 10 XML files with `<sys:node-uuid>` (authority store, downloads, sync set definitions, tag root, replication, remote credentials, workflow email notification, Solr facets, rendering actions, quick share link expiry).
- Records Management (`amps/ags/rm-community`): `RMDataDictionaryBootstrap.xml` sets many more fixed ids (for example `rm_config_folder`, `rm_event_config`, `records_management_custom_model`, `rm_scripts`, `rm_report_templates`, `rmr_destructionReport`). It is not in the plain repository bootstrap, so these were not in the database above.
- Enterprise: `elasticsearchValidationActionSpace.xml`.

## Where code depends on them as node ids

Hard-coded NodeRefs found (main code only, tests not counted):
- `TaggingService.TAG_ROOT_NODE_REF = new NodeRef("workspace://SpacesStore/tag:tag-root")`: a public constant on a service interface.
- `ElasticsearchCategoryService` builds `new NodeRef(storeRef, "tag:tag-root")`.
- `pickerchildren.get.js` compares a nodeRef to `workspace://SpacesStore/tag:tag-root`.
- `WorkflowNotificationUtils.WF_ASSIGNED_TEMPLATE` builds a NodeRef from `wf-email-html-ftl`.
- Enterprise: `EnterpriseRecordsManagementQueryDAOImpl` has the constant `workspace://SpacesStore/APP.DEFAULT` and looks it up with `nodeDAO.getNodePair(new NodeRef(...))`.

Names that appear in many more files (the `GROUP_*` names, `APP.DEFAULT`, `AUTH.ALF`, `downloads_container` and others) are mostly authority names, zone names or child names, not NodeRef ids. A plain text count would overstate the dependency. I did not check each `GROUP_*` node for any use of its uuid as an id. `AuthorityService.ZONE_APP_DEFAULT` and `ZONE_AUTH_ALFRESCO` are zone names that happen to match the node ids.

Other code that knows ids can be non-UUID: `NotUuidNodeIdRadixHasher` in the virtual folder reference code. Share, REST API and other repositories were not searched.

## Who supplies a UUID instead of letting `newNodeImpl` generate one

`newNodeImpl` generates only when the caller passes none. Callers that pass one, through `ContentModel.PROP_NODE_UUID` in the node properties:
- `ImporterComponent`: from `sys:node-uuid` in imported XML/ACP.
- `CopyServiceImpl`: the target NodeRef is created first with `new NodeRef(store, GUID.generate())` and its id is then passed in (lines 618, 957).
- `ActionServiceImpl`: action and condition ids.
- `VersionServiceImpl`, `Version2ServiceImpl`, `VersionUtil`: version nodes reuse the id of the frozen node.
- `RepoPrimaryManifestProcessorImpl` (transfer): keeps the source node's id.
- RM patches and `RFC822MetadataExtracter`.

## What this means for the ladder

- Step 1 (native `uuid`) needs about 16 community ids replaced for a plain repository, and more for RM and enterprise. The hard-coded NodeRef constants above need the same replacement, and so does any code outside the repositories searched.
- Changing `GUID.generate()` (steps 2 and 3) also changes copies and anything else that pre-creates a NodeRef with it. Version nodes and transfers keep the id of an existing node, so they will carry whatever version that node has.
- DB-side generation would cover only the default path in `newNodeImpl`. Copy, import, actions and versions need the id in Java before the insert, so a DB-side generator could not replace them.

## Recount of non-v7 ids in a plain bootstrap (2026-12-11)

Fresh PostgreSQL 18.7, stock bootstrap, `step2-v7-node-ids-only.patch` applied (so every generated id is v7), `alf_node` of `workspace://SpacesStore` has 1,707 rows:

| Kind | Rows | Sort above the v7 keys? |
|---|---|---|
| v7 (generated) | 1,668 | not applicable |
| non-UUID names (the 16 listed above) | 16 | yes (not hex) |
| legacy v1 UUIDs (for example `05590cd0-607e-11dc-...`, `1e18a751-607e-11dc-...`, `c074eb05-5c57-11dc-...`) | 16 | yes, all 16 start with `05` or higher |
| random v4 (ids from `ActionServiceImpl`) | 7 | yes, all 7 |

So the "32 fixed ids" are 16 non-UUID plus 16 legacy v1 UUIDs; with the 7 random v4 ids, 39 ids sort above the v7 keys. The 7 come from `ActionServiceImpl`, which sets its own ids with `GUID.generate()` (lines 410 to 457, 1007, 1174, 1278), so action nodes created later also keep v4 ids while that method is unchanged. The other stores hold no non-v7 ids. The earlier remark "about 700 rows" in `RESULTS.md` (control section) and the "4 non-UUID ids" in the smoke test of the node-ids-only patch could not be reproduced and are replaced by this count. The patch `step1-native-uuid.patch` maps 17 named ids; the 17th (`shared_link_expiry_actions_space`) is not in a plain bootstrap.
