package io.jenkins.plugins.jobconfigchain.model;

import java.io.Serializable;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * One already-concrete {@code (projectKey, versionNumber)} pair frozen into a
 * {@link ConfigDeploymentBinding#getResolvedBaseChain()} entry (see pipeline-steps.md's
 * "Build-identity pinning" section). Never carries a pin
 * mode — by the time this type exists, "active vs. pinned" has already been resolved to a number.
 */
public final class ResolvedBaseVersion implements Serializable, SchemaVersioned {

    private static final long serialVersionUID = 1L;

    private static final List<SchemaMigrator<ResolvedBaseVersion>> MIGRATORS =
            List.of(ResolvedBaseVersion::migrateZeroToOne);

    // Identifier of a config set/chain, not a credential or secret.
    @SuppressWarnings("lgtm[jenkins/plaintext-storage]")
    private final String projectKey;
    private final int versionNumber;

    /** No initializer: an element absent on disk must read as 0; only the constructor assigns the current version. */
    private int schemaVersion;

    /** Set from {@link #readResolve()} when the stored version is refused; never persisted. */
    private transient Integer unloadableFoundVersion;

    public ResolvedBaseVersion(String projectKey, int versionNumber) {
        this.projectKey = Objects.requireNonNull(projectKey, "projectKey");
        if (projectKey.trim().isEmpty()) {
            throw new IllegalArgumentException("projectKey must not be empty");
        }
        if (versionNumber <= 0) {
            throw new IllegalArgumentException("versionNumber must be a positive, concrete version number");
        }
        this.versionNumber = versionNumber;
        this.schemaVersion = SchemaVersioning.CURRENT_SCHEMA_VERSION;
    }

    /** XStream2/Jenkins persistence idiom: only the shared helper runs here (migrate in memory or mark, never throw). */
    private Object readResolve() {
        return SchemaVersioning.migrate(this, MIGRATORS);
    }

    /** 0 to 1: no field changed shape; the version is only stamped. */
    private static ResolvedBaseVersion migrateZeroToOne(ResolvedBaseVersion old) {
        old.schemaVersion = 1;
        return old;
    }

    @Override
    public int getSchemaVersion() {
        return schemaVersion;
    }

    @Override
    public void markUnloadable(int foundVersion) {
        unloadableFoundVersion = foundVersion;
    }

    @Override
    public Integer getUnloadableFoundVersion() {
        return unloadableFoundVersion;
    }

    @Override
    public Collection<? extends SchemaVersioned> nestedVersioned() {
        return Collections.emptyList();
    }

    public String getProjectKey() {
        return projectKey;
    }

    public int getVersionNumber() {
        return versionNumber;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof ResolvedBaseVersion)) return false;
        ResolvedBaseVersion that = (ResolvedBaseVersion) o;
        return versionNumber == that.versionNumber && projectKey.equals(that.projectKey);
    }

    @Override
    public int hashCode() {
        return Objects.hash(projectKey, versionNumber);
    }

    @Override
    public String toString() {
        return projectKey + "@v" + versionNumber;
    }
}
