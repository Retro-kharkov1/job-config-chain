package io.jenkins.plugins.jobconfigchain.ui;

import hudson.model.Job;
import io.jenkins.plugins.jobconfigchain.model.BaseConfigReference;
import io.jenkins.plugins.jobconfigchain.model.ConfigDeploymentBinding;
import io.jenkins.plugins.jobconfigchain.model.ConfigKeyCheck;
import io.jenkins.plugins.jobconfigchain.model.ConfigSet;
import io.jenkins.plugins.jobconfigchain.model.ConfigSetRole;
import io.jenkins.plugins.jobconfigchain.model.ContentType;
import io.jenkins.plugins.jobconfigchain.model.ResolvedBaseVersion;
import io.jenkins.plugins.jobconfigchain.model.SecretPlaceholder;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Pure-logic regressions for the assessment defects of 2026-12-04 that need no controller: the
 * secret-path guards of a Job override (a base-declared path, rollback), the content type lock on a
 * refused first save, the Config Key character check and the binding-aware usage scan.
 */
@Tag("current")
public class Phase9ModelDefectsTest {

    private static final String PLACEHOLDER = SecretPlaceholder.VALUE;

    // ---- A Job override at a path a base declares secret ------------------------------------------

    @Test
    @Tag("current")
    public void jobOverrideHoldingARealValueAtABaseDeclaredSecretPathIsRefused() {
        JobConfigTemplateProperty property = new JobConfigTemplateProperty();

        IllegalArgumentException refused = assertThrows(IllegalArgumentException.class,
                () -> property.addVersion("{\"Db\":{\"Pw\":\"hunter2\"}}", "real value", "alice", 1L,
                        Collections.emptyList(), "JSON", Set.of("Db.Pw")));

        assertTrue(refused.getMessage().contains("Db.Pw"), "the message names the path: " + refused.getMessage());
        assertTrue(property.getVersions().isEmpty(), "a refused save leaves nothing behind");
    }

    @Test
    @Tag("current")
    public void jobOverrideWithThePlaceholderOrNoValueAtABaseDeclaredSecretPathIsAccepted() {
        JobConfigTemplateProperty property = new JobConfigTemplateProperty();

        int placeholder = property.addVersion("{\"Db\":{\"Pw\":\"" + PLACEHOLDER + "\"}}", "placeholder", "alice",
                1L, Collections.emptyList(), "JSON", Set.of("Db.Pw"));
        int absent = property.addVersion("{\"Other\":1}", "absent", "alice", 2L, Collections.emptyList(), "JSON",
                Set.of("Db.Pw"));

        assertEquals(1, placeholder);
        assertEquals(2, absent);
    }

    @Test
    @Tag("current")
    public void theSixArgumentAddVersionStillChecksOnlyTheOwnManifest() {
        JobConfigTemplateProperty property = new JobConfigTemplateProperty();

        int v = property.addVersion("{\"Db\":{\"Pw\":\"anything\"}}", "no manifest", "alice", 1L,
                Collections.emptyList(), "JSON");

        assertEquals(1, v);
    }

    // ---- Rollback to a version holding a real value at a now-secret path --------------------------

    @Test
    @Tag("current")
    public void configSetRefusesToActivateAVersionHoldingARealValueAtANowSecretPath() {
        ConfigSet set = new ConfigSet("proj", ConfigSetRole.COMMON, null, "Common", ContentType.JSON);
        int old = set.addVersion("{\"Db\":{\"Pw\":\"hunter2\"}}", "before the path was secret", "alice", 1L);
        int clean = set.addVersion("{\"Db\":{\"Pw\":\"" + PLACEHOLDER + "\"}}", "clean", "alice", 2L);
        set.activate(clean);
        set.putSecretManifestEntry("Db.Pw", "cred");

        IllegalArgumentException refused = assertThrows(IllegalArgumentException.class, () -> set.activate(old));

        assertTrue(refused.getMessage().contains("Db.Pw"), refused.getMessage());
        assertTrue(refused.getMessage().contains("1"), "the message names the version: " + refused.getMessage());
        assertEquals(clean, set.getActiveVersionNumber(), "the active version did not move");
        set.activate(clean);
    }

    @Test
    @Tag("current")
    public void jobOverrideRefusesToActivateAVersionHoldingARealValueAtAnInheritedSecretPath() {
        JobConfigTemplateProperty property = new JobConfigTemplateProperty();
        int old = property.addVersion("{\"Db\":{\"Pw\":\"hunter2\"}}", "old", "alice", 1L,
                List.of(BaseConfigReference.active("base")), "JSON");
        int clean = property.addVersion("{\"Db\":{\"Pw\":\"" + PLACEHOLDER + "\"}}", "clean", "alice", 2L,
                List.of(BaseConfigReference.active("base")), "JSON");
        property.activate(clean);

        assertThrows(IllegalArgumentException.class, () -> property.activate(old, Set.of("Db.Pw")));
        assertEquals(clean, property.getActiveVersionNumber());

        property.activate(old);
        assertEquals(old, property.getActiveVersionNumber(),
                "with no inherited secret path in play the plain activation is the unchanged metadata flip");
    }

    // ---- A refused first save must not lock the content type --------------------------------------

    @Test
    @Tag("current")
    public void aRefusedFirstSaveWithAnEmptyNoteDoesNotLockTheContentType() {
        JobConfigTemplateProperty property = new JobConfigTemplateProperty();

        assertThrows(IllegalArgumentException.class, () -> property.addVersion("a: 1", "  ", "alice", 1L,
                Collections.emptyList(), "YAML"));

        assertNull(property.getContentType(), "the refused save left the type unset");
        int v = property.addVersion("{\"a\":1}", "real note", "alice", 2L, Collections.emptyList(), "JSON");
        assertEquals(1, v);
        assertEquals(ContentType.JSON, property.getContentType());
    }

    // ---- Config Key characters ---------------------------------------------------------------------

    @Test
    @Tag("current")
    public void configKeyWithAPathSeparatorOrAForbiddenCharacterIsRefused() {
        for (String bad : List.of("../escape", "a/b", "a\\b", "a:b", "a*b", "a?b", "a\"b", "a<b", "a>b", "a|b",
                "tab\there", "nul\u0000x")) {
            assertFalse(ConfigKeyCheck.isValid(bad), "must be refused: " + bad);
            assertThrows(IllegalArgumentException.class,
                    () -> new ConfigSet(bad, ConfigSetRole.COMMON, null, "Common", ContentType.JSON));
        }
    }

    @Test
    @Tag("current")
    public void configKeysThatWereValidStayValid() {
        for (String ok : List.of("shared-db", "my app", "Приклад", "v1.2.3", "a_b--c", "UPPER")) {
            assertTrue(ConfigKeyCheck.isValid(ok), "must stay valid: " + ok);
            new ConfigSet(ok, ConfigSetRole.COMMON, null, "Common", ContentType.JSON);
        }
    }

    // ---- The delete scan sees recorded bindings ----------------------------------------------------

    @Test
    @Tag("current")
    public void aRecordedBindingBlocksPurgeAndOnlyWarnsOnWithdrawal() {
        ConfigDeploymentBinding binding = new ConfigDeploymentBinding("some-job#7",
                List.of(new ResolvedBaseVersion("shared-db", 3)), 0, 1L);
        ConfigDeploymentBinding other = new ConfigDeploymentBinding("some-job#8",
                List.of(new ResolvedBaseVersion("another", 1)), 0, 2L);

        ConfigSetUsageScanner.Usage usage = ConfigSetUsageScanner.scan("shared-db",
                Collections.<Job<?, ?>>emptyList(), List.of(binding, other));

        assertEquals(List.of("some-job#7"), usage.getBindingBuilds());
        assertFalse(usage.blocksDelete(), "withdrawal is reversible: the replay works again after a restore");
        assertTrue(usage.blocksPurge(), "a purge would break that replay for good");
    }

    @Test
    @Tag("current")
    public void noBindingMeansNothingChangesInTheScan() {
        ConfigSetUsageScanner.Usage usage = ConfigSetUsageScanner.scan("shared-db",
                Collections.<Job<?, ?>>emptyList(), Collections.emptyList());

        assertTrue(usage.getBindingBuilds().isEmpty());
        assertFalse(usage.blocksPurge());
    }
}
