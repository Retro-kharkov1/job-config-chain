package io.jenkins.plugins.jobconfigchain.safetynet;

import hudson.model.Result;
import io.jenkins.plugins.jobconfigchain.model.BaseConfigReference;
import io.jenkins.plugins.jobconfigchain.model.ConfigSet;
import io.jenkins.plugins.jobconfigchain.model.Messages;
import io.jenkins.plugins.jobconfigchain.persistence.ConfigSetRepository;
import org.jenkinsci.plugins.workflow.job.WorkflowJob;
import org.jenkinsci.plugins.workflow.job.WorkflowRun;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.jvnet.hudson.test.JenkinsRule;
import org.jvnet.hudson.test.junit.jupiter.WithJenkins;

import static io.jenkins.plugins.jobconfigchain.safetynet.ChainTestKit.PLACEHOLDER;
import static io.jenkins.plugins.jobconfigchain.safetynet.ChainTestKit.activateBaseVersion;
import static io.jenkins.plugins.jobconfigchain.safetynet.ChainTestKit.addBaseVersion;
import static io.jenkins.plugins.jobconfigchain.safetynet.ChainTestKit.attachOverride;
import static io.jenkins.plugins.jobconfigchain.safetynet.ChainTestKit.chainOf;
import static io.jenkins.plugins.jobconfigchain.safetynet.ChainTestKit.echoText;
import static io.jenkins.plugins.jobconfigchain.safetynet.ChainTestKit.logValue;
import static io.jenkins.plugins.jobconfigchain.safetynet.ChainTestKit.newPipelineJob;
import static io.jenkins.plugins.jobconfigchain.safetynet.ChainTestKit.propertyOf;
import static io.jenkins.plugins.jobconfigchain.safetynet.ChainTestKit.run;
import static io.jenkins.plugins.jobconfigchain.safetynet.ChainTestKit.runOk;
import static io.jenkins.plugins.jobconfigchain.safetynet.ChainTestKit.saveJobVersion;
import static io.jenkins.plugins.jobconfigchain.safetynet.ChainTestKit.seedBase;
import static io.jenkins.plugins.jobconfigchain.safetynet.ChainTestKit.seedBaseWithSecret;
import static io.jenkins.plugins.jobconfigchain.safetynet.ChainTestKit.substitute;
import static io.jenkins.plugins.jobconfigchain.safetynet.ChainTestKit.writeText;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * End-to-end regressions for the assessment defects of 2026-12-04 that surface through a Job save, a
 * rollback or a Pipeline run. Valid inputs behave as the characterization net pins; each test here
 * pins only the case that used to go wrong.
 */
@WithJenkins
@Tag("current")
public class Phase9DefectsFlowTest {

    private static final String FILE = "app.cfg";
    private static final String OUT = "TXT";

    private JenkinsRule j;

    @BeforeEach
    public void setUp(JenkinsRule rule) {
        j = rule;
    }

    @Test
    @Tag("current")
    public void jobSaveWithARealValueAtABaseDeclaredSecretPathIsRefusedAndAPlaceholderIsAccepted()
            throws Exception {
        seedBaseWithSecret("p9-sec-base", "Pw", "p9-cred", "{\"Pw\":\"" + PLACEHOLDER + "\"}");
        newPipelineJob(j, "p9-sec-job");
        BaseConfigReference[] chain = {BaseConfigReference.active("p9-sec-base")};

        ChainTestKit.HttpReply refused = saveJobVersion(j, "p9-sec-job", "{\"Pw\":\"not-a-placeholder\"}",
                "real value", chain, true);

        assertFalse(refused.redirected(), "the save must be refused, status " + refused.status());
        assertNull(propertyOf(j, "p9-sec-job"), "nothing may be stored at rest");

        ChainTestKit.HttpReply accepted = saveJobVersion(j, "p9-sec-job", "{\"Pw\":\"" + PLACEHOLDER + "\"}",
                "placeholder", chain, true);

        assertTrue(accepted.redirected(), "status " + accepted.status());
        assertEquals(1, propertyOf(j, "p9-sec-job").getVersions().size());
    }

    @Test
    @Tag("current")
    public void rollbackToAVersionHoldingARealValueAtANowSecretPathIsRefused() throws Exception {
        seedBase("p9-rb-base", "{\"Pw\":\"not-a-placeholder\"}");
        addBaseVersion("p9-rb-base", "{\"Other\":\"1\"}", "clean", true);
        ConfigSetRepository repository = new ConfigSetRepository();
        ConfigSet base = repository.findCommon("p9-rb-base");
        base.putSecretManifestEntry("Pw", "p9-cred");
        repository.save(base);

        ChainTestKit.HttpReply reply = activateBaseVersion(j, "p9-rb-base", 1);

        assertFalse(reply.json().getBoolean("ok"), reply.body());
        assertTrue(reply.json().getString("error").contains("Pw"), reply.body());
        assertEquals(2, repository.findCommon("p9-rb-base").getActiveVersionNumber(),
                "the active version did not move");
    }

    @Test
    @Tag("current")
    public void redeployWhoseRecordedOwnVersionIsMissingWarnsInTheBuildLogAndStillSucceeds() throws Exception {
        seedBase("p9-miss-base", "{\"Db\":{\"Host\":\"h1\"}}");
        WorkflowJob source = newPipelineJob(j, "p9-miss-source");
        attachOverride(source, "{\"Own\":\"o1\"}", chainOf(BaseConfigReference.active("p9-miss-base")), null);
        String template = "host=#{Db.Host}#";
        runOk(j, source, writeText(FILE, template), substitute("file: '" + FILE + "'"));

        // Another Job has no own config at all, so the version the binding recorded cannot be found there.
        WorkflowJob caller = newPipelineJob(j, "p9-miss-caller");
        WorkflowRun replay = runOk(j, caller, writeText(FILE, template),
                substitute("file: '" + FILE + "', redeployFromRun: 'p9-miss-source#1'"), echoText(OUT, FILE));

        assertEquals("host=h1", logValue(j, replay, OUT), "the file is still written from the frozen chain");
        j.assertLogContains("[configTemplateSync][WARN] The deployment binding records own config v1", replay);
        j.assertLogContains("override is NOT applied", replay);
    }

    @Test
    @Tag("current")
    public void redeployWhoseOwnVersionExistsPrintsNoMissingVersionWarning() throws Exception {
        seedBase("p9-ok-base", "{\"Db\":{\"Host\":\"h1\"}}");
        WorkflowJob job = newPipelineJob(j, "p9-ok-job");
        attachOverride(job, "{\"Own\":\"o1\"}", chainOf(BaseConfigReference.active("p9-ok-base")), null);
        String template = "host=#{Db.Host}# own=#{Own}#";
        runOk(j, job, writeText(FILE, template), substitute("file: '" + FILE + "'"));

        WorkflowRun replay = runOk(j, job, writeText(FILE, template),
                substitute("file: '" + FILE + "', redeployFromRun: '1'"), echoText(OUT, FILE));

        assertEquals("host=h1 own=o1", logValue(j, replay, OUT));
        assertFalse(j.getLog(replay).contains("override is NOT applied"));
    }

    @Test
    @Tag("current")
    public void stepFailureForAWithdrawnConfigSetSaysItIsWithdrawnAndAMissingOneDoesNot() throws Exception {
        seedBase("p9-gone", "{\"Db\":{\"Host\":\"h1\"}}");
        WorkflowJob job = newPipelineJob(j, "p9-gone-job");
        attachOverride(job, "{\"Own\":\"o1\"}", chainOf(BaseConfigReference.active("p9-gone")), null);
        String template = "host=#{Db.Host}#";
        runOk(j, job, writeText(FILE, template), substitute("file: '" + FILE + "'"));
        new ConfigSetRepository().softDeleteCommon("p9-gone", "admin", 1L);
        String withdrawn = Messages.ConfigSet_Withdrawn("p9-gone");

        WorkflowRun live = run(j, job, Result.FAILURE, writeText(FILE, template),
                substitute("file: '" + FILE + "'"));
        WorkflowRun replay = run(j, job, Result.FAILURE, writeText(FILE, template),
                substitute("file: '" + FILE + "', redeployFromRun: '1'"));
        WorkflowRun useBase = run(j, job, Result.FAILURE, writeText(FILE, template),
                substitute("file: '" + FILE + "', useBase: true, configKey: 'p9-gone'"));

        j.assertLogContains(withdrawn, live);
        j.assertLogContains(withdrawn, replay);
        j.assertLogContains(withdrawn, useBase);

        WorkflowJob neverExisted = newPipelineJob(j, "p9-never-job");
        attachOverride(neverExisted, "{}", chainOf(BaseConfigReference.active("p9-never")), null);
        WorkflowRun missing = run(j, neverExisted, Result.FAILURE, writeText(FILE, template),
                substitute("file: '" + FILE + "'"));

        j.assertLogContains("No common Config Set found for projectKey 'p9-never'", missing);
        assertFalse(j.getLog(missing).contains(Messages.ConfigSet_Withdrawn("p9-never")),
                "a Config Set that never existed is not described as withdrawn");
    }
}
