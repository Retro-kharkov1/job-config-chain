package io.jenkins.plugins.jobconfigchain.persistence;

import java.util.ArrayList;
import java.util.List;

/**
 * Builds the text of {@code deployment-bindings.xml} when a save must keep elements this build refuses
 * (written by a newer release): every refused element is copied byte-for-byte from the original file, every
 * other element comes from a fresh XStream rendering, and the original order is kept with a new element, if
 * any, at the end.
 *
 * <p>Pure text in, text out, so the preservation is testable without a repository. It only runs when at
 * least one element is refused; otherwise the repository uses today's plain write.</p>
 */
final class BindingFileMerger {

    private BindingFileMerger() {
    }

    /**
     * @param originalXml      the file as it is on disk
     * @param renderedNormals  XStream's rendering of the list of non-refused bindings, in final order
     * @param refused          one flag per element of the final list, in final order; the original elements
     *                         come first, then at most one new element, which must not be refused
     * @throws IllegalArgumentException if either document cannot be split, or the counts do not line up;
     *                                  the caller must then refuse to write
     */
    static String merge(String originalXml, String renderedNormals, List<Boolean> refused) {
        SplitXml original = RawXmlSplitter.split(originalXml);
        SplitXml rendered = RawXmlSplitter.split(renderedNormals);
        int originalCount = original.children().size();
        requireConsistent(original, rendered, refused, originalCount);

        List<String> merged = new ArrayList<>();
        int nextRendered = 0;
        for (int i = 0; i < refused.size(); i++) {
            if (refused.get(i)) {
                merged.add(original.children().get(i));
            } else {
                merged.add(rendered.children().get(nextRendered++));
            }
        }
        return original.prefix() + String.join(original.separator(), merged) + original.suffix();
    }

    private static void requireConsistent(SplitXml original, SplitXml rendered, List<Boolean> refused,
                                          int originalCount) {
        long normals = refused.stream().filter(flag -> !flag).count();
        if (original.children().isEmpty() || rendered.children().size() != normals) {
            throw new IllegalArgumentException("Element counts do not line up");
        }
        int added = refused.size() - originalCount;
        if (added < 0 || added > 1) {
            throw new IllegalArgumentException("Element counts do not line up");
        }
        if (added == 1 && refused.get(refused.size() - 1)) {
            throw new IllegalArgumentException("A new element cannot be a refused one");
        }
    }
}
