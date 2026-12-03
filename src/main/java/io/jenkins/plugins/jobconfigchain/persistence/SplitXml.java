package io.jenkins.plugins.jobconfigchain.persistence;

import java.util.List;

/**
 * A document cut at the direct children of its root element, so a child can be copied verbatim.
 *
 * <p>{@code prefix + String.join(separator, children) + suffix} rebuilds the document exactly when the
 * children are separated by the same whitespace, which holds for XStream's pretty-printed output.</p>
 *
 * @param prefix    everything before the first child (XML header, root start tag, leading whitespace)
 * @param children  the exact text of each direct child element of the root, in order, without the
 *                  whitespace between them
 * @param separator the whitespace between the root start tag and the first child, used between children
 * @param suffix    everything after the last child (trailing whitespace, root end tag, final newline)
 */
record SplitXml(String prefix, List<String> children, String separator, String suffix) {
}
