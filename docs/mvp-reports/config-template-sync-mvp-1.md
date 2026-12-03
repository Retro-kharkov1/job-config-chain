# config-template-sync: MVP 1 report

Product: job-config-chain, the Jenkins plugin behind config-template-sync.
Scope of this report: what MVP 1 delivers, the evidence behind it, what is still open, and what moves to MVP 2.

Items marked "(check open)" are built; their test or live check of the stated point is not yet recorded as passed. They are listed under Known limits.

## What MVP 1 delivers

### Configuration sets and versions
- Common and environment configuration sets, each versioned. Saving creates a version; one version is active.
- Activating a version (check open: the switch without a page reload is covered by a test; the activate binding on the page and the Save-and-Activate difference are not).
- Version history, and compare between two versions (check open: click-to-compare and diff mode with the real content).
- Deleting a global configuration set keeps its history. A deleted set can be restored whole, or purged permanently, which frees its name for reuse. Covered by unit and integration tests and by a live run that showed the Delete button and deletion working; a confirmation run is open.
- Common and environment pages share one layout: an accordion for the sections, scrollable tables, and an empty-state message where there is no data (check open: visual layout).

### Editing and validation
- The editor validates JSON, YAML and XML content before save. An invalid document is refused with a message that names the project key, environment, file and count, with a fix hint (check open: the message content is not yet pinned by a test).
- Save and activate show a notification in the standard Jenkins notification bar.
- Generate Template produces paste-ready token JSON from the active version, for the set or for the merged result.
- Monaco editors follow the Jenkins light and dark themes (check open).

### Merged result and base chain
- The merged result recomputes from the editor content.
- A base chain lists the sets a job or environment inherits from. Row reordering is built and tested in a JavaScript engine (check open: the mouse drag gesture).
- Content types are JSON, YAML and XML, with format-aware merging. XML parsing is hardened against external entity attacks.

### Secrets and substitution
- Secrets are bound per configuration set. A secrets manifest lists the registered mappings.
- Substitution in pipeline steps gives byte-identical output on a rebuild from an earlier run.

### Pipeline and job integration
- A job property holds the job's configuration chain. Its form saves and reloads correctly.
- A setup step configures the chain for a pipeline. Version and base resolution controls are built and tested.
- A build pins the configuration it shipped with. Rebuilding or redeploying from an earlier run replays that configuration, not the current one. The manual version parameter is replaced by an automatic binding key, on by default.
- The Config Templates entry appears in Manage Jenkins and in the job sidebar.

### Localisation and help
- The interface is translated into the bundled locales. Bundle parity is checked by test.
- Help pages are served from plugin files, with a help file for every supported locale, checked by test.

## Test evidence

Run of the MVP 1 close window on the development branch (2026-12-02, final batch job `j-20261202235016-5b02`, recorded in the close-window run document section 7):

| Measure | Result |
|---|---|
| Test classes | 50 |
| Classes green | 50 |
| Tests | 1025 |
| Failures | 0 |
| Errors | 0 |

The per-class results are recorded in the close-window run document.

## Known limits

- The live check of the deletion flow has a confirmation run open. The run that recorded it working is in the delete-config debug record.
- The visual and live checks marked "(check open)" above are not yet recorded as passed.
- The user documentation that maps every process, positive and negative cases to screenshots is still being completed.

## What moves to MVP 2

- Schema-version framework code. MVP 1 records the decisions on how a configuration record written by a newer plugin version is handled, and the lazy, load-without-write rule for older records. The framework code that enforces the downgrade handling is MVP 2 work.
