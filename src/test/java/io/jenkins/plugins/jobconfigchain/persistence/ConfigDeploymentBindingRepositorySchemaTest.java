package io.jenkins.plugins.jobconfigchain.persistence;

import io.jenkins.plugins.jobconfigchain.model.ConfigDeploymentBinding;
import io.jenkins.plugins.jobconfigchain.model.ResolvedBaseVersion;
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

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * UI-42 AC-10 for {@link ConfigDeploymentBindingRepository}: with one too-new binding in the file, {@code find}
 * and {@code save} of the other bindings behave as before, the too-new element's text is unchanged after the
 * save (also for a field this build does not know), and {@code find} or {@code save} on the too-new key is
 * refused with the file untouched. When nothing is refused the write is the plain write.
 *
 * <p>Each binding carries a one-entry chain, so the file holds two version elements per binding in order:
 * b1 = #1 (chain entry) and #2 (own), b2 = #3 and #4, b3 = #5 and #6.</p>
 */
@Tag("current")
public class ConfigDeploymentBindingRepositorySchemaTest {

    private static final String VERSION_ELEMENT = "<schemaVersion>1</schemaVersion>";
    private static final String BINDING_TAG = "io.jenkins.plugins.jobconfigchain.model.ConfigDeploymentBinding";
    private static final String B1 = "job-a#1";
    private static final String B2 = "job-b#7";
    private static final String B3 = "job-c#3";

    @TempDir
    File dir;

    private ConfigDeploymentBindingRepository repository() {
        return new ConfigDeploymentBindingRepository(dir);
    }

    private Path file() {
        return new File(dir, "deployment-bindings.xml").toPath();
    }

    private String read() throws IOException {
        return Files.readString(file(), StandardCharsets.UTF_8);
    }

    private void write(String xml) throws IOException {
        Files.writeString(file(), xml, StandardCharsets.UTF_8);
    }

    private void seedThree() {
        ConfigDeploymentBindingRepository repository = repository();
        repository.save(B1, List.of(new ResolvedBaseVersion("k1", 1)), 1, 100L);
        repository.save(B2, List.of(new ResolvedBaseVersion("k2", 2)), 2, 200L);
        repository.save(B3, List.of(new ResolvedBaseVersion("k3", 3)), 3, 300L);
    }

    private void setNthVersion(int n, int version) throws IOException {
        String xml = read();
        int from = 0;
        int at = -1;
        for (int i = 0; i < n; i++) {
            at = xml.indexOf(VERSION_ELEMENT, from);
            assertTrue(at >= 0, "version element #" + n + " not found in " + xml);
            from = at + VERSION_ELEMENT.length();
        }
        write(xml.substring(0, at) + "<schemaVersion>" + version + "</schemaVersion>" + xml.substring(from));
    }

    private void makeB2TooNew(int version) throws IOException {
        seedThree();
        setNthVersion(4, version);
    }

    /** The exact text of one binding element, from its start tag to its end tag. */
    private static String elementOf(String xml, String buildVersion) {
        int key = xml.indexOf("<buildVersion>" + buildVersion + "</buildVersion>");
        assertTrue(key >= 0, buildVersion + " not found in " + xml);
        int start = xml.lastIndexOf("<" + BINDING_TAG + ">", key);
        String endTag = "</" + BINDING_TAG + ">";
        int end = xml.indexOf(endTag, key) + endTag.length();
        return xml.substring(start, end);
    }

    private static int order(String xml, String buildVersion) {
        return xml.indexOf("<buildVersion>" + buildVersion + "</buildVersion>");
    }

    @Test
    public void find_ofOtherBindings_behavesAsBefore_andOfTheTooNewKey_isRefused() throws Exception {
        makeB2TooNew(2);

        ConfigDeploymentBinding first = repository().find(B1);
        ConfigDeploymentBinding third = repository().find(B3);
        TooNewSchemaException e = assertThrows(TooNewSchemaException.class, () -> repository().find(B2));

        assertNotNull(first);
        assertEquals(List.of(new ResolvedBaseVersion("k1", 1)), first.getResolvedBaseChain());
        assertNotNull(third);
        assertEquals(3, third.getOwnConfigVersionNumber());
        assertEquals(ConfigDeploymentBinding.class.getName(), e.getClassName());
        assertEquals(B2, e.getStorageKey());
        assertEquals(2, e.getFoundVersion());
        assertEquals(1, e.getMaxVersion());
    }

    @Test
    public void find_ofAKeyThatDoesNotExist_isStillNull_nextToATooNewBinding() throws Exception {
        makeB2TooNew(2);

        assertEquals(null, repository().find("no-such#1"));
    }

    @Test
    public void save_ofAnotherBinding_keepsTheTooNewElementByteForByte_andKeepsTheOrder() throws Exception {
        makeB2TooNew(2);
        String tooNewBefore = elementOf(read(), B2);

        repository().save(B1, List.of(new ResolvedBaseVersion("k1", 5)), 9, 111L);

        String after = read();
        assertEquals(tooNewBefore, elementOf(after, B2), "the too-new element must be unchanged");
        assertTrue(order(after, B1) < order(after, B2) && order(after, B2) < order(after, B3),
                "the original order is kept");
        ConfigDeploymentBinding updated = repository().find(B1);
        assertEquals(List.of(new ResolvedBaseVersion("k1", 5)), updated.getResolvedBaseChain());
        assertEquals(9, updated.getOwnConfigVersionNumber());
        assertEquals(3, repository().find(B3).getOwnConfigVersionNumber(), "other bindings are untouched");
    }

    @Test
    public void save_ofANewBinding_appendsItAfterTheTooNewElementWhichIsUnchanged() throws Exception {
        makeB2TooNew(2);
        String tooNewBefore = elementOf(read(), B2);

        repository().save("job-d#1", List.of(new ResolvedBaseVersion("k4", 4)), 4, 400L);

        String after = read();
        assertEquals(tooNewBefore, elementOf(after, B2));
        assertTrue(order(after, B3) < order(after, "job-d#1"), "a new binding goes last");
        assertEquals(4, repository().find("job-d#1").getOwnConfigVersionNumber());
        assertEquals(1, repository().find(B1).getOwnConfigVersionNumber());
        assertThrows(TooNewSchemaException.class, () -> repository().find(B2));
    }

    @Test
    public void save_keepsAFieldThisBuildDoesNotKnow_insideTheTooNewElement() throws Exception {
        makeB2TooNew(2);
        String withFuture = read().replace("<buildVersion>" + B2 + "</buildVersion>",
                "<buildVersion>" + B2 + "</buildVersion><futureField>keep-me</futureField>");
        write(withFuture);
        String tooNewBefore = elementOf(withFuture, B2);
        assertTrue(tooNewBefore.contains("<futureField>keep-me</futureField>"));

        repository().save(B3, List.of(new ResolvedBaseVersion("k3", 8)), 8, 333L);

        assertEquals(tooNewBefore, elementOf(read(), B2), "an unknown field of a newer release survives");
    }

    @Test
    public void save_ofTheTooNewKey_isRefusedAndTheFileBytesAreUnchanged() throws Exception {
        makeB2TooNew(2);
        byte[] before = Files.readAllBytes(file());

        TooNewSchemaException e = assertThrows(TooNewSchemaException.class,
                () -> repository().save(B2, List.of(new ResolvedBaseVersion("k2", 9)), 9, 999L));

        assertEquals(B2, e.getStorageKey());
        assertArrayEquals(before, Files.readAllBytes(file()));
    }

    @Test
    public void aNegativeVersionBinding_isRefusedAsInvalid_andKeptVerbatim() throws Exception {
        makeB2TooNew(-1);
        String tooNewBefore = elementOf(read(), B2);

        TooNewSchemaException e = assertThrows(TooNewSchemaException.class, () -> repository().find(B2));
        repository().save(B1, List.of(new ResolvedBaseVersion("k1", 6)), 6, 222L);

        assertTrue(e.isInvalid());
        assertEquals(-1, e.getFoundVersion());
        assertEquals(tooNewBefore, elementOf(read(), B2));
    }

    @Test
    public void aTooNewNestedChainEntry_makesItsBindingUnloadable_andIsKeptVerbatim() throws Exception {
        seedThree();
        setNthVersion(3, 5);
        String tooNewBefore = elementOf(read(), B2);

        TooNewSchemaException e = assertThrows(TooNewSchemaException.class, () -> repository().find(B2));
        repository().save(B3, List.of(new ResolvedBaseVersion("k3", 7)), 7, 444L);

        assertEquals(ResolvedBaseVersion.class.getName(), e.getClassName());
        assertEquals(5, e.getFoundVersion());
        assertEquals(tooNewBefore, elementOf(read(), B2));
        assertEquals(7, repository().find(B3).getOwnConfigVersionNumber());
    }

    @Test
    public void save_whenNothingIsRefused_writesExactlyThePlainWrite() throws Exception {
        seedThree();
        byte[] before = Files.readAllBytes(file());

        repository().save(B2, List.of(new ResolvedBaseVersion("k2", 2)), 2, 200L);

        assertArrayEquals(before, Files.readAllBytes(file()),
                "re-saving identical data must reproduce the file bytes");
    }

    @Test
    public void aFileThatCannotBeSplit_isRefusedForSave_andLeftUnchanged() throws Exception {
        makeB2TooNew(2);
        String broken = read().replace("</list>", "<!-- note --></list>");
        write(broken);
        byte[] before = Files.readAllBytes(file());

        IllegalStateException e = assertThrows(IllegalStateException.class,
                () -> repository().save(B1, List.of(new ResolvedBaseVersion("k1", 5)), 9, 111L));

        assertTrue(e.getMessage().contains("newer release"), e.getMessage());
        assertArrayEquals(before, Files.readAllBytes(file()));
    }
}
