package io.jenkins.plugins.jobconfigchain.safetynet;

import io.jenkins.plugins.jobconfigchain.model.BaseConfigReference;
import io.jenkins.plugins.jobconfigchain.model.ConfigDeploymentBinding;
import io.jenkins.plugins.jobconfigchain.model.ResolvedBaseVersion;
import io.jenkins.plugins.jobconfigchain.persistence.ConfigDeploymentBindingRepository;
import hudson.model.Result;
import org.jenkinsci.plugins.workflow.job.WorkflowJob;
import org.jenkinsci.plugins.workflow.job.WorkflowRun;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.jvnet.hudson.test.JenkinsRule;
import org.jvnet.hudson.test.junit.jupiter.WithJenkins;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;

import static io.jenkins.plugins.jobconfigchain.safetynet.ChainTestKit.run;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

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
import static io.jenkins.plugins.jobconfigchain.safetynet.ChainTestKit.setup;
import static io.jenkins.plugins.jobconfigchain.safetynet.ChainTestKit.substitute;
import static io.jenkins.plugins.jobconfigchain.safetynet.ChainTestKit.validate;
import static io.jenkins.plugins.jobconfigchain.safetynet.ChainTestKit.writeText;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * Safety net for business process 5 — redeploy of an older build replays the exact config that
 * build originally shipped with (build-version-pinned replay; pipeline-steps.md "Build-identity
 * pinning", user-flows.md rollback flow).
 *
 * <p>Existing coverage (ConfigChainSubstituteStepTest fr25/fr54/fr54b/fr103) proves replay of a
 * changed BASE across jobs and across builds. This class adds the combination the owner's rule is
 * really about: after the bases, the job's OWN override versions AND the job's base chain itself have
 * all changed, build #1 is still replayed byte-identically — including a secret placeholder resolved
 * from Credentials, a pinned and an active chain reference, and the replay driven through
 * {@code setup(redeployFromRun)} — and the original build's recorded binding is not disturbed.</p>
 *
 * <p>Characterization test: green on current code, must stay green after the fixes.</p>
 */
@WithJenkins
@Tag("current")
public class RedeployReplaySafetyNetTest {

    private static final String FILE = "app.cfg";
    private static final String OUT = "TXT";
    private static final String TEMPLATE = "host=#{Db.Host}# port=#{Db.Port}# own=#{Own}# pw=#{Pw}#";

    private JenkinsRule j;

    @BeforeEach
    public void setUp(JenkinsRule rule) {
        j = rule;
    }

    @Test
    public void redeployOfBuild1_replaysBasesOwnOverrideChainAndSecretExactly_afterEverythingChanged()
            throws Exception {
        seedCredential("rd-cred", "S3cr3t");
        seedBaseWithSecret("rd-a", "Pw", "rd-cred",
                "{\"Db\":{\"Host\":\"a1-host\"},\"Pw\":\"" + PLACEHOLDER + "\"}");
        seedBase("rd-b", "{\"Db\":{\"Port\":1111}}");
        WorkflowJob job = newPipelineJob(j, "rd-job");
        attachOverride(job, "{\"Own\":\"own-v1\"}",
                chainOf(BaseConfigReference.active("rd-a"), BaseConfigReference.pinned("rd-b", 1)), null);

        // Build #1: the deploy that will later be redeployed.
        WorkflowRun build1 = runOk(j, job, writeText(FILE, TEMPLATE), substitute("file: '" + FILE + "'"),
                echoText(OUT, FILE));
        String shippedByBuild1 = logValue(j, build1, OUT);
        assertEquals("host=a1-host port=1111 own=own-v1 pw=S3cr3t", shippedByBuild1);

        // Everything that can change, changes: both bases get a newer active version, the job's own
        // override gets a newer active version.
        addBaseVersion("rd-a", "{\"Db\":{\"Host\":\"a2-host\"},\"Pw\":\"" + PLACEHOLDER + "\"}", "a2", true);
        addBaseVersion("rd-b", "{\"Db\":{\"Port\":2222}}", "b2", true);
        addOverrideVersion(job, "{\"Own\":\"own-v2\"}",
                chainOf(BaseConfigReference.active("rd-a"), BaseConfigReference.pinned("rd-b", 1)), true);

        // Build #2: an ordinary deploy now ships the NEW config (so replay below is not vacuous).
        WorkflowRun build2 = runOk(j, job, writeText(FILE, TEMPLATE), substitute("file: '" + FILE + "'"),
                echoText(OUT, FILE));
        String shippedByBuild2 = logValue(j, build2, OUT);
        assertEquals("host=a2-host port=1111 own=own-v2 pw=S3cr3t", shippedByBuild2);
        assertNotEquals(shippedByBuild1, shippedByBuild2);

        // The job's base chain itself is then re-pointed (own v3 with a different chain).
        addOverrideVersion(job, "{\"Own\":\"own-v3\"}", chainOf(BaseConfigReference.active("rd-b")), true);

        // Build #3: redeploy of build 1 via the step parameter.
        WorkflowRun build3 = runOk(j, job, writeText(FILE, TEMPLATE),
                substitute("file: '" + FILE + "', redeployFromRun: '1'"), echoText(OUT, FILE));
        assertEquals(shippedByBuild1, logValue(j, build3, OUT),
                "redeploy of build 1 must replay exactly what build 1 shipped");
        j.assertLogContains("is pinned to base chain", build3);

        // Build #4: the same replay driven through setup (stored redeployFromRun), validate pinned to
        // the job version build 1 used, then zero-arg substitute.
        WorkflowRun build4 = runOk(j, job,
                setup("file: '" + FILE + "', redeployFromRun: '1'"),
                writeText(FILE, TEMPLATE),
                validate("version: 1"),
                substitute(""),
                echoText(OUT, FILE));
        assertEquals(shippedByBuild1, logValue(j, build4, OUT));

        // Recorded bindings: build 1 untouched by the replays; replays forward-chain their own binding.
        ConfigDeploymentBindingRepository bindings = new ConfigDeploymentBindingRepository();
        List<ResolvedBaseVersion> frozenChain1 = List.of(new ResolvedBaseVersion("rd-a", 1),
                new ResolvedBaseVersion("rd-b", 1));
        ConfigDeploymentBinding binding1 = bindings.find(build1.getExternalizableId());
        assertNotNull(binding1);
        assertEquals(frozenChain1, binding1.getResolvedBaseChain());
        assertEquals(1, binding1.getOwnConfigVersionNumber());

        ConfigDeploymentBinding binding2 = bindings.find(build2.getExternalizableId());
        assertNotNull(binding2);
        assertEquals(List.of(new ResolvedBaseVersion("rd-a", 2), new ResolvedBaseVersion("rd-b", 1)),
                binding2.getResolvedBaseChain());
        assertEquals(2, binding2.getOwnConfigVersionNumber());

        ConfigDeploymentBinding binding3 = bindings.find(build3.getExternalizableId());
        assertNotNull(binding3);
        assertEquals(frozenChain1, binding3.getResolvedBaseChain());
        assertEquals(1, binding3.getOwnConfigVersionNumber());
    }

    // ---- UI-42 AC-8 (replay): a binding written by a newer release is refused with a message ----

    private static final String BINDING_TAG = "io.jenkins.plugins.jobconfigchain.model.ConfigDeploymentBinding";
    private static final String VERSION_ELEMENT = "<schemaVersion>1</schemaVersion>";
    private static final String BASE_CONTENT_MARKER = "SECRET-BASE-HOST-MUST-NOT-LEAK";

    private File bindingsFile() {
        return new File(new File(j.jenkins.getRootDir(), "config-template-sync"), "deployment-bindings.xml");
    }

    /** Sets the {@code n}th (1-based) version element of the bindings file; each one-entry binding holds two. */
    private void setNthBindingVersion(int n, int version) throws Exception {
        String xml = Files.readString(bindingsFile().toPath(), StandardCharsets.UTF_8);
        int from = 0;
        int at = -1;
        for (int i = 0; i < n; i++) {
            at = xml.indexOf(VERSION_ELEMENT, from);
            assertTrue(at >= 0, "version element #" + n + " not found");
            from = at + VERSION_ELEMENT.length();
        }
        Files.writeString(bindingsFile().toPath(), xml.substring(0, at) + "<schemaVersion>" + version
                + "</schemaVersion>" + xml.substring(from), StandardCharsets.UTF_8);
    }

    private String bindingElement(String buildVersion) throws Exception {
        String xml = Files.readString(bindingsFile().toPath(), StandardCharsets.UTF_8);
        int key = xml.indexOf("<buildVersion>" + buildVersion + "</buildVersion>");
        assertTrue(key >= 0, buildVersion + " not found in " + xml);
        String endTag = "</" + BINDING_TAG + ">";
        return xml.substring(xml.lastIndexOf("<" + BINDING_TAG + ">", key),
                xml.indexOf(endTag, key) + endTag.length());
    }

    @Test
    @Tag("current")
    public void replayAgainstATooNewBinding_failsTheBuildWithTheRefusalMessage_andLeavesTheFileAlone()
            throws Exception {
        seedBase("rd-new-a", "{\"Db\":{\"Host\":\"" + BASE_CONTENT_MARKER + "\"}}");
        WorkflowJob job = newPipelineJob(j, "rd-new-job");
        attachOverride(job, "{\"Own\":\"o1\"}", chainOf(BaseConfigReference.active("rd-new-a")), null);
        String template = "host=#{Db.Host}# own=#{Own}#";
        WorkflowRun build1 = runOk(j, job, writeText(FILE, template), substitute("file: '" + FILE + "'"));
        setNthBindingVersion(2, 2);
        byte[] before = Files.readAllBytes(bindingsFile().toPath());

        WorkflowRun replay = run(j, job, Result.FAILURE, writeText(FILE, template),
                substitute("file: '" + FILE + "', redeployFromRun: '1'"));

        String log = j.getLog(replay);
        assertTrue(log.contains("[configTemplateSync]"), log);
        assertTrue(log.contains(build1.getExternalizableId()), "the message names the binding key: " + log);
        assertTrue(log.contains("schemaVersion 2"), log);
        assertTrue(log.contains("maximum supported schemaVersion 1"), log);
        assertFalse(log.contains(BASE_CONTENT_MARKER), "the message never carries record content");
        assertFalse(log.contains("TooNewSchemaException"), "a message, not a stack trace: " + log);
        assertArrayEquals(before, Files.readAllBytes(bindingsFile().toPath()), "the refusal writes nothing");
    }

    @Test
    @Tag("current")
    public void anotherJobsReplayIsUnchanged_nextToATooNewBinding_whichSurvivesItsDeploys() throws Exception {
        seedBase("rd-iso-a", "{\"Db\":{\"Host\":\"h1\"}}");
        WorkflowJob refused = newPipelineJob(j, "rd-iso-refused");
        attachOverride(refused, "{\"Own\":\"r1\"}", chainOf(BaseConfigReference.active("rd-iso-a")), null);
        WorkflowRun refusedBuild = runOk(j, refused, writeText(FILE, "host=#{Db.Host}#"),
                substitute("file: '" + FILE + "'"));
        setNthBindingVersion(2, 2);
        String tooNewBefore = bindingElement(refusedBuild.getExternalizableId());

        WorkflowJob normal = newPipelineJob(j, "rd-iso-normal");
        attachOverride(normal, "{\"Own\":\"n1\"}", chainOf(BaseConfigReference.active("rd-iso-a")), null);
        String template = "host=#{Db.Host}# own=#{Own}#";
        WorkflowRun first = runOk(j, normal, writeText(FILE, template), substitute("file: '" + FILE + "'"),
                echoText(OUT, FILE));
        addBaseVersion("rd-iso-a", "{\"Db\":{\"Host\":\"h2\"}}", "h2", true);
        WorkflowRun replay = runOk(j, normal, writeText(FILE, template),
                substitute("file: '" + FILE + "', redeployFromRun: '1'"), echoText(OUT, FILE));

        assertEquals("host=h1 own=n1", logValue(j, first, OUT));
        assertEquals(logValue(j, first, OUT), logValue(j, replay, OUT),
                "a normal binding replays byte-identically next to a too-new one");
        assertEquals(tooNewBefore, bindingElement(refusedBuild.getExternalizableId()),
                "the too-new binding is kept byte-for-byte by the other job's saves");
    }
}
