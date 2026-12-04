package io.jenkins.plugins.jobconfigchain.model;

import io.jenkins.plugins.jobconfigchain.merge.tree.TreeFormats;
import io.jenkins.plugins.jobconfigchain.merge.tree.TreeNode;
import io.jenkins.plugins.jobconfigchain.merge.tree.TreePaths;

import java.util.Collection;

/**
 * Looks for a real value at a path that is declared secret. One implementation for the checks that
 * must agree with each other: the save of a Job override against the paths its base chain declares
 * secret, and the refusal to activate a stored version that predates a path becoming secret.
 */
public final class SecretPathCheck {

    private SecretPathCheck() {
    }

    /**
     * The first of {@code secretPaths} whose leaf in {@code content} is present and is not the literal
     * placeholder, or {@code null} when every declared path is clean. An absent leaf is clean (sparse
     * content), a null or an object is not. Content that cannot be parsed for its own type, or whose
     * root is not an object, has nothing to inspect and reports {@code null}: a stored version is never
     * expected to be invalid, and this must not turn into a second validator.
     */
    public static String firstRealValuePath(String content, ContentType type, Collection<String> secretPaths) {
        if (secretPaths.isEmpty() || type == null) {
            return null;
        }
        TreeNode root;
        try {
            root = TreeFormats.forType(type).parse(content);
        } catch (RuntimeException e) {
            return null;
        }
        if (!root.isObject()) {
            return null;
        }
        for (String path : secretPaths) {
            TreeNode leaf = TreePaths.get(root, path);
            if (leaf == null) {
                continue;
            }
            String asString = !leaf.isObject() && !leaf.isNull() ? leaf.leafAsString() : null;
            if (!SecretPlaceholder.VALUE.equals(asString)) {
                return path;
            }
        }
        return null;
    }
}
