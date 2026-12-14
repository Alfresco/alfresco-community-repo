#!/usr/bin/env python3
"""Applies the step 1 prototype (native uuid column) to a clean checkout of alfresco-community-repo.
Run from the repo root. Keeps line endings as they are. Safe to run once on a clean tree."""
import glob, re

MAP = {
    "downloads_container": "d37d5ee4-1554-59cc-a92d-77427f093f0a",
    "syncset_definitions_container": "7e3a183a-8182-59ef-9e7a-23b09d7d1e56",
    "replication_actions_space": "4fb12c43-49ca-5f72-bf73-cf4477aaaba1",
    "solr_facets_root_space": "a793149e-d6f4-50cf-b54b-f508a68406c9",
    "tag:tag-root": "491ccae4-5283-554b-befb-3321c6f5c24e",
    "GROUP_ALFRESCO_ADMINISTRATORS": "d58f6e1a-c8fc-59d5-bec8-0800c1c857a6",
    "GROUP_EMAIL_CONTRIBUTORS": "5a54b08e-e3c8-5bbc-8cd8-e50ada867892",
    "GROUP_SITE_ADMINISTRATORS": "8e400495-4101-5d33-a8a5-5eb5330c6100",
    "GROUP_ALFRESCO_SEARCH_ADMINISTRATORS": "0894da4b-beb5-5ad9-a286-90c0ca943080",
    "GROUP_ALFRESCO_MODEL_ADMINISTRATORS": "b37a9e3f-6c4f-5757-a0d4-5076823e8ebb",
    "GROUP_ALFRESCO_SYSTEM_ADMINISTRATORS": "2f9441f1-6a74-54d4-9bf4-228a4cfb9709",
    "AUTH.ALF": "a21e7457-3653-5829-bc94-04ad170156fa",
    "APP.DEFAULT": "994b8253-fe4f-5828-835c-d18227f6b5fa",
    "rendering_actions_space": "dfa5e95f-5aed-5413-bb60-64639156cc10",
    "remote_credentials_container": "f6b6dab4-0259-5d94-9289-e2ece6cca757",
    "shared_link_expiry_actions_space": "68fadb12-bd01-5610-9537-53779cd459f5",
    "wf-email-html-ftl": "f998f91f-02e7-58cc-8a70-6622618263b4"
}

def rw(path, fn):
    with open(path, newline='') as f:
        s = f.read()
    n = fn(s)
    assert n != s, path
    with open(path, 'w', newline='') as f:
        f.write(n)
    print('edited', path)

def sub1(a, b):
    def fn(s):
        assert s.count(a) == 1, (a, s.count(a))
        return s.replace(a, b)
    return fn

DB = 'repository/src/main/resources/alfresco/dbscripts/create/org.alfresco.repo.domain.dialect.PostgreSQLDialect/'
rw(DB + 'AlfrescoCreate-RepoTables.sql', sub1('    uuid VARCHAR(36) NOT NULL', '    uuid UUID NOT NULL'))
rw(DB + 'Schema-Reference-ALF.xml', lambda s: re.sub(r'(<column name="uuid" order="4">\s*<type>)varchar\(36\)(</type>)', r'\1uuid\2', s, count=1))

for f in glob.glob('repository/src/main/resources/alfresco/bootstrap/**/*.xml', recursive=True):
    with open(f, newline='') as fh:
        s = fh.read()
    if 'sys:node-uuid' not in s:
        continue
    n = re.sub(r'<sys:node-uuid>([^<]+)</sys:node-uuid>',
               lambda m: '<sys:node-uuid>%s</sys:node-uuid>' % MAP.get(m.group(1), m.group(1)), s)
    if n != s:
        with open(f, 'w', newline='') as fh:
            fh.write(n)
        print('edited', f)

tag, wf = MAP['tag:tag-root'], MAP['wf-email-html-ftl']
rw('repository/src/main/java/org/alfresco/service/cmr/tagging/TaggingService.java', sub1('workspace://SpacesStore/tag:tag-root', 'workspace://SpacesStore/' + tag))
rw('repository/src/main/java/org/alfresco/repo/search/impl/elasticsearch/ElasticsearchCategoryService.java', sub1('new NodeRef(storeRef, "tag:tag-root")', 'new NodeRef(storeRef, "' + tag + '")'))
rw('remote-api/src/main/resources/alfresco/templates/webscripts/org/alfresco/repository/forms/pickerchildren.get.js', sub1('workspace://SpacesStore/tag:tag-root', 'workspace://SpacesStore/' + tag))
rw('repository/src/main/java/org/alfresco/repo/workflow/WorkflowNotificationUtils.java', sub1('"wf-email-html-ftl"', '"' + wf + '"'))
for p, name in [('repository/src/main/java/org/alfresco/repo/rendition/RenditionDefinitionPersisterImpl.java', 'rendering_actions_space'),
                ('repository/src/main/java/org/alfresco/repo/replication/ReplicationDefinitionPersisterImpl.java', 'replication_actions_space'),
                ('repository/src/main/java/org/alfresco/repo/quickshare/QuickShareLinkExpiryActionPersisterImpl.java', 'shared_link_expiry_actions_space')]:
    rw(p, sub1('"' + name + '"', '"' + MAP[name] + '"'))
