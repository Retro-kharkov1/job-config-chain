package io.jenkins.plugins.jobconfigchain.ui;

import hudson.ExtensionList;
import io.jenkins.plugins.jobconfigchain.model.ConfigSet;
import io.jenkins.plugins.jobconfigchain.model.ConfigSetRole;
import io.jenkins.plugins.jobconfigchain.model.ContentType;
import io.jenkins.plugins.jobconfigchain.persistence.ConfigSetRepository;
import jenkins.model.Jenkins;
import org.htmlunit.html.DomElement;
import org.htmlunit.html.HtmlPage;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.jvnet.hudson.test.JenkinsRule;
import org.jvnet.hudson.test.MockAuthorizationStrategy;
import org.jvnet.hudson.test.junit.jupiter.WithJenkins;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * UI-42 item 1c: a stored Config Set this build refuses to load is a row state of the "Config Chains" list. The
 * row shows the storage key (escaped), the found and supported versions and a status, never record content, and
 * offers no link and no action button.
 */
@Tag("current")
@WithJenkins
public class ConfigTemplatesRootActionUnloadableRowTest {

    private static final String SECRET = "TOP-SECRET-CONTENT-DO-NOT-LEAK";
    private static final String ROW = "//tr[contains(@class,'ctsync-row--unloadable')]";

    private static String rootPath() {
        return "manage/" + ExtensionList.lookupSingleton(ConfigTemplatesRootAction.class).getUrlName() + "/";
    }

    private static HtmlPage open(JenkinsRule j) throws Exception {
        j.jenkins.setSecurityRealm(j.createDummySecurityRealm());
        j.jenkins.setAuthorizationStrategy(new MockAuthorizationStrategy().grant(Jenkins.ADMINISTER).everywhere().to("admin"));
        JenkinsRule.WebClient wc = j.createWebClient().login("admin");
        wc.getOptions().setJavaScriptEnabled(false);
        return wc.goTo(rootPath());
    }

    private static File storageDir() {
        return new File(Jenkins.get().getRootDir(), "config-template-sync");
    }

    private static void seed(String key) {
        ConfigSet set = new ConfigSet(key, ConfigSetRole.COMMON, null, "Name", ContentType.JSON);
        set.activate(set.addVersion("{\"v\":\"" + SECRET + "\"}", "first", "alice", 1L));
        new ConfigSetRepository().save(set);
    }

    /** Writes a copy of a saved record under {@code storageKey} with its own schemaVersion set to {@code version}. */
    private static void seedUnloadable(String storageKey, int version) throws Exception {
        seed("template");
        File source = new File(storageDir(), "template--common.xml");
        String xml = new String(Files.readAllBytes(source.toPath()), StandardCharsets.UTF_8)
                .replaceFirst("<schemaVersion>1</schemaVersion>", "<schemaVersion>" + version + "</schemaVersion>");
        Files.write(new File(storageDir(), storageKey + ".xml").toPath(), xml.getBytes(StandardCharsets.UTF_8));
        Files.delete(source.toPath());
    }

    @Test
    public void unloadableRecord_isARowWithKeyVersionsAndStatus_andNoLinkOrButton(JenkinsRule j) throws Exception {
        seed("ok");
        seedUnloadable("future--common", 2);

        HtmlPage page = open(j);

        List<?> rows = page.getByXPath(ROW);
        assertEquals(1, rows.size(), "one unloadable row");
        DomElement row = (DomElement) rows.get(0);
        assertEquals("future--common", row.getAttribute("data-storage-key"));
        String text = row.asNormalizedText();
        assertTrue(text.contains("future--common"), text);
        assertTrue(text.contains("Unloadable"), text);
        assertTrue(text.contains("2") && text.contains("1"), "found and max version shown: " + text);
        assertEquals(0, row.getByXPath(".//a").size(), "no link that would open the record");
        assertEquals(0, row.getByXPath(".//button | .//input").size(), "no action button");
        assertFalse(page.asNormalizedText().contains(SECRET), "record content is never rendered");
        assertEquals(1, page.getByXPath("//tbody//a[@href and contains(@href,'/ok/')]").size(),
                "the loadable record keeps its normal row");
    }

    @Test
    public void negativeVersion_isShownAsUnloadableToo(JenkinsRule j) throws Exception {
        seedUnloadable("broken--common", -1);

        HtmlPage page = open(j);

        assertEquals(1, page.getByXPath(ROW).size());
        assertTrue(((DomElement) page.getByXPath(ROW).get(0)).asNormalizedText().contains("-1"));
    }

    @Test
    public void storageKey_isHtmlEscapedInTheRow(JenkinsRule j) throws Exception {
        seedUnloadable("r&amp;d--common", 2);

        HtmlPage page = open(j);

        DomElement cell = (DomElement) page.getByXPath(ROW + "/td[1]").get(0);
        assertEquals("r&amp;d--common", cell.getTextContent().trim(),
                "the key is shown literally, so an unescaped entity would have been decoded to an ampersand");
    }

    @Test
    public void onlyUnloadableRecords_doNotShowTheEmptyState(JenkinsRule j) throws Exception {
        seedUnloadable("future--common", 2);

        HtmlPage page = open(j);

        assertEquals(1, page.getByXPath(ROW).size());
        assertEquals(0, page.getByXPath("//tr[contains(@class,'ctsync-empty-state-row')]").size());
    }

    @Test
    public void noUnloadableRecord_meansNoUnloadableRow(JenkinsRule j) throws Exception {
        seed("ok");

        HtmlPage page = open(j);

        assertEquals(0, page.getByXPath(ROW).size());
    }
}
