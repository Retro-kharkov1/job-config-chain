package io.jenkins.plugins.jobconfigchain.model;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * An immutable, append-only snapshot of one {@code Job}'s Config Chain content at a point in
 * time — the job-scoped sibling of {@link ConfigSetVersion} (tech-lead design contract,
 * 2026-09-09). Version numbers are monotonically increasing and never reused or renumbered, and
 * instances are never mutated after construction, exactly mirroring {@link ConfigSetVersion}'s own
 * contract.
 *
 * <p><b>Deliberately no {@code explicitlyStandalone} field.</b> {@link ConfigSetVersion}'s flag
 * (see base-chains.md's "Standalone env Config Sets" section) exists to disambiguate "zero base
 * configs on purpose" from "empty/absent baseChain defaults to
 * one self-referencing ACTIVE entry" — a real ambiguity only because an
 * ENV-role {@link ConfigSet} implicitly self-references its own paired project when its chain is
 * empty. A {@code Job} has no such implicit self-reference to guard against: an empty
 * {@link #baseChain} on a job version unambiguously means "no bases," full stop. This is a real
 * simplification of the job-scoped model, not an omission.</p>
 */
public class JobConfigTemplateVersion implements Serializable, SchemaVersioned {

    private static final long serialVersionUID = 1L;

    private static final List<SchemaMigrator<JobConfigTemplateVersion>> MIGRATORS =
            List.of(JobConfigTemplateVersion::migrateZeroToOne);

    private final int versionNumber;
    private final String contentJson;
    private final String note;
    private final String author;
    private final long timestampEpochMillis;
    /** Not final only so the 0-to-1 migrator can backfill an absent element in place. */
    private List<BaseConfigReference> baseChain;

    /** No initializer: an element absent on disk must read as 0; only the constructor assigns the current version. */
    private int schemaVersion;

    /** Set from {@link #readResolve()} when the stored version is refused; never persisted. */
    private transient Integer unloadableFoundVersion;

    public JobConfigTemplateVersion(int versionNumber, String contentJson, String note, String author,
                                     long timestampEpochMillis, List<BaseConfigReference> baseChain) {
        if (note == null || note.trim().isEmpty()) {
            // Same non-empty-note rule as ConfigSetVersion.
            throw new IllegalArgumentException(Messages.ChangeNote_Required());
        }
        this.versionNumber = versionNumber;
        this.contentJson = Objects.requireNonNull(contentJson, "contentJson");
        this.note = note;
        this.author = Objects.requireNonNull(author, "author");
        this.timestampEpochMillis = timestampEpochMillis;
        this.baseChain = Collections.unmodifiableList(
                new ArrayList<>(Objects.requireNonNull(baseChain, "baseChain")));
        this.schemaVersion = SchemaVersioning.CURRENT_SCHEMA_VERSION;
    }

    public int getVersionNumber() {
        return versionNumber;
    }

    public String getContentJson() {
        return contentJson;
    }

    public String getNote() {
        return note;
    }

    public String getAuthor() {
        return author;
    }

    public long getTimestampEpochMillis() {
        return timestampEpochMillis;
    }

    /**
     * Never null — an empty list unambiguously means "no bases" for a job version (see class
     * javadoc). Never defaults to a synthesized self-referencing entry, unlike
     * {@code io.jenkins.plugins.jobconfigchain.ui.EnvConfigSetPage}'s own
     * backward-compatibility default (base-chains.md) —
     * a job has no paired project of its own to fall back to.
     */
    public List<BaseConfigReference> getBaseChain() {
        return baseChain;
    }

    /** XStream2/Jenkins persistence idiom: only the shared helper runs here (migrate in memory or mark, never throw). */
    private Object readResolve() {
        return SchemaVersioning.migrate(this, MIGRATORS);
    }

    /**
     * 0 to 1 — mirrors {@link ConfigSetVersion}'s step: XML written before {@code baseChain} existed on
     * this type has no {@code <baseChain>} element, so it lands {@code null} (XStream bypasses the
     * constructor); backfilled in place with an empty list so {@link #getBaseChain()} is never null.
     */
    private static JobConfigTemplateVersion migrateZeroToOne(JobConfigTemplateVersion old) {
        if (old.baseChain == null) {
            old.baseChain = Collections.emptyList();
        }
        old.schemaVersion = 1;
        return old;
    }

    @Override
    public int getSchemaVersion() {
        return schemaVersion;
    }

    @Override
    public void markUnloadable(int foundVersion) {
        unloadableFoundVersion = foundVersion;
    }

    @Override
    public Integer getUnloadableFoundVersion() {
        return unloadableFoundVersion;
    }

    @Override
    public Collection<? extends SchemaVersioned> nestedVersioned() {
        return baseChain == null ? Collections.<SchemaVersioned>emptyList() : baseChain;
    }
}
