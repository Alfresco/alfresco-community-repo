# Changelog fragments

Each pull request adds one file here for each change that belongs in the changelog. When a version
of ACS is released, `acs-packaging` and `acs-community-packaging` build the product changelog from
these files.

The full format specification, including all fields and their rules, is in the
[check-changelog-fragments README](https://github.com/Alfresco/alfresco-build-tools/blob/master/.github/actions/check-changelog-fragments/README.md).

## File name

`<JIRA-KEY>-<slug>.md`, for example `ACS-13428-list-children-total-items-non-admin.md`.
The slug is lowercase kebab case.

## Format

```markdown
---
type: fixed              # added | changed | deprecated | removed | fixed | security
audience: public         # public = published; internal = recorded, not published
related: [MNT-24567]     # optional; other Jira keys, never empty
breaking: false          # optional; true requires a description, required for type removed
---
Folder listings return the correct totalItems for non-admin users

Optional description after the title: details, property names, examples, migration steps.
```

The title is the first line after the front matter. It becomes the changelog entry, so write it as one
complete sentence.

## Rules

- Changes that do not belong in the published changelog (refactoring, tests, CI) use `audience: internal`.
- If a pull request needs no record at all, add the `no-changelog` label instead.
- Revert the fragment together with the code it describes.
