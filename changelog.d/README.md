# Changelog fragments

Each pull request adds one file here for each change that belongs in the changelog. When a version
of ACS is released, `acs-packaging` and `acs-community-packaging` build the product changelog from
these files.

## File name

`<JIRA-KEY>-<slug>.md`, for example `ACS-13428-list-children-total-items-non-admin.md`.
The slug is lowercase kebab case.

## Format

```markdown
---
type: fixed              # added | changed | deprecated | removed | fixed | security
title: One line that describes the change to a reader of the changelog
issues: [ACS-12345]
audience: public         # public = published; internal = recorded, not published
breaking: false          # optional; true requires a body
---
Optional Markdown body: details, property names, examples, migration steps.
It goes into the release notes file, and the changelog entry links to it.
```

## Rules

- Changes that do not belong in the published changelog (refactoring, tests, CI) use `audience: internal`.
- Revert the fragment together with the code it describes.
