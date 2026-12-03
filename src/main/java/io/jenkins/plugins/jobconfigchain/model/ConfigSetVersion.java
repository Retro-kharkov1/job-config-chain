package io.jenkins.plugins.jobconfigchain.model;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * An immutable, append-only snapshot of one {@link ConfigSet}'s content at a point in time (see
 * config-sets-and-versioning.md's "Config Set & versioning" section). Version numbers are
 * monotonically increasing and never reused or renumbered.
 * Instances are never mutated after construction — "rollback" only ever repoints
 * {@link ConfigSet}'s active version number, it never edits an existing version's fields.
 */
public class ConfigSetVersion implements Serializable, SchemaVersioned {

    private static final long serialVersionUID = 1L;

    private static final List<SchemaMigrator<ConfigSetVersion>> MIGRATORS =
            List.of(ConfigSetVersion::migrateZeroToOne);

    private final int versionNumber;
    private final String contentJson;
    private final String note;
    private final String author;
    private final long timestampEpochMillis;
    /** Not final only so the 0-to-1 migrator can backfill an absent element in place; see {@link #migrateZeroToOne}. */
    private List<BaseConfigReference> baseChain;
    private final boolean explicitlyStandalone;

    /** No initializer: an element absent on disk must read as 0; only the constructor assigns the current version. */
    private int schemaVersion;

    /** Set from {@link #readResolve()} when the stored version is refused; never persisted. */
    private transient Integer unloadableFoundVersion;

    /** Pre-existing 5-arg constructor — unchanged call sites keep compiling; defaults baseChain to empty. */
    public ConfigSetVersion(int versionNumber, String contentJson, String note, String author,
                             long timestampEpochMillis) {
        this(versionNumber, contentJson, note, author, timestampEpochMillis, Collections.emptyList(), false);
    }

    /** Pre-existing 6-arg constructor — unchanged call sites keep compiling; defaults explicitlyStandalone false. */
    public ConfigSetVersion(int versionNumber, String contentJson, String note, String author,
                             long timestampEpochMillis, List<BaseConfigReference> baseChain) {
        this(versionNumber, contentJson, note, author, timestampEpochMillis, baseChain, false);
    }

    /** Overload persisting explicitlyStandalone as part of this version's own immutable record (see base-chains.md's "Standalone env Config Sets" section). */
    public ConfigSetVersion(int versionNumber, String contentJson, String note, String author,
                             long timestampEpochMillis, List<BaseConfigReference> baseChain,
                             boolean explicitlyStandalone) {
        if (note == null || note.trim().isEmpty()) {
            // Non-empty change note is mandatory on every saved version.
            throw new IllegalArgumentException(Messages.ChangeNote_Required());
        }
        this.versionNumber = versionNumber;
        this.contentJson = Objects.requireNonNull(contentJson, "contentJson");
        this.note = note;
        this.author = Objects.requireNonNull(author, "author");
        this.timestampEpochMillis = timestampEpochMillis;
        this.baseChain = Collections.unmodifiableList(
                new ArrayList<>(Objects.requireNonNull(baseChain, "baseChain")));
        this.explicitlyStandalone = explicitlyStandalone;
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

    /** Never null (backward-compatibility default, see base-chains.md) — empty for a COMMON-role version or a pre-chain env version. */
    public List<BaseConfigReference> getBaseChain() {
        return baseChain;
    }

    /**
     * A deliberate, first-class save-time declaration (meaningful only on an ENV-role
     * version, see base-chains.md's "Standalone env Config Sets" section) that this version has zero
     * base configs and its own content IS the entire effective
     * configuration — distinct from the "empty/absent baseChain defaults to one self-referencing
     * ACTIVE entry" rule (see {@code StepSupport#effectiveBaseChain}). A primitive {@code
     * boolean} — old XML missing this field deserializes to {@code false} automatically, no
     * {@code readResolve()} logic needed for this field specifically (unlike {@code baseChain}, a
     * reference type).
     */
    public boolean isExplicitlyStandalone() {
        return explicitlyStandalone;
    }

    /** XStream2/Jenkins persistence idiom: only the shared helper runs here (migrate in memory or mark, never throw). */
    private Object readResolve() {
        return SchemaVersioning.migrate(this, MIGRATORS);
    }

    /**
     * 0 to 1: XML written before {@code baseChain} existed has no {@code <baseChain>} element, so the
     * field lands {@code null} (XStream bypasses the constructor). Backfilled in place with an empty
     * list so every other reader can treat {@link #getBaseChain()} as always non-null. A version this
     * feature's own code creates always has an empty (never null) list, so "null after deserialization"
     * unambiguously means "pre-dates this feature". {@code explicitlyStandalone} is untouched, as before.
     */
    private static ConfigSetVersion migrateZeroToOne(ConfigSetVersion old) {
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
