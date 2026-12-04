package io.jenkins.plugins.jobconfigchain.model;

import java.util.Objects;

/**
 * Refusal of a stored record whose {@code schemaVersion} this build cannot load: either newer than
 * {@link SchemaVersioning#CURRENT_SCHEMA_VERSION} (written by a later release) or negative (invalid).
 *
 * <p>Thrown only at the persistence boundary by {@link SchemaVersioning#requireLoadable}, never from a
 * {@code readResolve()}: a throw out of a nested object during XStream's read may be swallowed or
 * reshaped by the reader, which would leave a half-populated record loading silently. The storage key is
 * therefore supplied at construction; there is no "key not yet known" state.</p>
 *
 * <p>The message carries class, storage key, found and maximum version and nothing else. It must never
 * carry record content (configuration text, secrets manifest, notes).</p>
 */
public class TooNewSchemaException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    private final String className;
    // The storage key is a Config Set file identifier (for example "<projectKey>--common"), not a secret.
    @SuppressWarnings("lgtm[jenkins/plaintext-storage]")
    private final String storageKey;
    private final int foundVersion;
    private final int maxVersion;

    public TooNewSchemaException(String className, String storageKey, int foundVersion, int maxVersion) {
        super(describe(Objects.requireNonNull(className, "className"),
                Objects.requireNonNull(storageKey, "storageKey"), foundVersion, maxVersion));
        this.className = className;
        this.storageKey = storageKey;
        this.foundVersion = foundVersion;
        this.maxVersion = maxVersion;
    }

    private static String describe(String className, String storageKey, int foundVersion, int maxVersion) {
        String problem = foundVersion < 0
                ? "has an invalid schemaVersion " + foundVersion
                : "has schemaVersion " + foundVersion + ", newer than this build supports";
        return "Stored record '" + storageKey + "' (" + className + ") " + problem
                + " (maximum supported schemaVersion " + maxVersion + "); it is refused and left unchanged.";
    }

    public String getClassName() {
        return className;
    }

    public String getStorageKey() {
        return storageKey;
    }

    public int getFoundVersion() {
        return foundVersion;
    }

    public int getMaxVersion() {
        return maxVersion;
    }

    /** True for a negative version (corrupt or hand-edited), false for a version above the maximum. */
    public boolean isInvalid() {
        return foundVersion < 0;
    }
}
