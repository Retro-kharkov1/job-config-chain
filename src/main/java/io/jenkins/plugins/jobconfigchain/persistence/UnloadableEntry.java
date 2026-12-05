package io.jenkins.plugins.jobconfigchain.persistence;

/**
 * A stored Config Set this build refuses to load (schemaVersion above the maximum, or negative), as listed
 * by {@link ConfigSetRepository#listUnloadableCommon()}. Carries identity and versions only, never record
 * content, so it is safe to render and log.
 *
 * @param storageKey   the file name stem the record is stored under, e.g. {@code my-key--common}
 * @param foundVersion the schemaVersion found on disk (negative means invalid)
 * @param maxVersion   the highest schemaVersion this build can load
 */
@SuppressWarnings("lgtm[jenkins/plaintext-storage]") // storageKey is a Config Set file-name stem, not a secret; rendered in the UI, never written to disk
public record UnloadableEntry(String storageKey, int foundVersion, int maxVersion) {
}
