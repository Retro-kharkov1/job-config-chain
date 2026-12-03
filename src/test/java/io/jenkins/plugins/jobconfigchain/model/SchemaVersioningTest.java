package io.jenkins.plugins.jobconfigchain.model;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Plain-JUnit tests of the schema-version helper (UI-42 AC-1 shape, AC-5, AC-9, AC-12, migrator chain). */
@Tag("current")
public class SchemaVersioningTest {

    private static final String SECRET_CONTENT = "TOP-SECRET-CONTENT-DO-NOT-LEAK";

    /** A versioned record double: carries content that a refusal message must never repeat. */
    private static class Record implements SchemaVersioned {
        private final int schemaVersion;
        private final String content;
        private final List<Record> children = new ArrayList<>();
        private Integer unloadableFound;

        Record(int schemaVersion) {
            this(schemaVersion, SECRET_CONTENT);
        }

        Record(int schemaVersion, String content) {
            this.schemaVersion = schemaVersion;
            this.content = content;
        }

        Record withChild(Record child) {
            children.add(child);
            return this;
        }

        @Override
        public int getSchemaVersion() {
            return schemaVersion;
        }

        @Override
        public void markUnloadable(int foundVersion) {
            unloadableFound = foundVersion;
        }

        @Override
        public Integer getUnloadableFoundVersion() {
            return unloadableFound;
        }

        @Override
        public Collection<? extends SchemaVersioned> nestedVersioned() {
            return children;
        }
    }

    /** A second type so a test can tell which object of a graph was reported. */
    private static final class Nested extends SchemaVersionedBase {
        Nested(int schemaVersion) {
            super(schemaVersion);
        }
    }

    private abstract static class SchemaVersionedBase implements SchemaVersioned {
        private final int schemaVersion;
        private Integer unloadableFound;

        SchemaVersionedBase(int schemaVersion) {
            this.schemaVersion = schemaVersion;
        }

        @Override
        public int getSchemaVersion() {
            return schemaVersion;
        }

        @Override
        public void markUnloadable(int foundVersion) {
            unloadableFound = foundVersion;
        }

        @Override
        public Integer getUnloadableFoundVersion() {
            return unloadableFound;
        }

        @Override
        public Collection<? extends SchemaVersioned> nestedVersioned() {
            return Collections.emptyList();
        }
    }

    private static SchemaMigrator<Record> zeroToOne(AtomicInteger counter) {
        return old -> {
            counter.incrementAndGet();
            return new Record(1, old.content);
        };
    }

    @Test
    public void currentSchemaVersion_isOne() {
        assertEquals(1, SchemaVersioning.CURRENT_SCHEMA_VERSION);
    }

    @Test
    public void migrate_whenFoundEqualsCurrent_runsNoMigratorAndReturnsTheSameObject() {
        AtomicInteger calls = new AtomicInteger();
        Record current = new Record(1);

        Record result = SchemaVersioning.migrate(current, List.of(zeroToOne(calls)));

        assertSame(current, result);
        assertEquals(0, calls.get(), "AC-9: no migrator runs when the version is already current");
        assertNull(result.getUnloadableFoundVersion());
    }

    @Test
    public void migrate_whenFoundIsZero_runsTheZeroToOneStepOnceAndReturnsVersionOne() {
        AtomicInteger calls = new AtomicInteger();

        Record result = SchemaVersioning.migrate(new Record(0), List.of(zeroToOne(calls)));

        assertEquals(1, calls.get());
        assertEquals(1, result.getSchemaVersion());
        assertEquals(SECRET_CONTENT, result.content, "the migration keeps the content");
        assertNull(result.getUnloadableFoundVersion());
    }

    @Test
    public void migrate_whenFoundIsTooNew_doesNotThrowRunsNoMigratorAndMarksTheObject() {
        AtomicInteger calls = new AtomicInteger();
        Record tooNew = new Record(2);

        Record result = SchemaVersioning.migrate(tooNew, List.of(zeroToOne(calls)));

        assertSame(tooNew, result);
        assertEquals(0, calls.get());
        assertEquals(Integer.valueOf(2), result.getUnloadableFoundVersion());
    }

    @Test
    public void migrate_whenFoundIsNegative_doesNotThrowRunsNoMigratorAndMarksTheObject() {
        AtomicInteger calls = new AtomicInteger();

        Record result = SchemaVersioning.migrate(new Record(-1), List.of(zeroToOne(calls)));

        assertEquals(0, calls.get());
        assertEquals(Integer.valueOf(-1), result.getUnloadableFoundVersion());
    }

    @Test
    public void migrate_whenAMigratorDoesNotAdvanceTheVersion_failsFast() {
        SchemaMigrator<Record> forgetful = old -> new Record(0, old.content);

        assertThrows(IllegalStateException.class,
                () -> SchemaVersioning.migrate(new Record(0), List.of(forgetful)));
    }

    @Test
    public void migrate_whenTheChainIsShorterThanTheVersionGap_failsFast() {
        assertThrows(IllegalStateException.class,
                () -> SchemaVersioning.migrate(new Record(0), Collections.<SchemaMigrator<Record>>emptyList()));
    }

    @Test
    public void requireLoadable_onALoadableGraph_passes() {
        Record root = new Record(1).withChild(new Record(1)).withChild(new Record(1));

        SchemaVersioning.requireLoadable(root, "ok--common");
    }

    @Test
    public void requireLoadable_onNullOrANonVersionedRoot_passes() {
        SchemaVersioning.requireLoadable(null, "none--common");
        SchemaVersioning.requireLoadable("not versioned", "plain--common");
    }

    @Test
    public void requireLoadable_onATooNewRoot_throwsWithClassKeyFoundAndMax() {
        Record root = SchemaVersioning.migrate(new Record(2), Collections.emptyList());

        TooNewSchemaException e = assertThrows(TooNewSchemaException.class,
                () -> SchemaVersioning.requireLoadable(root, "set-x--common"));

        assertEquals(Record.class.getName(), e.getClassName());
        assertEquals("set-x--common", e.getStorageKey());
        assertEquals(2, e.getFoundVersion());
        assertEquals(1, e.getMaxVersion());
        assertFalse(e.isInvalid());
        assertTrue(e.getMessage().contains(Record.class.getName()), e.getMessage());
        assertTrue(e.getMessage().contains("set-x--common"), e.getMessage());
        assertTrue(e.getMessage().contains("schemaVersion 2"), e.getMessage());
        assertTrue(e.getMessage().contains("maximum supported schemaVersion 1"), e.getMessage());
    }

    @Test
    public void requireLoadable_onANegativeVersion_isRefusedAsInvalidWithTheFoundValue() {
        Record root = SchemaVersioning.migrate(new Record(-1), Collections.emptyList());

        TooNewSchemaException e = assertThrows(TooNewSchemaException.class,
                () -> SchemaVersioning.requireLoadable(root, "neg--common"));

        assertTrue(e.isInvalid());
        assertEquals(-1, e.getFoundVersion());
        assertTrue(e.getMessage().contains("invalid schemaVersion -1"), e.getMessage());
    }

    @Test
    public void requireLoadable_aTooNewNestedObjectMakesTheOwningRecordUnloadable() {
        Nested nested = new Nested(5);
        SchemaVersioning.migrate(nested, Collections.emptyList());
        Record root = new Record(1).withChild(new Record(1)).withChild(new Record(1) {
            @Override
            public Collection<? extends SchemaVersioned> nestedVersioned() {
                return List.of(nested);
            }
        });

        TooNewSchemaException e = assertThrows(TooNewSchemaException.class,
                () -> SchemaVersioning.requireLoadable(root, "outer--common"));

        assertEquals(Nested.class.getName(), e.getClassName());
        assertEquals("outer--common", e.getStorageKey());
        assertEquals(5, e.getFoundVersion());
    }

    @Test
    public void requireLoadable_reportsTheRootBeforeNestedAndNestedInOrder() {
        Record firstChild = SchemaVersioning.migrate(new Record(3), Collections.emptyList());
        Record secondChild = SchemaVersioning.migrate(new Record(4), Collections.emptyList());
        Record root = new Record(1).withChild(firstChild).withChild(secondChild);

        TooNewSchemaException nestedFirst = assertThrows(TooNewSchemaException.class,
                () -> SchemaVersioning.requireLoadable(root, "k"));
        assertEquals(3, nestedFirst.getFoundVersion(), "nested objects are reported in order");

        Record markedRoot = SchemaVersioning.migrate(new Record(9).withChild(firstChild), Collections.emptyList());
        TooNewSchemaException rootFirst = assertThrows(TooNewSchemaException.class,
                () -> SchemaVersioning.requireLoadable(markedRoot, "k"));
        assertEquals(9, rootFirst.getFoundVersion(), "the root is checked before its nested objects");
    }

    @Test
    public void requireLoadable_terminatesOnACyclicGraph() {
        Record a = new Record(1);
        Record b = new Record(1).withChild(a);
        a.withChild(b);

        SchemaVersioning.requireLoadable(a, "cycle--common");
    }

    @Test
    public void refusalMessage_neverCarriesRecordContent() {
        Record root = SchemaVersioning.migrate(new Record(2), Collections.emptyList());

        TooNewSchemaException e = assertThrows(TooNewSchemaException.class,
                () -> SchemaVersioning.requireLoadable(root, "leak-check--common"));

        assertFalse(e.getMessage().contains(SECRET_CONTENT), "C-1: class, key and versions only");
    }

    @Test
    public void exception_requiresAStorageKeyAtConstruction() {
        assertThrows(NullPointerException.class,
                () -> new TooNewSchemaException(Record.class.getName(), null, 2, 1));
    }
}
