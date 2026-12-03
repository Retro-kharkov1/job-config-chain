package io.jenkins.plugins.jobconfigchain.ui;

import org.jenkinsci.plugins.workflow.job.WorkflowJob;
import io.jenkins.plugins.jobconfigchain.model.ConfigSet;
import io.jenkins.plugins.jobconfigchain.model.ConfigSetRole;
import io.jenkins.plugins.jobconfigchain.model.ContentType;
import io.jenkins.plugins.jobconfigchain.persistence.ConfigSetRepository;
import org.junit.jupiter.api.BeforeEach;
import org.kohsuke.stapler.bind.JavaScriptMethod;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.jvnet.hudson.test.JenkinsRule;
import org.jvnet.hudson.test.junit.jupiter.WithJenkins;

import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Structural guard for how the plugin's three pages load their CSS/JS and which core UI classes
 * they use: assets arrive through {@code st:adjunct} (once per page, shared + page-specific), the
 * adjunct basenames never collide with a view, and the legacy {@code setting-input}/{@code alert
 * alert-*} classes are gone from every plugin resource.
 */
@WithJenkins
public class PageAssetsStructureTest {

    private static final String PKG = "io/jenkins/plugins/jobconfigchain";
    private static final String ADJUNCTS = "adjuncts/";

    private JenkinsRule jenkins;

    @BeforeEach
    public void setUp(JenkinsRule rule) {
        jenkins = rule;
    }

    private JenkinsRule.WebClient client() {
        JenkinsRule.WebClient wc = jenkins.createWebClient();
        wc.getOptions().setJavaScriptEnabled(false);
        return wc;
    }

    private static int count(String html, String needle) {
        int n = 0;
        Matcher m = Pattern.compile(Pattern.quote(needle)).matcher(html);
        while (m.find()) {
            n++;
        }
        return n;
    }

    private void assertLoadsOnce(String html, String page, String pageStyle, String pageScript) {
        String sharedStyle = PKG + "/adjuncts/ctsyncSharedStyle.css";
        String sharedScript = PKG + "/adjuncts/ctsyncSharedScript.js";
        assertEquals(1, count(html, sharedStyle), page + ": shared stylesheet must be linked exactly once");
        assertEquals(1, count(html, sharedScript), page + ": shared script must be loaded exactly once");
        assertEquals(1, count(html, PKG + "/adjuncts/" + pageStyle + ".css"), page + ": page stylesheet exactly once");
        assertEquals(1, count(html, PKG + "/adjuncts/" + pageScript + ".js"), page + ": page script exactly once");
        // shared first, then page-specific, so the page script can rely on the shared helpers
        assertTrue(html.indexOf(sharedScript) < html.indexOf(PKG + "/adjuncts/" + pageScript + ".js"),
                page + ": shared script must precede the page script");
        assertTrue(html.indexOf(sharedStyle) < html.indexOf(PKG + "/adjuncts/" + pageStyle + ".css"),
                page + ": shared stylesheet must precede the page stylesheet");
        assertFalse(html.contains("getViewResource"), page + ": no view-resource script/link");
        assertFalse(html.contains("setting-input"), page + ": legacy setting-input class must be gone");
        assertFalse(Pattern.compile("class=\"[^\"]*\\balert alert-").matcher(html).find(),
                page + ": legacy alert alert-* classes must be gone");
    }

    @Test
    public void globalListPageLoadsItsAdjunctsOnce() throws Exception {
        String html = client().goTo("manage/configChains/").getWebResponse().getContentAsString();
        assertLoadsOnce(html, "global list", "ctsyncRootStyle", "ctsyncRootScript");
    }

    @Test
    public void commonEditorPageLoadsItsAdjunctsOnce() throws Exception {
        ConfigSet common = new ConfigSet("assets1", ConfigSetRole.COMMON, null, "Common", ContentType.JSON);
        common.activate(common.addVersion("{\"a\":1}", "seed", "seed-author", 1L));
        new ConfigSetRepository().save(common);
        String html = client().goTo("manage/configChains/assets1/").getWebResponse().getContentAsString();
        assertLoadsOnce(html, "common editor", "ctsyncCommonStyle", "ctsyncCommonScript");
    }

    @Test
    public void jobPageLoadsItsAdjunctsOnce() throws Exception {
        WorkflowJob job = jenkins.createProject(WorkflowJob.class, "assets-job");
        String html = client().goTo("job/" + job.getName() + "/configChains/").getWebResponse().getContentAsString();
        assertLoadsOnce(html, "job page", "ctsyncJobStyle", "ctsyncJobScript");
    }

    @Test
    public void adjunctBasenamesNeverShadowAView() throws Exception {
        // An adjunct name also loads <name>.jelly, so none of ours may be called index.* and none
        // may sit next to a same-named jelly.
        Path dir = Path.of("src/main/resources", PKG, "adjuncts");
        try (Stream<Path> files = Files.list(dir)) {
            for (Path f : files.toList()) {
                String name = f.getFileName().toString();
                assertFalse(name.startsWith("index."), "adjunct must not be named index.*: " + name);
                assertFalse(name.endsWith(".jelly"), "adjunct directory must hold only css/js: " + name);
            }
        }
    }

    @Test
    public void noPluginResourceUsesLegacySettingInput() throws Exception {
        List<String> offenders = new java.util.ArrayList<>();
        for (String root : List.of("src/main/resources/io", "src/main/resources/lib")) {
            try (Stream<Path> paths = Files.walk(Path.of(root))) {
                for (Path p : paths.filter(Files::isRegularFile).toList()) {
                    String n = p.getFileName().toString();
                    if (!(n.endsWith(".jelly") || n.endsWith(".css") || n.endsWith(".js") || n.endsWith(".html"))) {
                        continue;
                    }
                    if (read(p).contains("setting-input")) {
                        offenders.add(p.toString());
                    }
                }
            }
        }
        assertTrue(offenders.isEmpty(), "setting-input was replaced by jenkins-input in core 2.320: " + offenders);
    }

    @Test
    public void sharedJellyIsATaglibNotAHelperClass() throws Exception {
        assertTrue(Files.isRegularFile(Path.of("src/main/resources/lib/jobconfigchain/taglib")),
                "the shared blocks must live in a taglib (lib/jobconfigchain with a taglib marker)");
        assertFalse(Files.exists(Path.of("src/main/java", PKG, "ui/SharedBlocks.java")),
                "the st:include helper class must be gone");
        try (Stream<Path> paths = Files.walk(Path.of("src/main/resources/io"))) {
            for (Path p : paths.filter(f -> f.toString().endsWith(".jelly")).toList()) {
                assertFalse(read(p).contains("<st:include"), "page views must use the taglib: " + p);
            }
        }
    }

    // ---- BUG-01: every proxy.<name>( call in a page script resolves to a @JavaScriptMethod on its page ----

    private static final Pattern PROXY_CALL = Pattern.compile("proxy\\.([A-Za-z]+)\\(");
    private static final String COMMON_SCRIPT = PKG + "/" + ADJUNCTS + "ctsyncCommonScript.js";
    private static final String JOB_SCRIPT = PKG + "/" + ADJUNCTS + "ctsyncJobScript.js";

    private static String adjunctText(String path) throws IOException {
        try (InputStream in = PageAssetsStructureTest.class.getClassLoader().getResourceAsStream(path)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static Set<String> proxyCallsIn(String script) {
        return PROXY_CALL.matcher(script).results().map(m -> m.group(1)).collect(Collectors.toSet());
    }

    private static Set<String> javaScriptMethodNames(Class<?> pageClass) {
        return Arrays.stream(pageClass.getMethods())
                .filter(m -> m.isAnnotationPresent(JavaScriptMethod.class))
                .map(PageAssetsStructureTest::exposedName)
                .collect(Collectors.toSet());
    }

    private static String exposedName(Method method) {
        String[] declared = method.getAnnotation(JavaScriptMethod.class).name();
        return declared.length == 0 ? method.getName() : declared[0];
    }

    @Test
    @Tag("current")
    public void commonScript_everyProxyCallIsAJavaScriptMethodOnTheCommonPage() throws Exception {
        Set<String> unresolved = proxyCallsIn(adjunctText(COMMON_SCRIPT));
        unresolved.removeAll(javaScriptMethodNames(CommonConfigSetPage.class));

        assertTrue(unresolved.isEmpty(), "proxy calls with no @JavaScriptMethod on CommonConfigSetPage: " + unresolved);
    }

    @Test
    @Tag("current")
    public void jobScript_everyProxyCallIsAJavaScriptMethodOnTheJobAction() throws Exception {
        Set<String> unresolved = proxyCallsIn(adjunctText(JOB_SCRIPT));
        unresolved.removeAll(javaScriptMethodNames(ConfigTemplatesJobAction.class));

        assertTrue(unresolved.isEmpty(), "proxy calls with no @JavaScriptMethod on ConfigTemplatesJobAction: " + unresolved);
    }

    // ---- UI-09: addSecret and removeSecret update the page in place, never reload it ----

    private static String functionBody(String script, String name) {
        Matcher matcher = Pattern.compile("function " + name + "\\([^)]*\\) \\{[\\s\\S]*?\\n\\}").matcher(script);
        assertTrue(matcher.find(), name + " must be defined in the page script");
        return matcher.group();
    }

    private static void assertNoPageReloadIn(String script, String... functionNames) {
        Arrays.stream(functionNames).forEach(name ->
                assertFalse(functionBody(script, name).contains("location.reload"),
                        name + " must update the page in place, not reload it"));
    }

    @Test
    @Tag("current")
    public void commonScript_addSecretAndRemoveSecret_doNotReloadThePage() throws Exception {
        assertNoPageReloadIn(adjunctText(COMMON_SCRIPT), "addSecret", "removeSecret");
    }

    @Test
    @Tag("current")
    public void jobScript_addSecretAndRemoveSecret_doNotReloadThePage() throws Exception {
        assertNoPageReloadIn(adjunctText(JOB_SCRIPT), "addSecret", "removeSecret");
    }

    private static String read(Path p) throws IOException {
        return new String(Files.readAllBytes(p), StandardCharsets.UTF_8);
    }
}
