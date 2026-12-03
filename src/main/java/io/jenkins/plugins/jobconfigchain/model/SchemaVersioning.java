package io.jenkins.plugins.jobconfigchain.model;

import java.util.ArrayDeque;
import java.util.Collection;
import java.util.Collections;
import java.util.Deque;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

/**
 * Shared schema-version helper for stored records: runs the ordered migration chain on load and checks,
 * at the persistence boundary, that no object of a loaded record was refused.
 *
 * <p>Two halves, deliberately separate. {@link #migrate} is called from a class's {@code readResolve()}
 * and never throws for a bad version: it only marks the object. {@link #requireLoadable} is called by the
 * repository after the read returned, walks the loaded graph and throws {@link TooNewSchemaException}
 * for the first marked object. Nothing here writes a file; a migrated record is persisted only by the
 * owning save that happens anyway.</p>
 */
public final class SchemaVersioning {

    /** The schema version this build writes and the highest it can load. 0 is reserved for "element absent". */
    public static final int CURRENT_SCHEMA_VERSION = 1;

    private SchemaVersioning() {
    }

    /**
     * Brings {@code record} up to {@link #CURRENT_SCHEMA_VERSION}, one step at a time, starting from the
     * version it was found with. {@code chain.get(n)} migrates version n to n+1.
     *
     * <ul>
     *   <li>found equals current: no migrator runs and the same object is returned;</li>
     *   <li>found above current or negative: no migrator runs, the object is marked unloadable and
     *       returned (never thrown, see the class comment);</li>
     *   <li>otherwise the migrators from the found version up to current run in order.</li>
     * </ul>
     *
     * @throws IllegalStateException if the chain is too short or a migrator does not advance the version;
     *         both are programming errors in the migration table, not data errors.
     */
    public static <T extends SchemaVersioned> T migrate(T record, List<? extends SchemaMigrator<T>> chain) {
        int found = record.getSchemaVersion();
        if (found < 0 || found > CURRENT_SCHEMA_VERSION) {
            record.markUnloadable(found);
            return record;
        }
        if (found == CURRENT_SCHEMA_VERSION) {
            return record;
        }
        if (chain.size() < CURRENT_SCHEMA_VERSION) {
            throw new IllegalStateException("Migration chain for " + record.getClass().getName() + " has "
                    + chain.size() + " step(s), needs " + CURRENT_SCHEMA_VERSION);
        }
        T current = record;
        for (int version = found; version < CURRENT_SCHEMA_VERSION; version++) {
            current = chain.get(version).migrate(current);
            if (current.getSchemaVersion() != version + 1) {
                throw new IllegalStateException("Migrator " + version + " -> " + (version + 1) + " of "
                        + record.getClass().getName() + " left schemaVersion at " + current.getSchemaVersion());
            }
        }
        return current;
    }

    /**
     * The repository-boundary check: refuses {@code root} if it, or any object nested under it, was marked
     * unloadable. Root is checked first, then nested objects in order, so the first marked one is reported.
     * A root that is not versioned, or that is {@code null}, passes.
     *
     * @param storageKey the key (file name stem or binding identity) the record was read from; carried
     *                   into the exception, which never carries record content.
     */
    public static void requireLoadable(Object root, String storageKey) {
        if (!(root instanceof SchemaVersioned)) {
            return;
        }
        Set<SchemaVersioned> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        Deque<SchemaVersioned> pending = new ArrayDeque<>();
        pending.push((SchemaVersioned) root);
        while (!pending.isEmpty()) {
            SchemaVersioned next = pending.pop();
            if (!seen.add(next)) {
                continue;
            }
            refuseIfMarked(next, storageKey);
            pushInOrder(pending, next.nestedVersioned());
        }
    }

    private static void refuseIfMarked(SchemaVersioned object, String storageKey) {
        Integer found = object.getUnloadableFoundVersion();
        if (found != null) {
            throw new TooNewSchemaException(object.getClass().getName(), storageKey, found,
                    CURRENT_SCHEMA_VERSION);
        }
    }

    /** Pushes so that the first nested element is popped first (a stack reverses insertion order). */
    private static void pushInOrder(Deque<SchemaVersioned> pending,
                                    Collection<? extends SchemaVersioned> nested) {
        if (nested == null) {
            return;
        }
        SchemaVersioned[] items = nested.toArray(new SchemaVersioned[0]);
        for (int i = items.length - 1; i >= 0; i--) {
            pending.push(items[i]);
        }
    }
}
