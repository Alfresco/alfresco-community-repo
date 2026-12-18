# Changelog fragments

Each pull request adds one file here for each change that a customer can see. The ACS release
in `acs-packaging` assembles these files into the product changelog, under the ACS version
(for example `27.1.0-A.4` or `27.1.0`).

## File name

`<JIRA-KEY>-<slug>.md`, for example `ACS-13428-list-children-total-items-non-admin.md`.
The slug is lowercase kebab case.

## Format

```markdown
---
type: fixed              # added | changed | deprecated | removed | fixed | security
title: One line that a customer understands
issues: [ACS-12345]
audience: public         # public = published; internal = recorded, not published
breaking: false          # optional; true requires a body
---
Optional Markdown body: details, property names, examples, migration steps.
It goes into the release notes file, and the changelog entry links to it.
```

## Rules

- Changes that customers do not need to see (refactoring, tests, CI) use `audience: internal`.
- Revert the fragment together with the code it describes.
