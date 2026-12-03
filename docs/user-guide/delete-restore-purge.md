# Delete, restore and purge a Config Set

[User guide](README.md) · [Manage Jenkins pages](manage-jenkins-pages.md) · [Config Set editor](config-set-editor.md)

A global (common) Config Set can be deleted, restored or purged from its editor page. Deleting keeps the
Config Set and its full version history. Restoring brings it back whole. Purging destroys its versions
permanently and frees its name for reuse. Both the list and the editor require the **Administer** permission.

| Action | Where | Result |
|---|---|---|
| Delete | The Config Set's editor page, **Delete** button in the header | The set leaves the list; a banner names it as deleted. |
| Show deleted | The global list, the **Show deleted (N)** checkbox | Deleted sets appear in the list again. |
| Restore | The deleted set's page, **Restore** button | The set returns with its history and can be changed again. |
| Purge | The deleted set's page, **Delete permanently** button, then the confirmation | The set and all its versions are removed for good. |

## Delete a Config Set

1. Open **Manage Jenkins -> Config Chains** and click the Config Set's name. The list is shown in
   [Manage Jenkins pages](manage-jenkins-pages.md).
2. Click **Delete** in the header of the set's page.

![The header of a Config Set page with the Delete button](delete-set-button.png)
*The Delete button sits in the header, next to the set's name.*

3. The list reports the deletion in a banner, and the set is no longer listed.

![The global list after a Config Set was deleted, with the banner and the Show deleted checkbox](list-after-delete.png)
*After a delete, the list shows the banner and the **Show deleted (1)** checkbox.*

## Find and open a deleted Config Set

1. On the global list, tick **Show deleted (N)**. The deleted sets are listed.

![The global list with Show deleted ticked, showing the deleted row with its Restore and Purge buttons](list-show-deleted-ticked.png)
*With **Show deleted** ticked, each deleted set shows its own **Restore** and **Purge** buttons on its row.*

2. Click the deleted set's name. Its page shows a banner: the set was deleted, its history is kept until it is
   permanently deleted, and it must be restored before it can be changed.

![The page of a deleted Config Set with the Restore and Delete permanently buttons](deleted-set-restore-and-purge.png)
*A deleted set shows **Restore** and **Delete permanently** in its header and the banner above its content.*

## Restore a Config Set

1. Open the deleted set as described above.
2. Click **Restore**. The set returns to the list with its full version history and can be changed again.

![The page of a restored Config Set: the Delete button is back and the version history is kept](restore-result.png)
*After a restore the set is live again: **Delete** is back in the header and its earlier versions are still listed.*

## Purge a Config Set (permanent)

Purging cannot be undone. It destroys every version of the set, and the set's name becomes free to use again.

1. Open the deleted set and click **Delete permanently**.
2. The confirmation dialog names the set and states how many versions will be destroyed. Type the set's name
   exactly as shown to confirm, then click **Delete permanently** in the dialog.

![The confirmation dialog for permanent deletion, asking for the Config Set's name](purge-confirmation-prompt.png)
*The dialog warns that the versions are destroyed and cannot be undone, and asks for the name to be typed.*

If the name you type does not match the Config Set's name, the **Delete permanently** button in the dialog stays
disabled. Nothing is purged until the name matches exactly.

![The purge dialog with a wrong name typed: the Delete permanently button in the dialog is disabled](purge-name-mismatch.png)
*A name that does not match keeps the confirm button disabled.*

3. After the purge the set is gone from the list, and no deleted sets remain, so the **Show deleted** checkbox
   is no longer shown.

![The global list after a permanent purge: the purged set is no longer listed](list-after-purge.png)
*After a purge the set is gone from the list and the name can be used for a new Config Set.*

## What you cannot do

- **Change a deleted set.** Its editor shows the banner "Restore it to make changes." Restore the set first.
- **Undo a purge.** A purged set and its versions are removed for good. Download the content you may need
  before you purge.

## Related

- [Version history, compare and rollback](version-history-and-compare.md): how versions are activated.
- [Concepts: Config Sets and versions](../concepts/config-sets-and-versions.md).
