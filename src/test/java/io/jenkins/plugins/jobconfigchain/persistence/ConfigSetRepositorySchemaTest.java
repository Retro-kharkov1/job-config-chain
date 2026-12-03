package io.jenkins.plugins.jobconfigchain.persistence;

import io.jenkins.plugins.jobconfigchain.model.ConfigSet;
import io.jenkins.plugins.jobconfigchain.model.ConfigSetRole;
import io.jenkins.plugins.jobconfigchain.model.ConfigSetVersion;
import io.jenkins.plugins.jobconfigchain.model.ContentType;
import io.jenkins.plugins.jobconfigchain.model.TooNewSchemaException;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * UI-42 repository behaviour for {@link ConfigSetRepository}: AC-3 (a load never writes), AC-4 (a save
 * writes the version), AC-5 (a too-new record is refused with class, key and versions), AC-6 (it is refused
 * for load, save, soft-delete, restore and purge with the file bytes unchanged, while a normal record next to
 * it still loads), AC-7 (the listing skips it and {@code listUnloadableCommon} shows it) and AC-12 (a negative
 * version is refused as invalid). Plain JUnit: the repository takes an explicit directory.
 */
@Tag("current")
public class ConfigSetRepositorySchemaTest {

    private static final String SECRET_CONTENT = "TOP-SECRET-CONTENT-DO-NOT-LEAK";
    private static final String VERSION_ELEMENT = "<schemaVersion>1</schemaVersion>";

    @TempDir
    File dir;

    private ConfigSetRepository repository() {
        return new ConfigSetRepository(dir);
    }

    private Path file(String projectKey) {
        return new File(dir, projectKey + "--common.xml").toPath();
    }

    private void seed(String projectKey) {
        ConfigSet set = new ConfigSet(projectKey, ConfigSetRole.COMMON, null, "Name", ContentType.JSON);
        set.activate(set.addVersion("{\"v\":\"" + SECRET_CONTENT + "\"}", "first", "alice", 1L));
        repository().save(set);
    }

    private String read(Path path) throws IOException {
        return new String(Files.readAllBytes(path), StandardCharsets.UTF_8);
    }

    private void edit(Path path, Consumer<StringBuilder> change) throws IOException {
        StringBuilder xml = new StringBuilder(read(path));
        change.accept(xml);
        Files.write(path, xml.toString().getBytes(StandardCharsets.UTF_8));
    }

    /** Sets the {@code n}th (1-based) version element: 1 is the Config Set's own, 2 its first version's. */
    private void setNthVersion(String projectKey, int n, int version) throws IOException {
        edit(file(projectKey), xml -> {
            int from = 0;
            int at = -1;
            for (int i = 0; i < n; i++) {
                at = xml.indexOf(VERSION_ELEMENT, from);
                assertTrue(at >= 0, "version element #" + n + " not found");
                from = at + VERSION_ELEMENT.length();
            }
            xml.replace(at, from, "<schemaVersion>" + version + "</schemaVersion>");
        });
    }

    private void seedTooNew(String projectKey, int version) throws IOException {
        seed(projectKey);
        setNthVersion(projectKey, 1, version);
    }

    private void stripEveryVersion(String projectKey) throws IOException {
        edit(file(projectKey), xml -> {
            String stripped = xml.toString().replaceAll("\\s*" + VERSION_ELEMENT, "");
            xml.setLength(0);
            xml.append(stripped);
        });
        assertFalse(read(file(projectKey)).contains("schemaVersion"));
    }

    // ---- AC-3 and AC-4 ----

    @Test
    public void save_ofAMigratedVersionZeroRecord_writesTheVersionElement() throws Exception {
        seed("mig");
        stripEveryVersion("mig");
        ConfigSet loaded = repository().findCommon("mig");
        assertNotNull(loaded);
        assertEquals(1, loaded.getSchemaVersion());
        assertFalse(read(file("mig")).contains("schemaVersion"), "AC-3: the load wrote nothing");

        repository().save(loaded);

        assertTrue(read(file("mig")).contains(VERSION_ELEMENT), "AC-4: the owning save writes version 1");
        assertEquals(1, repository().findCommon("mig").getSchemaVersion());
    }

    @Test
    public void listing_aVersionZeroRecordDoesNotWriteIt() throws Exception {
        seed("mig-list");
        stripEveryVersion("mig-list");
        byte[] before = Files.readAllBytes(file("mig-list"));

        assertEquals(1, repository().listAllCommon().size());
        assertTrue(repository().listUnloadableCommon().isEmpty());

        assertArrayEquals(before, Files.readAllBytes(file("mig-list")));
    }

    // ---- AC-5 ----

    @Test
    public void findCommon_ofATooNewRecord_throwsWithClassKeyAndVersionsButNoContent() throws Exception {
        seedTooNew("new-set", 2);

        TooNewSchemaException e = assertThrows(TooNewSchemaException.class,
                () -> repository().findCommon("new-set"));

        assertEquals(ConfigSet.class.getName(), e.getClassName());
        assertEquals("new-set--common", e.getStorageKey());
        assertEquals(2, e.getFoundVersion());
        assertEquals(1, e.getMaxVersion());
        assertTrue(e.getMessage().contains("ConfigSet"), e.getMessage());
        assertTrue(e.getMessage().contains("new-set--common"), e.getMessage());
        assertTrue(e.getMessage().contains("2"), e.getMessage());
        assertTrue(e.getMessage().contains("1"), e.getMessage());
        assertFalse(e.getMessage().contains(SECRET_CONTENT), "C-1: no record content in the message");
    }

    @Test
    public void findCommonIncludingDeleted_ofATooNewRecord_isRefusedToo() throws Exception {
        seedTooNew("new-incl", 2);

        assertThrows(TooNewSchemaException.class, () -> repository().findCommonIncludingDeleted("new-incl"));
    }

    @Test
    public void findCommon_aTooNewNestedVersionMakesTheSetUnloadable() throws Exception {
        seed("nested");
        setNthVersion("nested", 2, 3);

        TooNewSchemaException e = assertThrows(TooNewSchemaException.class,
                () -> repository().findCommon("nested"));

        assertEquals(ConfigSetVersion.class.getName(), e.getClassName());
        assertEquals("nested--common", e.getStorageKey());
        assertEquals(3, e.getFoundVersion());
    }

    // ---- AC-12 ----

    @Test
    public void findCommon_ofANegativeVersion_isRefusedAsInvalidWithTheFoundValue() throws Exception {
        seedTooNew("neg", -1);

        TooNewSchemaException e = assertThrows(TooNewSchemaException.class,
                () -> repository().findCommon("neg"));

        assertTrue(e.isInvalid());
        assertEquals(-1, e.getFoundVersion());
        assertTrue(e.getMessage().contains("invalid schemaVersion -1"), e.getMessage());
        assertEquals(List.of(new UnloadableEntry("neg--common", -1, 1)), repository().listUnloadableCommon());
    }

    // ---- AC-6, negative half: the refused record is never written or deleted ----

    @Test
    public void everyOperationOnATooNewRecord_isRefusedAndLeavesTheFileBytesUnchanged() throws Exception {
        seedTooNew("keep", 2);
        byte[] before = Files.readAllBytes(file("keep"));
        ConfigSet incomingLive = new ConfigSet("keep", ConfigSetRole.COMMON, null, "Other", ContentType.JSON);
        incomingLive.addVersion("{}", "overwrite", "mallory", 9L);
        ConfigSet incomingDeleted = new ConfigSet("keep", ConfigSetRole.COMMON, null, "Other", ContentType.JSON);
        incomingDeleted.markDeleted("mallory", 9L);

        assertThrows(TooNewSchemaException.class, () -> repository().findCommon("keep"));
        assertArrayEquals(before, Files.readAllBytes(file("keep")), "after refused load");

        assertThrows(TooNewSchemaException.class, () -> repository().save(incomingLive));
        assertArrayEquals(before, Files.readAllBytes(file("keep")), "after refused save");

        assertThrows(TooNewSchemaException.class, () -> repository().save(incomingDeleted));
        assertArrayEquals(before, Files.readAllBytes(file("keep")), "after refused save of a deleted set");

        assertThrows(TooNewSchemaException.class, () -> repository().softDeleteCommon("keep", "admin", 5L));
        assertArrayEquals(before, Files.readAllBytes(file("keep")), "after refused soft-delete");

        assertThrows(TooNewSchemaException.class, () -> repository().restoreCommon("keep"));
        assertArrayEquals(before, Files.readAllBytes(file("keep")), "after refused restore");

        assertThrows(TooNewSchemaException.class, () -> repository().purgeCommon("keep"));
        assertArrayEquals(before, Files.readAllBytes(file("keep")), "after refused purge");
        assertTrue(Files.exists(file("keep")), "purge must not delete the file");
    }

    @Test
    public void purge_ofATooNewSoftDeletedRecord_isRefusedAndTheFileSurvives() throws Exception {
        seed("keep-del");
        repository().softDeleteCommon("keep-del", "admin", 5L);
        setNthVersion("keep-del", 1, 2);
        byte[] before = Files.readAllBytes(file("keep-del"));

        assertThrows(TooNewSchemaException.class, () -> repository().purgeCommon("keep-del"));

        assertArrayEquals(before, Files.readAllBytes(file("keep-del")));
    }

    // ---- AC-6, positive half, and AC-7 ----

    @Test
    public void aNormalRecordNextToATooNewOneStillLoadsSavesAndLists() throws Exception {
        seed("normal");
        seedTooNew("newer", 2);

        ConfigSet normal = repository().findCommon("normal");
        assertNotNull(normal);
        repository().save(normal);

        assertEquals(List.of("normal"), projectKeys(repository().listAllCommon()));
        assertTrue(repository().listDeletedCommon().isEmpty());
    }

    @Test
    public void listUnloadableCommon_showsTheTooNewRecordWithKeyFoundAndMax() throws Exception {
        seed("normal-a");
        seedTooNew("newer-b", 4);
        seedTooNew("newer-a", 2);

        List<UnloadableEntry> unloadable = repository().listUnloadableCommon();

        assertEquals(List.of(new UnloadableEntry("newer-a--common", 2, 1),
                new UnloadableEntry("newer-b--common", 4, 1)), unloadable);
    }

    @Test
    public void listings_skipATooNewDeletedRecordToo_andListUnloadableShowsIt() throws Exception {
        seed("gone");
        repository().softDeleteCommon("gone", "admin", 5L);
        setNthVersion("gone", 1, 2);

        assertTrue(repository().listDeletedCommon().isEmpty());
        assertTrue(repository().listAllCommon().isEmpty());
        assertEquals(List.of(new UnloadableEntry("gone--common", 2, 1)), repository().listUnloadableCommon());
    }

    @Test
    public void listUnloadableCommon_isEmptyWhenEveryRecordIsLoadable() {
        seed("fine-a");
        seed("fine-b");

        assertTrue(repository().listUnloadableCommon().isEmpty());
    }

    @Test
    public void listProjectKeys_stillIncludesATooNewRecord_soItsNameStaysReserved() throws Exception {
        seedTooNew("reserved", 2);

        assertTrue(repository().listProjectKeys().contains("reserved"));
    }

    private static List<String> projectKeys(List<ConfigSet> sets) {
        return sets.stream().map(ConfigSet::getProjectKey).toList();
    }
}
