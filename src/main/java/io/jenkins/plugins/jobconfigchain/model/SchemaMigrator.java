package io.jenkins.plugins.jobconfigchain.model;

/**
 * One migration step from schema version N to N+1 for one record class, run in memory on load.
 *
 * <p>Returns the migrated object, which may be a new instance when the class has final fields. The result
 * must report the next version from {@link SchemaVersioned#getSchemaVersion()}; {@link SchemaVersioning}
 * checks that and fails fast on a migrator that forgets it.</p>
 */
@FunctionalInterface
public interface SchemaMigrator<T extends SchemaVersioned> {

    T migrate(T record);
}
