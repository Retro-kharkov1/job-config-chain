package io.jenkins.plugins.jobconfigchain.model;

/**
 * Decides whether a Config Key may be used as part of a file name. The key is the storage key of a
 * Config Set, which becomes {@code <key>--common.xml} under the plugin's folder, so a key carrying a
 * path separator could name a file outside that folder, and the other characters are refused by the
 * Windows file system.
 *
 * <p>A deny list on purpose, not an allow list: keys already stored may use letters of any script,
 * spaces or dots, and refusing them would strand existing Config Sets. Only what can never be a file
 * name character is refused.</p>
 */
public final class ConfigKeyCheck {

    private static final String FORBIDDEN = "/\\:*?\"<>|";

    private ConfigKeyCheck() {
    }

    /** {@code false} for a key holding a path separator, a character Windows forbids, or a control character. */
    public static boolean isValid(String key) {
        if (key == null) {
            return false;
        }
        for (int i = 0; i < key.length(); i++) {
            char c = key.charAt(i);
            if (c < 0x20 || c == 0x7f || FORBIDDEN.indexOf(c) >= 0) {
                return false;
            }
        }
        return true;
    }
}
