package io.jenkins.plugins.jobconfigchain.safetynet;

import io.jenkins.plugins.jobconfigchain.model.BaseConfigReference;
import io.jenkins.plugins.jobconfigchain.model.ConfigDeploymentBinding;
import io.jenkins.plugins.jobconfigchain.model.ConfigSet;
import io.jenkins.plugins.jobconfigchain.model.ConfigSetRole;
import io.jenkins.plugins.jobconfigchain.model.ConfigSetVersion;
import io.jenkins.plugins.jobconfigchain.model.ContentType;
import io.jenkins.plugins.jobconfigchain.model.JobConfigTemplateVersion;
import io.jenkins.plugins.jobconfigchain.model.ResolvedBaseVersion;
import io.jenkins.plugins.jobconfigchain.persistence.ConfigDeploymentBindingRepository;
import io.jenkins.plugins.jobconfigchain.persistence.ConfigSetRepository;
import io.jenkins.plugins.jobconfigchain.ui.JobConfigTemplateProperty;
import org.jenkinsci.plugins.workflow.job.WorkflowJob;
import org.jenkinsci.plugins.workflow.job.WorkflowRun;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.jvnet.hudson.test.JenkinsRule;
import org.jvnet.hudson.test.junit.jupiter.WithJenkins;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;

import static io.jenkins.plugins.jobconfigchain.safetynet.ChainTestKit.PLACEHOLDER;
import static io.jenkins.plugins.jobconfigchain.safetynet.ChainTestKit.addBaseVersion;
import static io.jenkins.plugins.jobconfigchain.safetynet.ChainTestKit.addOverrideVersion;
import static io.jenkins.plugins.jobconfigchain.safetynet.ChainTestKit.attachOverride;
import static io.jenkins.plugins.jobconfigchain.safetynet.ChainTestKit.chainOf;
import static io.jenkins.plugins.jobconfigchain.safetynet.ChainTestKit.echoText;
import static io.jenkins.plugins.jobconfigchain.safetynet.ChainTestKit.logValue;
import static io.jenkins.plugins.jobconfigchain.safetynet.ChainTestKit.newPipelineJob;
import static io.jenkins.plugins.jobconfigchain.safetynet.ChainTestKit.runOk;
import static io.jenkins.plugins.jobconfigchain.safetynet.ChainTestKit.seedBase;
import static io.jenkins.plugins.jobconfigchain.safetynet.ChainTestKit.seedBaseWithSecret;
import static io.jenkins.plugins.jobconfigchain.safetynet.ChainTestKit.seedCredential;
import static io.jenkins.plugins.jobconfigchain.safetynet.ChainTestKit.substitute;
import static io.jenkins.plugins.jobconfigchain.safetynet.ChainTestKit.writeText;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Characterization net for UI-42 (schema-version framework): pins what the five owner processes do
 * with stored records today, so the same net run after the framework proves nothing observable moved.
 *
 * <p>Process mapping (space instructions HARD RULE): 1 resolution, 2 base editing and versioning,
 * 3 job override, 4 deploy steps, 5 redeploy replay. Every test reads persisted state back through a
 * FRESH repository instance or a Jenkins reload, so it exercises the load path the framework changes.</p>
 *
 * <p>The net asserts only on observable behaviour (loaded values, step output, record lifecycle). It never
 * asserts on the raw XML bytes of a saved record: those change by design when the schema version is
 * written. Fixtures for "records saved by an older release" are built by removing elements from a file
 * the current code saved, which is exactly what such a file lacks.</p>
 *
 * <p>Characterization test: green on current code, must stay green after the framework.</p>
 */
@WithJenkins
@Tag("current")
public class SchemaCharacterizationNetTest {

    private static final String FILE = "app.cfg";
    private static final String OUT = "TXT";

    private JenkinsRule j;

    @BeforeEach
    public void setUp(JenkinsRule rule) {
        j = rule;
    }

    private File storedSet(String projectKey) {
        return new File(new File(j.jenkins.getRootDir(), "config-template-sync"), projectKey + "--common.xml");
    }

    /** Removes every {@code <element>} (self-closing or with children) from a stored file; the fixture must change. */
    private static void removeElements(File xmlFile, String element) throws IOException {
        String xml = Files.readString(xmlFile.toPath(), StandardCharsets.UTF_8);
        String stripped = xml.replaceAll(
                "(?s)<" + element + "\\b[^>]*/>|<" + element + "\\b[^>]*>.*?</" + element + ">", "");
        assertNotEquals(xml, stripped, "the fixture must really lack <" + element + ">");
        Files.writeString(xmlFile.toPath(), stripped, StandardCharsets.UTF_8);
    }

    /**
     * Turns a stored file into what a release older than the schema version wrote: no {@code <schemaVersion>}
     * on the record or on any nested version. Without this the stripped file still says version 1 and the
     * 0-to-1 migrator rightly does not run (AC-9).
     */
    private static void asVersionZero(File xmlFile) throws IOException {
        String xml = Files.readString(xmlFile.toPath(), StandardCharsets.UTF_8);
        String stripped = xml.replaceAll("\\s*<schemaVersion>[^<]*</schemaVersion>", "");
        assertNotEquals(xml, stripped, "the fixture must really lack <schemaVersion>");
        Files.writeString(xmlFile.toPath(), stripped, StandardCharsets.UTF_8);
    }

    // ---- Process 2: base editing and versioning ----

    @Test
    public void editing_aSavedSetReloadsWithEveryVersionFieldAndKeepsAppendOnlyNumbering() {
        ConfigSet set = new ConfigSet("net-edit", ConfigSetRole.COMMON, null, "Net Edit", ContentType.JSON);
        set.putSecretManifestEntry("Pw", "cred-1");
        int v1 = set.addVersion("{\"Pw\":\"" + PLACEHOLDER + "\",\"A\":1}", "first", "alice", 1000L);
        int v2 = set.addVersion("{\"Pw\":\"" + PLACEHOLDER + "\",\"A\":2}", "second", "bob", 2000L);
        set.activate(v2);
        set.activate(v1);
        new ConfigSetRepository().save(set);

        ConfigSet loaded = new ConfigSetRepository().findCommon("net-edit");

        assertNotNull(loaded);
        assertEquals("net-edit", loaded.getProjectKey());
        assertEquals("Net Edit", loaded.getDisplayName());
        assertEquals(ContentType.JSON, loaded.getContentType());
        assertEquals("cred-1", loaded.getSecretsManifest().get("Pw"));
        assertEquals(v1, loaded.getActiveVersionNumber(), "rollback pointer survives the reload");
        assertEquals(2, loaded.getVersions().size());
        ConfigSetVersion second = loaded.getVersion(v2);
        assertEquals("{\"Pw\":\"" + PLACEHOLDER + "\",\"A\":2}", second.getContentJson());
        assertEquals("second", second.getNote());
        assertEquals("bob", second.getAuthor());
        assertEquals(2000L, second.getTimestampEpochMillis());
        assertNotNull(second.getBaseChain());
        assertTrue(second.getBaseChain().isEmpty());
        assertFalse(second.isExplicitlyStandalone());

        int v3 = loaded.addVersion("{\"Pw\":\"" + PLACEHOLDER + "\",\"A\":3}", "third", "carol", 3000L);
        new ConfigSetRepository().save(loaded);
        ConfigSet afterAppend = new ConfigSetRepository().findCommon("net-edit");
        assertEquals(3, v3, "version numbers are monotonic across a reload");
        assertEquals(3, afterAppend.getVersions().size());
        assertEquals("first", afterAppend.getVersion(v1).getNote(), "earlier versions are never rewritten");
    }

    @Test
    public void editing_softDeleteAndRestoreKeepTheWholeHistoryAndOnlyLiveSetsAreListed() {
        ConfigSet seeded = seedBase("net-life", "{\"A\":1}");
        addBaseVersion("net-life", "{\"A\":2}", "two", true);
        ConfigSetRepository repository = new ConfigSetRepository();

        repository.softDeleteCommon("net-life", "admin", 5000L);

        ConfigSetRepository fresh = new ConfigSetRepository();
        assertNull(fresh.findCommon("net-life"), "a deleted set resolves as missing");
        ConfigSet deleted = fresh.findCommonIncludingDeleted("net-life");
        assertNotNull(deleted);
        assertTrue(deleted.isDeleted());
        assertEquals("admin", deleted.getDeletion().getDeletedBy());
        assertEquals(2, deleted.getVersions().size());
        assertTrue(fresh.listAllCommon().stream().noneMatch(s -> s.getProjectKey().equals("net-life")));
        assertTrue(fresh.listDeletedCommon().stream().anyMatch(s -> s.getProjectKey().equals("net-life")));

        fresh.restoreCommon("net-life");

        ConfigSet restored = new ConfigSetRepository().findCommon("net-life");
        assertNotNull(restored);
        assertFalse(restored.isDeleted());
        assertEquals(2, restored.getVersions().size());
        assertEquals(2, restored.getActiveVersionNumber());
        assertEquals(seeded.getProjectKey(), restored.getProjectKey());
        assertThrows(IllegalStateException.class, () -> new ConfigSetRepository().purgeCommon("net-life"),
                "a live set is never purged");
    }

    @Test
    public void editing_aRecordSavedWithoutContentTypeLoadsAsJsonWithItsHistory() throws Exception {
        seedBase("net-legacy-ct", "{\"A\":1}");
        removeElements(storedSet("net-legacy-ct"), "contentType");
        asVersionZero(storedSet("net-legacy-ct"));

        ConfigSet loaded = new ConfigSetRepository().findCommon("net-legacy-ct");

        assertNotNull(loaded);
        assertEquals(ContentType.JSON, loaded.getContentType());
        assertEquals("{\"A\":1}", loaded.getActiveVersion().getContentJson());
    }

    @Test
    public void editing_aVersionSavedWithoutBaseChainLoadsWithAnEmptyListAndCanBeSavedAgain() throws Exception {
        seedBase("net-legacy-bc", "{\"A\":1}");
        removeElements(storedSet("net-legacy-bc"), "baseChain");
        asVersionZero(storedSet("net-legacy-bc"));

        ConfigSet loaded = new ConfigSetRepository().findCommon("net-legacy-bc");

        assertNotNull(loaded);
        ConfigSetVersion version = loaded.getVersion(1);
        assertNotNull(version.getBaseChain(), "never null after load");
        assertTrue(version.getBaseChain().isEmpty());
        assertFalse(version.isExplicitlyStandalone());
        assertEquals("{\"A\":1}", version.getContentJson());

        int next = loaded.addVersion("{\"A\":2}", "later", "alice", 9L);
        new ConfigSetRepository().save(loaded);
        ConfigSet again = new ConfigSetRepository().findCommon("net-legacy-bc");
        assertEquals(2, next);
        assertEquals(2, again.getVersions().size());
        assertTrue(again.getVersion(1).getBaseChain().isEmpty());
    }

    // ---- Process 1: config chain resolution (through the stored-record load path) ----

    @Test
    public void resolution_aBaseSavedByAnOlderReleaseResolvesExactlyAsJson() throws Exception {
        seedBase("net-res-a", "{\"Db\":{\"Host\":\"h1\"}}");
        removeElements(storedSet("net-res-a"), "contentType");
        removeElements(storedSet("net-res-a"), "baseChain");
        asVersionZero(storedSet("net-res-a"));
        WorkflowJob job = newPipelineJob(j, "net-res-job");
        attachOverride(job, "{\"Own\":\"o1\"}", chainOf(BaseConfigReference.active("net-res-a")), null);

        WorkflowRun run = runOk(j, job, writeText(FILE, "host=#{Db.Host}# own=#{Own}#"),
                substitute("file: '" + FILE + "'"), echoText(OUT, FILE));

        assertEquals("host=h1 own=o1", logValue(j, run, OUT));
    }

    // ---- Process 3: job override ----

    @Test
    public void override_versionsActiveNumberAndChainSurviveAJenkinsReload() throws Exception {
        seedBase("net-ovr-base", "{\"Db\":1}");
        WorkflowJob job = newPipelineJob(j, "net-ovr");
        List<BaseConfigReference> chain = chainOf(BaseConfigReference.pinned("net-ovr-base", 1));
        attachOverride(job, "{\"Own\":\"own-v1\"}", chain, null);
        addOverrideVersion(job, "{\"Own\":\"own-v2\"}", chainOf(), true);

        j.jenkins.reload();

        JobConfigTemplateProperty property = ChainTestKit.propertyOf(j, "net-ovr");
        assertNotNull(property);
        assertEquals(2, property.getVersions().size());
        assertEquals(2, property.getActiveVersionNumber());
        JobConfigTemplateVersion first = property.getVersion(1);
        assertEquals("{\"Own\":\"own-v1\"}", first.getContentJson());
        assertEquals(chain, first.getBaseChain());
        assertEquals("seed", first.getNote());
        assertTrue(property.getVersion(2).getBaseChain().isEmpty());
    }

    @Test
    public void override_aVersionSavedWithoutBaseChainLoadsEmptyAndStillDeploysItsOwnContent() throws Exception {
        WorkflowJob job = newPipelineJob(j, "net-ovr-legacy");
        attachOverride(job, "{\"Own\":\"own-v1\"}", chainOf(), null);
        removeElements(job.getConfigFile().getFile(), "baseChain");
        asVersionZero(job.getConfigFile().getFile());

        j.jenkins.reload();

        JobConfigTemplateProperty property = ChainTestKit.propertyOf(j, "net-ovr-legacy");
        assertNotNull(property);
        assertNotNull(property.getVersion(1).getBaseChain(), "never null after load");
        assertTrue(property.getVersion(1).getBaseChain().isEmpty());
        assertEquals("{\"Own\":\"own-v1\"}", property.getVersion(1).getContentJson());
        WorkflowJob reloaded = j.jenkins.getItemByFullName("net-ovr-legacy", WorkflowJob.class);
        WorkflowRun run = runOk(j, reloaded, writeText(FILE, "own=#{Own}#"),
                substitute("file: '" + FILE + "'"), echoText(OUT, FILE));
        assertEquals("own=own-v1", logValue(j, run, OUT));
    }

    // ---- Process 4: deploy ----

    @Test
    public void deploy_substitutesBaseOverrideAndSecretFromTheStoredRecordsAndIsRepeatable() throws Exception {
        seedCredential("net-dep-cred", "S3cr3t");
        seedBaseWithSecret("net-dep-a", "Pw", "net-dep-cred",
                "{\"Db\":{\"Host\":\"dh\"},\"Pw\":\"" + PLACEHOLDER + "\"}");
        WorkflowJob job = newPipelineJob(j, "net-dep-job");
        attachOverride(job, "{\"Own\":\"do\"}", chainOf(BaseConfigReference.active("net-dep-a")), null);
        String template = "host=#{Db.Host}# own=#{Own}# pw=#{Pw}#";

        WorkflowRun first = runOk(j, job, writeText(FILE, template), substitute("file: '" + FILE + "'"),
                echoText(OUT, FILE));
        WorkflowRun second = runOk(j, job, writeText(FILE, template), substitute("file: '" + FILE + "'"),
                echoText(OUT, FILE));

        assertEquals("host=dh own=do pw=S3cr3t", logValue(j, first, OUT));
        assertEquals(logValue(j, first, OUT), logValue(j, second, OUT));
    }

    // ---- Process 5: redeploy replay ----

    @Test
    public void replay_buildOneIsReplayedAfterBaseAndOverrideChange_andItsBindingReloadsFromDisk()
            throws Exception {
        seedBase("net-rp-a", "{\"Db\":{\"Host\":\"a1\"}}");
        WorkflowJob job = newPipelineJob(j, "net-rp-job");
        attachOverride(job, "{\"Own\":\"v1\"}", chainOf(BaseConfigReference.active("net-rp-a")), null);
        String template = "host=#{Db.Host}# own=#{Own}#";
        WorkflowRun build1 = runOk(j, job, writeText(FILE, template), substitute("file: '" + FILE + "'"),
                echoText(OUT, FILE));
        String shipped = logValue(j, build1, OUT);
        assertEquals("host=a1 own=v1", shipped);

        addBaseVersion("net-rp-a", "{\"Db\":{\"Host\":\"a2\"}}", "a2", true);
        addOverrideVersion(job, "{\"Own\":\"v2\"}", chainOf(BaseConfigReference.active("net-rp-a")), true);

        WorkflowRun replay = runOk(j, job, writeText(FILE, template),
                substitute("file: '" + FILE + "', redeployFromRun: '1'"), echoText(OUT, FILE));
        assertEquals(shipped, logValue(j, replay, OUT), "the redeploy ships exactly what build 1 shipped");

        File storeDir = new File(j.jenkins.getRootDir(), "config-template-sync");
        ConfigDeploymentBinding binding = new ConfigDeploymentBindingRepository(storeDir)
                .find(build1.getExternalizableId());
        assertNotNull(binding, "the binding is read back from disk by a fresh repository");
        assertEquals(List.of(new ResolvedBaseVersion("net-rp-a", 1)), binding.getResolvedBaseChain());
        assertEquals(1, binding.getOwnConfigVersionNumber());
    }
}
