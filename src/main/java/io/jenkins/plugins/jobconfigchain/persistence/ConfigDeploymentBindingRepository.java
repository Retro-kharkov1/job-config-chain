package io.jenkins.plugins.jobconfigchain.persistence;

import hudson.XmlFile;
import hudson.util.XStream2;
import io.jenkins.plugins.jobconfigchain.model.ConfigDeploymentBinding;
import io.jenkins.plugins.jobconfigchain.model.ResolvedBaseVersion;
import io.jenkins.plugins.jobconfigchain.model.SchemaVersioning;
import io.jenkins.plugins.jobconfigchain.model.TooNewSchemaException;
import jenkins.model.Jenkins;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;

/**
 * Persists {@link ConfigDeploymentBinding}s as a single append/update-in-place list under
 * {@code $JENKINS_HOME/config-template-sync/deployment-bindings.xml} (see nfr.md's "No external
 * database of any kind" and "Not git-backed" rules). One binding
 * exists per {@code buildVersion} (a Run's own automatically-derived identity string, see
 * pipeline-steps.md's "Build-identity pinning" section); a repeat substitution under the same
 * identity updates it in place rather than duplicating it. Re-keyed to pure Run-identity
 * (tech-lead scoping decision, 2026-09-14, pipeline-steps.md §1) — no separate Config-Key/environment
 * dimension is needed, since every call now resolves per-Job by construction. No pruning/retention
 * policy is applied (see config-sets-and-versioning.md's "there is deliberately no pruning policy
 * in v1" rule).
 *
 * <p>Schema versions (UI-42): the file stays one list, and each binding carries its own version. A binding
 * written by a newer release (or with an invalid version) is refused per binding: {@link #find} and
 * {@link #save} for <em>its own key</em> throw {@link TooNewSchemaException}, while every other binding
 * behaves as before. A save of another binding keeps the refused element byte-for-byte, including fields
 * this build does not know, by copying its original text ({@link BindingFileMerger}). When no element is
 * refused the write is exactly the plain write it always was.</p>
 */
public class ConfigDeploymentBindingRepository {

    private static final String SUBDIRECTORY = "config-template-sync";
    private static final String FILE_NAME = "deployment-bindings.xml";

    private final File file;

    public ConfigDeploymentBindingRepository() {
        this(new File(Jenkins.get().getRootDir(), SUBDIRECTORY));
    }

    public ConfigDeploymentBindingRepository(File baseDir) {
        if (!baseDir.exists() && !baseDir.mkdirs() && !baseDir.exists()) {
            throw new UncheckedIOException(new IOException("Could not create " + baseDir));
        }
        this.file = new File(baseDir, FILE_NAME);
    }

    /**
     * @throws TooNewSchemaException if the binding for this key exists but this build refuses its schema
     *         version; bindings under other keys are never consulted for refusal.
     */
    public synchronized ConfigDeploymentBinding find(String buildVersion) {
        ConfigDeploymentBinding binding = findIn(loadAll(), buildVersion);
        if (binding != null) {
            SchemaVersioning.requireLoadable(binding, buildVersion);
        }
        return binding;
    }

    /**
     * Creates or updates (never duplicates) the binding for this buildVersion (Run-identity).
     *
     * @throws TooNewSchemaException if the existing binding for this key is refused; the file is untouched.
     */
    public synchronized void save(String buildVersion, List<ResolvedBaseVersion> resolvedBaseChain,
                                   int ownConfigVersionNumber, long deployedAtUtcEpochMillis) {
        List<ConfigDeploymentBinding> all = loadAll();
        ConfigDeploymentBinding existing = findIn(all, buildVersion);
        if (existing != null) {
            SchemaVersioning.requireLoadable(existing, buildVersion);
            existing.update(resolvedBaseChain, ownConfigVersionNumber, deployedAtUtcEpochMillis);
        } else {
            all.add(new ConfigDeploymentBinding(buildVersion,
                    resolvedBaseChain, ownConfigVersionNumber, deployedAtUtcEpochMillis));
        }
        if (all.stream().anyMatch(ConfigDeploymentBindingRepository::isRefused)) {
            writePreservingRefused(all);
            return;
        }
        writeAll(all);
    }

    /**
     * Every recorded binding, read-only, for the scan that tells an operator what a withdrawal or purge of a
     * Config Set would break. Refused (too-new) bindings are included: their chain is still what a replay
     * would need. Nothing is written.
     */
    public synchronized List<ConfigDeploymentBinding> findAll() {
        return new ArrayList<>(loadAll());
    }

    private static ConfigDeploymentBinding findIn(List<ConfigDeploymentBinding> all, String buildVersion) {
        for (ConfigDeploymentBinding binding : all) {
            if (binding.matches(buildVersion)) {
                return binding;
            }
        }
        return null;
    }

    private static boolean isRefused(ConfigDeploymentBinding binding) {
        try {
            SchemaVersioning.requireLoadable(binding, binding.getBuildVersion());
            return false;
        } catch (TooNewSchemaException e) {
            return true;
        }
    }

    @SuppressWarnings("unchecked")
    private List<ConfigDeploymentBinding> loadAll() {
        XmlFile xmlFile = xmlFile();
        if (!xmlFile.exists()) {
            return new ArrayList<>();
        }
        try {
            return (List<ConfigDeploymentBinding>) xmlFile.read();
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to load deployment bindings", e);
        }
    }

    private void writeAll(List<ConfigDeploymentBinding> all) {
        try {
            xmlFile().write(all);
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to save deployment bindings", e);
        }
    }

    /**
     * Writes the list while copying every refused element verbatim from the file on disk. If the file cannot
     * be split or its element count does not match what was loaded, nothing is written: losing a newer
     * release's binding silently is worse than failing this save.
     */
    private void writePreservingRefused(List<ConfigDeploymentBinding> all) {
        List<ConfigDeploymentBinding> normals = new ArrayList<>();
        List<Boolean> refused = new ArrayList<>();
        for (ConfigDeploymentBinding binding : all) {
            boolean isRefused = isRefused(binding);
            refused.add(isRefused);
            if (!isRefused) {
                normals.add(binding);
            }
        }
        try {
            String original = Files.readString(file.toPath(), StandardCharsets.UTF_8);
            String merged = BindingFileMerger.merge(original, new XStream2().toXML(normals), refused);
            replaceFile(merged);
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to save deployment bindings", e);
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("Refusing to save deployment bindings: the file holds a record "
                    + "from a newer release and cannot be rewritten without losing it (" + e.getMessage() + ")", e);
        }
    }

    /** Temp file in the same directory, then an atomic move, so a crash never leaves a half-written file. */
    private void replaceFile(String content) throws IOException {
        Path target = file.toPath();
        Path directory = target.toAbsolutePath().getParent();
        if (directory == null) {
            throw new IOException("Cannot locate the directory of " + target);
        }
        Path temp = Files.createTempFile(directory, FILE_NAME, ".tmp");
        try {
            Files.writeString(temp, content, StandardCharsets.UTF_8);
            Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    private XmlFile xmlFile() {
        return new XmlFile(new XStream2(), file);
    }
}
