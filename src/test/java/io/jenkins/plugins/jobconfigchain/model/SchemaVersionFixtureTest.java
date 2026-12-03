package io.jenkins.plugins.jobconfigchain.model;

import hudson.util.XStream2;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * UI-42 fixture tests on the six model classes, through a real {@code XStream2} round trip (the same
 * reader the repositories use): AC-1 (new instance carries version 1), AC-2 (version-0 record loads and
 * equals today's backfill), AC-9 (a current-version record is not migrated) and AC-12 (too-new and
 * negative versions are marked and refused at the boundary, never migrated). The job property is covered
 * in {@code JobConfigTemplatePropertyPersistenceTest} because it needs a Jenkins instance.
 *
 * <p>Version-0 fixtures are made by removing the {@code <schemaVersion>} element (and, where the old
 * release lacked it, the backfilled element) from XML the current code wrote; that is exactly what an
 * older file lacks. The repositories are not involved: wiring them is a later commit.</p>
 */
@Tag("current")
public class SchemaVersionFixtureTest {

    private static final String VERSION_ELEMENT = "<schemaVersion>1</schemaVersion>";

    private static ConfigSet configSet() {
        ConfigSet set = new ConfigSet("fx-set", ConfigSetRole.COMMON, null, "Fx", ContentType.YAML);
        set.activate(set.addVersion("a: 1", "first", "alice", 1L));
        return set;
    }

    private static ConfigSetVersion configSetVersion() {
        return new ConfigSetVersion(1, "{}", "note", "alice", 1L);
    }

    private static JobConfigTemplateVersion jobVersion() {
        return new JobConfigTemplateVersion(1, "{}", "note", "alice", 1L, List.of());
    }

    private static ConfigDeploymentBinding binding() {
        return new ConfigDeploymentBinding("job#1", List.of(new ResolvedBaseVersion("k", 2)), 3, 4L);
    }

    private static Map<String, Supplier<SchemaVersioned>> rootsWithOwnVersionFirst() {
        Map<String, Supplier<SchemaVersioned>> roots = new LinkedHashMap<>();
        roots.put("ConfigSet", () -> new ConfigSet("fx-empty", ConfigSetRole.COMMON, null, "Fx", ContentType.JSON));
        roots.put("ConfigSetVersion", SchemaVersionFixtureTest::configSetVersion);
        roots.put("JobConfigTemplateVersion", SchemaVersionFixtureTest::jobVersion);
        roots.put("BaseConfigReference", () -> BaseConfigReference.pinned("k", 2));
        roots.put("ResolvedBaseVersion", () -> new ResolvedBaseVersion("k", 2));
        roots.put("ConfigDeploymentBinding", () -> new ConfigDeploymentBinding("job#1", List.of(), 3, 4L));
        return roots;
    }

    private static String toXml(Object o) {
        return new XStream2().toXML(o);
    }

    private static Object fromXml(String xml) {
        return new XStream2().fromXML(xml);
    }

    private static String withoutVersion(String xml) {
        assertTrue(xml.contains(VERSION_ELEMENT), "the writer must emit the version element: " + xml);
        return xml.replaceFirst("\\s*" + java.util.regex.Pattern.quote(VERSION_ELEMENT), "");
    }

    private static String withVersion(String xml, int version) {
        assertTrue(xml.contains(VERSION_ELEMENT), "the writer must emit the version element: " + xml);
        return xml.replaceFirst(java.util.regex.Pattern.quote(VERSION_ELEMENT),
                "<schemaVersion>" + version + "</schemaVersion>");
    }

    /** Replaces the {@code n}th (1-based) version element, so a nested object's version can be set. */
    private static String withNthVersion(String xml, int n, int version) {
        int from = 0;
        int at = -1;
        for (int i = 0; i < n; i++) {
            at = xml.indexOf(VERSION_ELEMENT, from);
            assertTrue(at >= 0, "version element #" + n + " not found in " + xml);
            from = at + VERSION_ELEMENT.length();
        }
        return xml.substring(0, at) + "<schemaVersion>" + version + "</schemaVersion>"
                + xml.substring(from);
    }

    private static String withoutElement(String xml, String element) {
        String stripped = xml.replaceAll(
                "(?s)\\s*<" + element + "\\b[^>]*/>|\\s*<" + element + "\\b[^>]*>.*?</" + element + ">", "");
        assertNotEquals(xml, stripped, "the fixture must really lack <" + element + ">");
        return stripped;
    }

    // ---- AC-1 ----

    @Test
    public void newInstances_carryTheCurrentSchemaVersion() {
        for (Map.Entry<String, Supplier<SchemaVersioned>> root : rootsWithOwnVersionFirst().entrySet()) {
            assertEquals(1, root.getValue().get().getSchemaVersion(), root.getKey());
            assertNull(root.getValue().get().getUnloadableFoundVersion(), root.getKey());
        }
        assertEquals(1, configSet().getSchemaVersion());
    }

    @Test
    public void writer_emitsTheVersionElement_andNeverTheTransientMarker() {
        for (Map.Entry<String, Supplier<SchemaVersioned>> root : rootsWithOwnVersionFirst().entrySet()) {
            String xml = toXml(root.getValue().get());
            assertTrue(xml.contains(VERSION_ELEMENT), root.getKey() + ": " + xml);
            assertTrue(!xml.contains("unloadableFoundVersion"), root.getKey() + ": " + xml);
        }
    }

    // ---- AC-2 ----

    @Test
    public void everyClass_aVersionZeroRecordLoadsAndIsStampedWithVersionOneInMemory() {
        for (Map.Entry<String, Supplier<SchemaVersioned>> root : rootsWithOwnVersionFirst().entrySet()) {
            SchemaVersioned loaded = (SchemaVersioned) fromXml(withoutVersion(toXml(root.getValue().get())));

            assertEquals(1, loaded.getSchemaVersion(), root.getKey());
            assertNull(loaded.getUnloadableFoundVersion(), root.getKey());
            SchemaVersioning.requireLoadable(loaded, "fx");
        }
    }

    @Test
    public void valueClasses_aVersionZeroRecordEqualsTheOriginal() {
        BaseConfigReference reference = BaseConfigReference.pinned("k", 2);
        ResolvedBaseVersion resolved = new ResolvedBaseVersion("k", 2);

        assertEquals(reference, fromXml(withoutVersion(toXml(reference))));
        assertEquals(resolved, fromXml(withoutVersion(toXml(resolved))));
    }

    @Test
    public void configSet_aVersionZeroRecordWithoutContentTypeLoadsAsJson() {
        String xml = withoutElement(withoutVersion(toXml(configSet())), "contentType");

        ConfigSet loaded = (ConfigSet) fromXml(xml);

        assertEquals(ContentType.JSON, loaded.getContentType());
        assertEquals(1, loaded.getSchemaVersion());
        assertEquals("a: 1", loaded.getActiveVersion().getContentJson(), "the history is kept");
    }

    @Test
    public void configSetVersion_aVersionZeroRecordWithoutBaseChainLoadsWithAnEmptyList() {
        ConfigSet loaded = (ConfigSet) fromXml(withoutElement(
                withNthVersion(withoutVersion(toXml(configSet())), 1, 0), "baseChain"));

        ConfigSetVersion version = loaded.getVersion(1);

        assertNotNull(version.getBaseChain());
        assertTrue(version.getBaseChain().isEmpty());
        assertEquals(1, version.getSchemaVersion(), "the nested version 0 was migrated too");
        assertEquals("a: 1", version.getContentJson());
        assertEquals(false, version.isExplicitlyStandalone());
    }

    @Test
    public void jobConfigTemplateVersion_aVersionZeroRecordWithoutBaseChainLoadsWithAnEmptyList() {
        JobConfigTemplateVersion loaded = (JobConfigTemplateVersion) fromXml(
                withoutElement(withoutVersion(toXml(jobVersion())), "baseChain"));

        assertNotNull(loaded.getBaseChain());
        assertTrue(loaded.getBaseChain().isEmpty());
        assertEquals(1, loaded.getSchemaVersion());
    }

    @Test
    public void configDeploymentBinding_aVersionZeroRecordKeepsItsFrozenChain() {
        String everyVersionRemoved = toXml(binding()).replaceAll("\\s*" + VERSION_ELEMENT, "");
        assertTrue(!everyVersionRemoved.contains("schemaVersion"), everyVersionRemoved);

        ConfigDeploymentBinding loaded = (ConfigDeploymentBinding) fromXml(everyVersionRemoved);

        assertEquals(List.of(new ResolvedBaseVersion("k", 2)), loaded.getResolvedBaseChain());
        assertEquals(1, loaded.getResolvedBaseChain().get(0).getSchemaVersion(), "the nested record is stamped too");
        assertEquals(3, loaded.getOwnConfigVersionNumber());
        assertEquals(1, loaded.getSchemaVersion());
    }

    // ---- AC-9: the migrator does not run for a current-version record ----

    @Test
    public void configSet_aCurrentVersionRecordIsNotMigrated() {
        ConfigSet loaded = (ConfigSet) fromXml(withoutElement(toXml(configSet()), "contentType"));

        assertNull(loaded.getContentType(), "the 0-to-1 backfill must not run when the version is 1");
        assertEquals(1, loaded.getSchemaVersion());
    }

    @Test
    public void jobConfigTemplateVersion_aCurrentVersionRecordIsNotMigrated() {
        JobConfigTemplateVersion loaded = (JobConfigTemplateVersion) fromXml(
                withoutElement(toXml(jobVersion()), "baseChain"));

        assertNull(loaded.getBaseChain(), "the 0-to-1 backfill must not run when the version is 1");
    }

    // ---- AC-12 and AC-5 shape: too-new and negative ----

    @Test
    public void everyClass_aTooNewRecordIsMarkedNotMigratedAndRefusedAtTheBoundary() {
        for (Map.Entry<String, Supplier<SchemaVersioned>> root : rootsWithOwnVersionFirst().entrySet()) {
            Object original = root.getValue().get();
            SchemaVersioned loaded = (SchemaVersioned) fromXml(withVersion(toXml(original), 2));

            assertEquals(2, loaded.getSchemaVersion(), root.getKey());
            assertEquals(Integer.valueOf(2), loaded.getUnloadableFoundVersion(), root.getKey());
            TooNewSchemaException e = assertThrows(TooNewSchemaException.class,
                    () -> SchemaVersioning.requireLoadable(loaded, "fx-key"), root.getKey());
            assertEquals(original.getClass().getName(), e.getClassName());
            assertEquals("fx-key", e.getStorageKey());
            assertEquals(2, e.getFoundVersion());
            assertEquals(1, e.getMaxVersion());
        }
    }

    @Test
    public void everyClass_aNegativeVersionIsRefusedAsInvalidWithTheFoundValue() {
        for (Map.Entry<String, Supplier<SchemaVersioned>> root : rootsWithOwnVersionFirst().entrySet()) {
            SchemaVersioned loaded = (SchemaVersioned) fromXml(withVersion(toXml(root.getValue().get()), -1));

            TooNewSchemaException e = assertThrows(TooNewSchemaException.class,
                    () -> SchemaVersioning.requireLoadable(loaded, "fx-neg"), root.getKey());
            assertTrue(e.isInvalid(), root.getKey());
            assertEquals(-1, e.getFoundVersion(), root.getKey());
            assertTrue(e.getMessage().contains("invalid schemaVersion -1"), e.getMessage());
        }
    }

    @Test
    public void configSet_aTooNewRecordIsNotBackfilled() {
        String xml = withoutElement(withVersion(toXml(configSet()), 2), "contentType");

        ConfigSet loaded = (ConfigSet) fromXml(xml);

        assertNull(loaded.getContentType(), "a refused record is left exactly as read");
    }

    @Test
    public void configSet_aTooNewNestedVersionMakesTheOwningSetUnloadable() {
        ConfigSet loaded = (ConfigSet) fromXml(withNthVersion(toXml(configSet()), 2, 7));

        assertNull(loaded.getUnloadableFoundVersion(), "the set itself is current");
        TooNewSchemaException e = assertThrows(TooNewSchemaException.class,
                () -> SchemaVersioning.requireLoadable(loaded, "fx-set--common"));
        assertEquals(ConfigSetVersion.class.getName(), e.getClassName());
        assertEquals("fx-set--common", e.getStorageKey());
        assertEquals(7, e.getFoundVersion());
    }

    @Test
    public void binding_aTooNewNestedResolvedBaseVersionMakesTheBindingUnloadable() {
        ConfigDeploymentBinding loaded = (ConfigDeploymentBinding) fromXml(
                withNthVersion(toXml(binding()), 1, 9));

        TooNewSchemaException e = assertThrows(TooNewSchemaException.class,
                () -> SchemaVersioning.requireLoadable(loaded, "job#1"));
        assertEquals(ResolvedBaseVersion.class.getName(), e.getClassName());
        assertEquals(9, e.getFoundVersion());
    }
}
