package io.jenkins.plugins.jobconfigchain.ui;

import org.jenkinsci.plugins.workflow.job.WorkflowJob;
import io.jenkins.plugins.jobconfigchain.model.BaseConfigReference;
import io.jenkins.plugins.jobconfigchain.model.ConfigSet;
import io.jenkins.plugins.jobconfigchain.model.ConfigSetRole;
import io.jenkins.plugins.jobconfigchain.model.ContentType;
import io.jenkins.plugins.jobconfigchain.persistence.ConfigSetRepository;
import net.sf.json.JSONObject;
import org.htmlunit.html.HtmlAnchor;
import org.htmlunit.html.HtmlPage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.jvnet.hudson.test.JenkinsRule;
import org.jvnet.hudson.test.junit.jupiter.WithJenkins;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The delete / restore / purge lifecycle as it is actually reachable: through the page objects the
 * browser talks to, not through the repository underneath.
 *
 * <p>The refusals matter more than the happy paths here. Every one of them is a place where a wrong
 * answer is silent - a Config Set that vanishes while a job still needs it, an archive overwritten
 * by a page that thought it was creating something new, or a name check that only ever ran in the
 * browser. Each test below names the thing that would otherwise go unnoticed.</p>
 *
 * <p>Endpoints are called directly in Java rather than driven through the browser. These are
 * {@code @JavaScriptMethod}s with no classic {@code do*} sibling, so a direct call IS the
 * production path - the same code a proxy call reaches.</p>
 */
@WithJenkins
@org.junit.jupiter.api.Tag("current")
public class ConfigSetLifecycleUiTest {

    private JenkinsRule jenkins;

    @BeforeEach
    public void setUp(JenkinsRule rule) {
        jenkins = rule;
    }

    /**
     * Built on demand, never as a field initializer: the constructor runs before the JenkinsRule
     * has started a controller, and this repository resolves JENKINS_HOME through Jenkins.get().
     */
    private ConfigSetRepository repository() {
        return new ConfigSetRepository();
    }

    /**
     * A web client with scripting off, for the tests that assert on rendered markup.
     *
     * <p>These pages embed the Monaco editor, whose bundle HtmlUnit's JavaScript engine cannot
     * parse at all. Executing it is also beside the point here: what is being asserted is what the
     * server rendered, and the behaviour that does need a running script is covered by the
     * endpoint tests above, which call the same methods the browser would.</p>
     */
    private JenkinsRule.WebClient markupClient() {
        JenkinsRule.WebClient wc = jenkins.createWebClient();
        wc.getOptions().setJavaScriptEnabled(false);
        return wc;
    }

    private ConfigSet seed(String projectKey) {
        ConfigSet set = new ConfigSet(projectKey, ConfigSetRole.COMMON, null, "Common", ContentType.JSON);
        int v1 = set.addVersion("{\"a\":1}", "initial", "alice", 1L);
        set.addVersion("{\"a\":2}", "second", "bob", 2L);
        set.activate(v1);
        set.putSecretManifestEntry("db.password", "cred-id");
        repository().save(set);
        return set;
    }

    private CommonConfigSetPage page(String projectKey) {
        return new CommonConfigSetPage(projectKey, repository());
    }

    private JSONObject confirm(String name) {
        JSONObject payload = new JSONObject();
        payload.put("confirmName", name);
        return payload;
    }

    /** A job whose versions name the given keys, activating the version at {@code activeIndex}. */
    private void jobReferencing(String jobName, List<String> keyPerVersion, int activeIndex)
            throws Exception {
        WorkflowJob job = jenkins.createProject(WorkflowJob.class, jobName);
        JobConfigTemplateProperty property = new JobConfigTemplateProperty();
        List<Integer> numbers = new ArrayList<>();
        for (String key : keyPerVersion) {
            List<BaseConfigReference> chain = new ArrayList<>();
            if (key != null) {
                chain.add(BaseConfigReference.active(key));
            }
            numbers.add(property.addVersion("{}", "seed", "alice", 1L, chain, "JSON"));
        }
        property.activate(numbers.get(activeIndex));
        job.addProperty(property);
    }

    // ---- Refusals -------------------------------------------------------------------------------

    @Test
    public void deleteIsRefusedWhenTheTypedNameDoesNotMatch() throws Exception {
        seed("typo-app");

        // The browser compares the typed name too, but that is presentation: this endpoint is a
        // real URL and is reachable without the page at all.
        JSONObject result = page("typo-app").jsDeleteConfigSet(confirm("typo-ap").toString());

        assertFalse(result.getBoolean("ok"));
        assertEquals("NAME_MISMATCH", result.getString("errorCode"));
        assertNotNull(repository().findCommon("typo-app"), "nothing may have been withdrawn");
    }

    @Test
    public void deleteIsRefusedWhileAJobIsUsingItRightNow() throws Exception {
        seed("in-use-app");
        jobReferencing("uses-it", List.of("in-use-app"), 0);

        JSONObject result = page("in-use-app").jsDeleteConfigSet(confirm("in-use-app").toString());

        assertFalse(result.getBoolean("ok"));
        assertEquals("REFERENCED", result.getString("errorCode"));
        assertEquals("uses-it", result.getJSONArray("activeJobs").getJSONObject(0).getString("fullName"),
                "the operator must be told which job, not merely that something blocks it");
        assertNotNull(repository().findCommon("in-use-app"));
    }

    @Test
    public void deleteIsAllowedWhenOnlyAnOlderJobVersionNamesIt() throws Exception {
        seed("historical-app");
        // v1 names it, v2 does not, v2 is active. Nothing breaks today, and withdrawal is
        // reversible - so this must go through, with the fact still reported.
        jobReferencing("rolled-forward", java.util.Arrays.asList("historical-app", null), 1);

        JSONObject preflight = page("historical-app").jsDeletePreflight();
        assertFalse(preflight.getBoolean("blocked"),
                "an old reference must not block a reversible withdrawal");
        assertEquals(1, preflight.getJSONArray("historicalJobs").size(),
                "but it must still be reported, because a rollback would fail");

        JSONObject result = page("historical-app").jsDeleteConfigSet(confirm("historical-app").toString());
        assertTrue(result.getBoolean("ok"));
        assertNull(repository().findCommon("historical-app"));
    }

    @Test
    public void purgeIsRefusedWhenEvenAnOldJobVersionNamesIt() throws Exception {
        seed("historical-app");
        jobReferencing("rolled-forward", java.util.Arrays.asList("historical-app", null), 1);
        page("historical-app").jsDeleteConfigSet(confirm("historical-app").toString());

        // The asymmetry with the test above is the whole policy: there is no restore after a purge
        // to repair a rollback it would have broken.
        JSONObject result = page("historical-app").jsPurgeConfigSet(confirm("historical-app").toString());

        assertFalse(result.getBoolean("ok"));
        assertEquals("REFERENCED", result.getString("errorCode"));
        assertNotNull(repository().findCommonIncludingDeleted("historical-app"),
                "the record must survive a refused purge");
    }

    @Test
    public void purgeIsRefusedForAConfigSetThatIsStillLive() throws Exception {
        seed("live-app");

        JSONObject result = page("live-app").jsPurgeConfigSet(confirm("live-app").toString());

        assertFalse(result.getBoolean("ok"));
        assertEquals("NOT_DELETED", result.getString("errorCode"));
        assertNotNull(repository().findCommon("live-app"));
    }

    // ---- The archive-clobbering hazard ----------------------------------------------------------

    @Test
    public void bindingASecretOnADeletedPageIsRefusedAndLeavesTheArchiveIntact() throws Exception {
        seed("withdrawn-app");
        page("withdrawn-app").jsDeleteConfigSet(confirm("withdrawn-app").toString());

        // addSecret creates a brand-new ConfigSet when the live lookup returns null - which a
        // withdrawn record now does. Without the guard this would write an empty record over two
        // versions of history.
        JSONObject result = page("withdrawn-app")
                .jsAddSecret("{\"path\":\"new.secret\",\"credentialId\":\"cred-id\"}");

        assertFalse(result.getBoolean("ok"));
        assertEquals("DELETED", result.getString("errorCode"));

        ConfigSet survivor = repository().findCommonIncludingDeleted("withdrawn-app");
        assertEquals(2, survivor.getVersions().size(), "the archived history must be untouched");
        assertTrue(survivor.isDeleted());
    }

    @Test
    public void savingOverADeletedNameIsRefused() throws Exception {
        seed("withdrawn-app");
        page("withdrawn-app").jsDeleteConfigSet(confirm("withdrawn-app").toString());

        // What creating a new Config Set with a withdrawn name amounts to: this page is reached for
        // any key, and a save is how a Config Set comes into being.
        JSONObject result = page("withdrawn-app")
                .jsSave("{\"content\":\"{}\",\"note\":\"new\",\"activate\":false}");

        assertFalse(result.getBoolean("ok"));
        assertEquals(2, repository().findCommonIncludingDeleted("withdrawn-app").getVersions().size());
    }

    // ---- Bug fix regression guard (2026-09-28) ---------------------------------------------------
    //
    // Live-browser QA found that a Config Set's very first successful Save left the page's "does
    // not exist yet" banner and Delete button stale (both still reflected the pre-save state) until
    // a full page reload — the in-place-update save handler applied the returned version list, but
    // never told the client the record had just started existing. This test proves the ROOT CAUSE
    // fix at the source: jsSave's JSON response now carries an "exists" field the client can act on
    // (see CommonConfigSetPage/index.js's applyConfigSetNowExists, wired into saveClicked). The
    // client-side reveal-the-banner/button behavior itself is covered separately, by content
    // assertions on the served index.js/index.jelly in ConfigTemplatesUiTest — HtmlUnit cannot
    // reliably drive this page's live Monaco-editor-backed save button, exactly as this project's
    // other UI tests already document for comparable in-place-update flows.

    @Test
    public void jsSave_onAConfigSetsFirstSave_reportsExistsTrueInTheResponse() throws Exception {
        CommonConfigSetPage page = page("first-save-exists-check");
        assertFalse(page.isExists(), "must start unsaved for this test to be meaningful");

        JSONObject result = page.jsSave("{\"content\":\"{}\",\"note\":\"first\",\"activate\":false}");

        assertTrue(result.getBoolean("ok"));
        assertTrue(result.getBoolean("exists"), "the very first successful save must report that "
                + "the Config Set now exists, so the client can reveal the Delete button and hide "
                + "the \"does not exist yet\" banner without a page reload");
        assertTrue(page("first-save-exists-check").isExists(), "and the record must actually exist "
                + "server-side, confirming this isn't a client-only flag");
    }

    @Test
    public void jsSave_onASubsequentSave_stillReportsExistsTrue() throws Exception {
        seed("already-exists-check");

        JSONObject result = page("already-exists-check")
                .jsSave("{\"content\":\"{\\\"a\\\":9}\",\"note\":\"second\",\"activate\":false}");

        assertTrue(result.getBoolean("ok"));
        assertTrue(result.getBoolean("exists"), "a save on an already-existing Config Set must "
                + "still report exists:true - the client's reveal logic is a harmless no-op the "
                + "second time, but the field itself must stay accurate");
    }

    // ---- Happy paths ----------------------------------------------------------------------------

    @Test
    public void deleteKeepsTheHistoryAndRestorePutsItBackWhole() throws Exception {
        seed("round-trip-app");

        assertTrue(page("round-trip-app").jsDeleteConfigSet(confirm("round-trip-app").toString())
                .getBoolean("ok"));

        ConfigSet withdrawn = repository().findCommonIncludingDeleted("round-trip-app");
        assertTrue(withdrawn.isDeleted());
        assertEquals(2, withdrawn.getVersions().size());
        assertEquals("cred-id", withdrawn.getSecretsManifest().get("db.password"));
        assertNull(repository().findCommon("round-trip-app"), "it must be gone from the live inventory");

        assertTrue(page("round-trip-app").jsRestoreConfigSet().getBoolean("ok"));

        ConfigSet restored = repository().findCommon("round-trip-app");
        assertNotNull(restored);
        assertEquals(2, restored.getVersions().size());
        assertEquals(1, restored.getActiveVersionNumber());
        assertEquals("cred-id", restored.getSecretsManifest().get("db.password"));
    }

    @Test
    public void purgeFreesTheNameForReuse() throws Exception {
        seed("purge-app");
        page("purge-app").jsDeleteConfigSet(confirm("purge-app").toString());

        assertTrue(page("purge-app").jsPurgeConfigSet(confirm("purge-app").toString())
                .getBoolean("ok"));

        assertNull(repository().findCommonIncludingDeleted("purge-app"));
        // And the name is creatable again, which is what makes purge the way out of a reserved one.
        seed("purge-app");
        assertNotNull(repository().findCommon("purge-app"));
    }

    // ---- Rendering ------------------------------------------------------------------------------

    @Test
    @Tag("current")
    public void theDeleteButtonRendersOnALiveConfigSetAndNotOnAnAbsentOne() throws Exception {
        seed("rendered-app");

        HtmlPage live = markupClient().goTo("manage/configChains/rendered-app/");
        assertNotNull(live.getElementById("deleteConfigSetBtn"),
                "a live Config Set offers the delete action");

        HtmlPage absent = markupClient().goTo("manage/configChains/never-created/");
        assertNull(absent.getElementById("deleteConfigSetBtn"),
                "there is nothing to delete before the first save");
    }

    @Test
    @Tag("current")
    public void aDeletedPageOffersRestoreAndPurgeAndNeverTheCreateItNotice() throws Exception {
        seed("withdrawn-app");
        page("withdrawn-app").jsDeleteConfigSet(confirm("withdrawn-app").toString());

        HtmlPage rendered = markupClient().goTo("manage/configChains/withdrawn-app/");
        String text = rendered.asNormalizedText();

        assertNotNull(rendered.getElementById("restoreConfigSetBtn"));
        assertNotNull(rendered.getElementById("purgeConfigSetBtn"));
        assertNull(rendered.getElementById("deleteConfigSetBtn"),
                "a withdrawn Config Set must not offer deletion again");
        // The important one: rendering "does not exist yet - Save creates it" over an archive is an
        // invitation to clobber it, which is exactly what reserving the name prevents.
        assertFalse(text.contains("Save creates it"),
                "the does-not-exist-yet notice must never appear on a withdrawn Config Set");
        assertTrue(text.contains("initial"), "and its history must still be visible");
    }

    @Test
    @Tag("current")
    public void theJobPageNeverOffersDeletion() throws Exception {
        WorkflowJob job = jenkins.createProject(WorkflowJob.class, "untouched-job");

        HtmlPage rendered = markupClient().goTo("job/" + job.getName() + "/configChains/");

        assertNull(rendered.getElementById("deleteConfigSetBtn"),
                "deletion is a global Config Set action only");
    }

    @Test
    public void theListShowsDeletedSetsSeparatelyFromLiveOnes() throws Exception {
        seed("still-live");
        seed("withdrawn-app");
        page("withdrawn-app").jsDeleteConfigSet(confirm("withdrawn-app").toString());

        HtmlPage list = markupClient().goTo("manage/configChains/");

        assertNotNull(list.getElementById("showDeletedToggle"),
                "the toggle appears only when something is deleted");
        assertNotNull(list.getElementById("deletedRowsTemplate"),
                "the deleted rows ride in an inert template, out of the sortable table");
        assertTrue(list.asXml().contains("withdrawn-app"));
    }

    // UI-41: stable id hooks for the deleted-row buttons (unique per project key) and the banner.
    @Test
    @Tag("current")
    public void deletedRowRestoreAndPurgeButtonsCarryIdsUniquePerProjectKey() throws Exception {
        seed("withdrawn-one");
        seed("withdrawn-two");
        page("withdrawn-one").jsDeleteConfigSet(confirm("withdrawn-one").toString());
        page("withdrawn-two").jsDeleteConfigSet(confirm("withdrawn-two").toString());

        String html = markupClient().goTo("manage/configChains/").getWebResponse().getContentAsString();

        for (String key : List.of("withdrawn-one", "withdrawn-two")) {
            assertTrue(html.contains("id=\"restoreBtn-" + key + "\""), "restore hook for " + key);
            assertTrue(html.contains("id=\"purgeBtn-" + key + "\""), "purge hook for " + key);
        }
    }

    @Test
    @Tag("current")
    public void deletedPageBannerCarriesAnIdAndALivePageHasNone() throws Exception {
        seed("withdrawn-app");
        seed("live-app");
        page("withdrawn-app").jsDeleteConfigSet(confirm("withdrawn-app").toString());

        assertNotNull(markupClient().goTo("manage/configChains/withdrawn-app/").getElementById("deletedSetBanner"));
        assertNull(markupClient().goTo("manage/configChains/live-app/").getElementById("deletedSetBanner"));
    }

    // BUG-30: the common page renders the shared editorBlock (single layout), no private copy.
    @Test
    @Tag("current")
    public void commonPageRendersTheSharedEditorBlockWithUnifiedIds() throws Exception {
        seed("shared-editor");

        HtmlPage rendered = markupClient().goTo("manage/configChains/shared-editor/");

        assertNotNull(rendered.getElementById("generateTemplateBtn"), "unified Generate Template id");
        assertNull(rendered.getElementById("modeGenerateBtn"), "the old private-copy id is gone");
        for (String id : List.of("modeEditBtn", "monacoEditor", "contentTypeRow", "compareBanner",
                "generateBanner", "noteField", "saveBtn", "saveActivateBtn")) {
            assertNotNull(rendered.getElementById(id), "common page keeps " + id);
        }
        assertNull(rendered.getElementById("discardAllBtn"), "the job page's merge-only controls stay off the common page");
        assertNull(rendered.getElementById("mergeLayout"), "no three-pane merge layout on the common page");
    }

    @Test
    public void theFlashBannerOnlyEchoesAKeyThatIsReallyDeleted() throws Exception {
        seed("withdrawn-app");
        page("withdrawn-app").jsDeleteConfigSet(confirm("withdrawn-app").toString());

        HtmlPage real = markupClient().goTo("manage/configChains/?deleted=withdrawn-app");
        assertTrue(real.asNormalizedText().contains("withdrawn-app"));

        // Validated against the repository rather than echoed, so a hand-typed parameter renders
        // nothing at all.
        HtmlPage invented = markupClient().goTo("manage/configChains/?deleted=never-existed");
        assertFalse(invented.asNormalizedText().contains("never-existed"));
    }

    // ---- BUG-05: cross-links between a project's common page and its job pages -------------------
    // The env Config Set role was removed (2026-09-14), so a job's own Config Chains page is the
    // per-environment editor. These pin the two directions of the click-through path by the hrefs a
    // browser would follow, not by the markup's structure.

    @Test
    @Tag("current")
    public void commonPageLinksEachJobThatUsesItToThatJobsConfigChainsPage() throws Exception {
        seed("linked-project");
        jobReferencing("consumer-of-linked", List.of("linked-project"), 0);
        jobReferencing("unrelated-job", List.of("other-project"), 0);

        HtmlPage common = markupClient().goTo("manage/configChains/linked-project/");

        assertNotNull(common.getElementById("usedByList"), "a job that uses this Config Set must be listed");
        List<String> hrefs = hrefsOf(common);
        assertTrue(hrefs.stream().anyMatch(h -> h.endsWith("/job/consumer-of-linked/configChains/")),
                "the common page must link to the using job's Config Chains page: " + hrefs);
        assertFalse(hrefs.stream().anyMatch(h -> h.contains("/job/unrelated-job/")),
                "a job that does not name this Config Set must not be listed: " + hrefs);
    }

    @Test
    @Tag("current")
    public void commonPageSaysSoAndLinksNothingWhenNoJobUsesIt() throws Exception {
        seed("lonely-project");

        HtmlPage common = markupClient().goTo("manage/configChains/lonely-project/");

        assertNotNull(common.getElementById("usedByNone"), "the empty state must say no job uses it");
        assertNull(common.getElementById("usedByList"), "there must be no job link to render");
    }

    @Test
    @Tag("current")
    public void jobPageLinksBackToEachCommonConfigSetItsActiveChainNames() throws Exception {
        seed("parent-project");
        jobReferencing("child-job", List.of("parent-project"), 0);

        HtmlPage job = markupClient().goTo("job/child-job/configChains/");

        assertNotNull(job.getElementById("commonConfigSetLinks"),
                "a job whose active chain names a common Config Set must show the back-link row");
        List<String> hrefs = hrefsOf(job);
        assertTrue(hrefs.stream().anyMatch(h -> h.endsWith("/configChains/parent-project/")),
                "the job page must link back to its common Config Set's editor: " + hrefs);
    }

    @Test
    @Tag("current")
    public void jobPageShowsNoBackLinkWhenItInheritsFromNoCommonConfigSet() throws Exception {
        WorkflowJob job = jenkins.createProject(WorkflowJob.class, "no-chain-job");

        HtmlPage rendered = markupClient().goTo("job/" + job.getName() + "/configChains/");

        assertNull(rendered.getElementById("commonConfigSetLinks"),
                "with an empty base chain there is no common Config Set to link back to");
    }

    /** Every link target on the page, as rendered. */
    private static List<String> hrefsOf(HtmlPage page) {
        List<String> hrefs = new ArrayList<>();
        for (HtmlAnchor anchor : page.getAnchors()) {
            hrefs.add(anchor.getHrefAttribute());
        }
        return hrefs;
    }
}
