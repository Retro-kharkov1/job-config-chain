package io.jenkins.plugins.jobconfigchain.ui;

import hudson.ExtensionList;
import io.jenkins.plugins.jobconfigchain.model.ConfigSet;
import io.jenkins.plugins.jobconfigchain.model.ConfigSetRole;
import io.jenkins.plugins.jobconfigchain.model.ContentType;
import io.jenkins.plugins.jobconfigchain.model.ResolvedBaseVersion;
import io.jenkins.plugins.jobconfigchain.persistence.ConfigDeploymentBindingRepository;
import io.jenkins.plugins.jobconfigchain.persistence.ConfigSetRepository;
import net.sf.json.JSONObject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.jvnet.hudson.test.JenkinsRule;
import org.jvnet.hudson.test.junit.jupiter.WithJenkins;
import org.kohsuke.stapler.HttpResponse;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The withdraw and purge screens against a Config Set that a recorded deployment binding froze, and the
 * Config Key check at the URL entry. Called through the page objects, like the lifecycle tests.
 */
@WithJenkins
@Tag("current")
public class Phase9LifecycleUiTest {

    private JenkinsRule jenkins;

    @BeforeEach
    public void setUp(JenkinsRule rule) {
        jenkins = rule;
    }

    private void seedBoundSet(String key) {
        ConfigSet set = new ConfigSet(key, ConfigSetRole.COMMON, null, "Common", ContentType.JSON);
        set.activate(set.addVersion("{\"a\":1}", "initial", "alice", 1L));
        new ConfigSetRepository().save(set);
        new ConfigDeploymentBindingRepository().save("replayed-job#4",
                List.of(new ResolvedBaseVersion(key, 1)), 0, 1L);
    }

    private static JSONObject confirm(String name) {
        JSONObject payload = new JSONObject();
        payload.put("confirmName", name);
        return payload;
    }

    @Test
    @Tag("current")
    public void withdrawalWarnsAboutRecordedBindingsButIsAllowed() {
        seedBoundSet("bound-app");
        CommonConfigSetPage page = new CommonConfigSetPage("bound-app", new ConfigSetRepository());

        JSONObject preflight = page.jsDeletePreflight();

        assertTrue(preflight.getBoolean("ok"), "withdrawal is reversible, so it is not blocked: " + preflight);
        assertEquals(1, preflight.getInt("bindingCount"));
        assertEquals("replayed-job#4", preflight.getJSONArray("bindingBuilds").getString(0));
        assertFalse(preflight.getString("bindingNote").isEmpty(), "the warning text comes with the answer");

        JSONObject result = page.jsDeleteConfigSet(confirm("bound-app").toString());

        assertTrue(result.getBoolean("ok"), result.toString());
        assertTrue(new ConfigSetRepository().findCommonIncludingDeleted("bound-app").isDeleted());
    }

    @Test
    @Tag("current")
    public void purgeIsRefusedWhileARecordedBindingStillNamesTheConfigSet() {
        seedBoundSet("bound-purge");
        CommonConfigSetPage page = new CommonConfigSetPage("bound-purge", new ConfigSetRepository());
        page.jsDeleteConfigSet(confirm("bound-purge").toString());

        JSONObject preflight = page.jsPurgePreflight();
        JSONObject result = page.jsPurgeConfigSet(confirm("bound-purge").toString());

        assertTrue(preflight.getBoolean("blocked"), preflight.toString());
        assertFalse(result.getBoolean("ok"));
        assertEquals("REFERENCED", result.getString("errorCode"));
        assertEquals("replayed-job#4", result.getJSONArray("bindingBuilds").getString(0));
        assertNotNull(new ConfigSetRepository().findCommonIncludingDeleted("bound-purge"),
                "nothing may have been destroyed");
    }

    @Test
    @Tag("current")
    public void aConfigKeyWithAPathSeparatorGetsNoPage() {
        ConfigTemplatesRootAction root = ExtensionList.lookupSingleton(ConfigTemplatesRootAction.class);

        assertInstanceOf(HttpResponse.class, root.getDynamic("../escape"));
        assertInstanceOf(CommonConfigSetPage.class, root.getDynamic("shared-db"));
    }
}
