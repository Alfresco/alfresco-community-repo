---
type: bugfixed
title: Folder listings return the correct `totalItems` for non-admin users with the default sort
issues: ACS-13428
audience: public
breaking: false
---
Listing the children of a folder with the default sort (folders first, then name), or with no `orderBy`,
could return a wrong `pagination.totalItems` for users who cannot read every child. The database-sorted
listing query counted children before permissions were checked.

That query is now used only for administrators and the System user, who can read every node. All other
users get the standard listing, which checks permissions before it sorts and pages the results.

**New property.** `system.filefolderservice.listChildren.dbSorting.enabled` (default `true`). Set it to
`false` to use the standard listing for every user, administrators included.
