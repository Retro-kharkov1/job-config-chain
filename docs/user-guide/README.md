# User guide

[Guide home](../README.md) · [Getting started](../getting-started/README.md) · [Concepts](../concepts/README.md)

A tour of the plugin's screens. Both screens require the **Administer** permission.

| Page | Content |
|---|---|
| [Manage Jenkins pages](manage-jenkins-pages.md) | The global Config Chains list and the New Config Set form. |
| [Config Set editor](config-set-editor.md) | Editing and saving a common Config Set. |
| [Secrets manifest](secrets-manifest.md) | Binding secret paths to Jenkins credentials. |
| [Job page](job-page.md) | A job's own base chain and override. |
| [Version history, compare and rollback](version-history-and-compare.md) | Activate, compare and load versions. |
| [Merge preview](merge-preview.md) | The live three-panel RFC 7396 preview. |
| [Generate Template](generate-template.md) | The paste-ready tokenized template. |
| [Delete, restore and purge](delete-restore-purge.md) | Delete a Config Set, find and restore it, or purge it permanently. |

## Processes and their screenshots

Each process links to the page that explains it and to the screenshots that show it. Positive cases are the
normal path; negative cases are what the screen shows when something is refused or cannot be done.

| Process | How-to | Positive screenshots | Negative screenshots |
|---|---|---|---|
| Chain resolution: base, override, effective | [Merge preview](merge-preview.md), [Job page](job-page.md) | [merge preview](merge-preview.png), [job page editor](job-page-editor.png), [expanded base row](../concepts/base-chain-expanded-row.png) | [array replaces base array](../concepts/array-override-replaces-base-array.png) |
| Base editing and versioning | [Config Set editor](config-set-editor.md), [Manage Jenkins pages](manage-jenkins-pages.md) | [global list](global-config-sets-list.png), [editor](config-set-editor.png) | [invalid JSON rejected](config-set-editor-invalid-syntax-rejected.png) |
| Activate, compare, roll back a version | [Version history, compare and rollback](version-history-and-compare.md) | [compare mode](compare-mode.png), [version history after rollback](version-history-after-rollback.png) | none |
| Override (the job's own base chain and override) | [Job page](job-page.md) | [sidebar link](job-page-sidebar-config-chains-link.png), [job page editor](job-page-editor.png) | [access denied for a non-admin](job-page-access-denied-non-admin.png), [sidebar without the link](job-page-sidebar-non-admin.png) |
| Secrets binding | [Secrets manifest](secrets-manifest.md) | [populated manifest](secrets-manifest-populated.png) | none |
| Generate (paste-ready template) | [Generate Template](generate-template.md) | [template output](generate-template-output.png) | [disabled without an active version](generate-template-disabled-no-active-version.png) |
| Validate (drift check) | [Drift outcomes](../use-cases/drift-outcomes.md) | [orphaned key, warning only](../use-cases/orphaned-key-warning-console.png) | [unresolved token fails the build](../pipeline/validation-failure-console.png) |
| Substitute (deploy time) | [Substitution](../pipeline/substitution.md) | [substitution with a warning](../pipeline/outside-workspace-warning-console.png) | [missing credential](../pipeline/missing-credential-console.png) |
| Redeploy replays the exact config | [Build pinning](../use-cases/build-pinning.md) | [byte-identical replay](../use-cases/rebuild-redeploy-console.png), [build list](../use-cases/matrix-demo-build-list.png) | none |
| Delete, restore and purge a Config Set | [Delete, restore and purge](delete-restore-purge.md) | [delete button](delete-set-button.png), [list after delete](list-after-delete.png), [deleted set](deleted-set-restore-and-purge.png), [purge prompt](purge-confirmation-prompt.png), [list after purge](list-after-purge.png) | none |
