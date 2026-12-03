package io.jenkins.plugins.jobconfigchain.ui;

/**
 * One anchor on an admin page that leads to a related page of the same Config Set family.
 *
 * <p>Public because Jelly reads its getters by reflection (see the note on {@link ConfigSetPage}).
 * The {@link #getHref()} is relative to the Jenkins root with no leading slash, so a view renders it
 * as {@code ${rootURL}/${link.href}} exactly like the root list's own project links.</p>
 */
public final class CrossLink {

    private final String label;
    private final String href;

    CrossLink(String label, String href) {
        this.label = label;
        this.href = href;
    }

    public String getLabel() {
        return label;
    }

    public String getHref() {
        return href;
    }
}
