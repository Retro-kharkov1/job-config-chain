package io.jenkins.plugins.jobconfigchain.model;

import java.util.Collection;

/**
 * A persisted object that carries its own {@code schemaVersion} and can be marked unloadable.
 *
 * <p>The marker is transient state set from {@code readResolve()} (which must never throw) and read by
 * {@link SchemaVersioning#requireLoadable} at the persistence boundary. It is never written to XML.</p>
 */
public interface SchemaVersioned {

    /** The version found in (or assigned to) this object; 0 means the element was absent on disk. */
    int getSchemaVersion();

    /** Records that this object was found with a version this build must refuse (above current, or negative). */
    void markUnloadable(int foundVersion);

    /** The refused version set by {@link #markUnloadable}, or {@code null} while this object is loadable. */
    Integer getUnloadableFoundVersion();

    /** Directly nested versioned objects, so the boundary check can reach them; empty when there are none. */
    Collection<? extends SchemaVersioned> nestedVersioned();
}
