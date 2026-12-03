package io.jenkins.plugins.jobconfigchain.persistence;

import io.jenkins.plugins.jobconfigchain.model.ConfigDeploymentBinding;
import io.jenkins.plugins.jobconfigchain.model.ResolvedBaseVersion;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * Re-keyed (tech-lead scoping decision, 2026-09-14, pipeline-steps.md §1) to a pure Run-identity
 * ({@code buildVersion}) string — {@code projectKey}/{@code environment} are gone from both the
 * identity and the persisted shape entirely, since every pipeline call now resolves per-Job by
 * construction (a binding is inherently per-Job already).
 */
@Tag("current")
public class ConfigDeploymentBindingRepositoryTest {

    @TempDir
    File temporaryFolder;

    @Test
    public void createsThenUpdatesInPlaceRatherThanDuplicating() throws Exception {
        ConfigDeploymentBindingRepository repository = new ConfigDeploymentBindingRepository(temporaryFolder);

        repository.save("proj#1.2.3", Collections.singletonList(new ResolvedBaseVersion("proj", 1)), 1, 1000L);
        repository.save("proj#1.2.3", Collections.singletonList(new ResolvedBaseVersion("proj", 2)), 3, 2000L);

        ConfigDeploymentBinding binding = repository.find("proj#1.2.3");
        assertNotNull(binding);
        assertEquals(Collections.singletonList(new ResolvedBaseVersion("proj", 2)),
                binding.getResolvedBaseChain());
        assertEquals(3, binding.getOwnConfigVersionNumber());
        assertEquals(2000L, binding.getDeployedAtUtcEpochMillis());
    }

    @Test
    public void findReturnsNullWhenNoBindingExists() throws Exception {
        ConfigDeploymentBindingRepository repository = new ConfigDeploymentBindingRepository(temporaryFolder);
        assertNull(repository.find("proj#9.9.9"));
    }

    @Test
    public void distinctBuildVersionsProduceDistinctBindings() throws Exception {
        ConfigDeploymentBindingRepository repository = new ConfigDeploymentBindingRepository(temporaryFolder);
        repository.save("proj#1.0.0", Collections.singletonList(new ResolvedBaseVersion("proj", 1)), 1, 1000L);
        repository.save("proj#2.0.0", Collections.singletonList(new ResolvedBaseVersion("proj", 2)), 2, 2000L);

        assertEquals(Collections.singletonList(new ResolvedBaseVersion("proj", 1)),
                repository.find("proj#1.0.0").getResolvedBaseChain());
        assertEquals(Collections.singletonList(new ResolvedBaseVersion("proj", 2)),
                repository.find("proj#2.0.0").getResolvedBaseChain());
    }

    @Test
    public void multiEntryChainRoundTripsInOrderThroughRealXmlFile() throws Exception {
        ConfigDeploymentBindingRepository repository = new ConfigDeploymentBindingRepository(temporaryFolder);
        List<ResolvedBaseVersion> chain = Arrays.asList(
                new ResolvedBaseVersion("team-a-common", 5),
                new ResolvedBaseVersion("team-b-common", 2));

        repository.save("proj#1.2.3", chain, 4, 5000L);

        ConfigDeploymentBinding binding = repository.find("proj#1.2.3");
        assertNotNull(binding);
        assertEquals(chain, binding.getResolvedBaseChain());
    }

    /**
     * BUG-10 pin (decision C, schema-migration-decisions-ui-28-ui-29.md): a binding stored under a
     * manual literal key such as {@code 1.2.3} (written only by pre-release development builds) is
     * never returned for the {@code <job>#<n>} identity that {@code redeployFromRun} resolves to.
     * A later fallback to the literal key would make this test fail on purpose.
     */
    @Tag("current")
    @Test
    public void literalKeyBindingIsNotReturnedForJobRunIdentity() throws Exception {
        ConfigDeploymentBindingRepository repository = new ConfigDeploymentBindingRepository(temporaryFolder);
        repository.save("1.2.3", Collections.singletonList(new ResolvedBaseVersion("proj", 1)), 1, 1000L);

        // The literal key must really be stored, so the null below is a lookup miss and not a missing write.
        assertNotNull(repository.find("1.2.3"));
        assertNull(repository.find("proj#4"));
    }
}
