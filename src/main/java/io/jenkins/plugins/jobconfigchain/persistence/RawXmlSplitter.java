package io.jenkins.plugins.jobconfigchain.persistence;

import java.util.ArrayList;
import java.util.List;

/**
 * Cuts an XStream-written document into the exact text of the direct children of its root element, with no
 * parsing of content and no object construction.
 *
 * <p>Why this exists: a binding written by a newer release must survive a save of another binding
 * byte-for-byte, including fields this build does not know. Reading it into an object would drop those, so
 * its original text is carried instead. XStream escapes {@code <} and {@code >} in text and attributes, so
 * tag boundaries can be found by scanning tags and honouring attribute quotes. Anything unexpected (a
 * DOCTYPE, text or comments between children, unbalanced tags) throws {@link IllegalArgumentException}, and
 * the caller refuses to write rather than guess. A DOCTYPE is refused outright, matching the plugin's
 * hardened-XML stance.</p>
 */
final class RawXmlSplitter {

    private RawXmlSplitter() {
    }

    static SplitXml split(String xml) {
        int rootStart = findRootStart(xml);
        int rootTagEnd = endOfTag(xml, rootStart);
        if (xml.charAt(rootTagEnd - 1) == '/') {
            return new SplitXml(xml, List.of(), "", "");
        }
        List<String> children = new ArrayList<>();
        int position = rootTagEnd + 1;
        int firstChildStart = -1;
        int lastChildEnd = -1;
        while (true) {
            int lt = xml.indexOf('<', position);
            if (lt < 0) {
                throw new IllegalArgumentException("Root element is not closed");
            }
            requireOnlyWhitespace(xml, position, lt);
            if (xml.startsWith("</", lt)) {
                break;
            }
            requireElementStart(xml, lt);
            int end = endOfElement(xml, lt);
            if (firstChildStart < 0) {
                firstChildStart = lt;
            }
            children.add(xml.substring(lt, end));
            lastChildEnd = end;
            position = end;
        }
        if (children.isEmpty()) {
            return new SplitXml(xml, List.of(), "", "");
        }
        return new SplitXml(xml.substring(0, firstChildStart), children,
                xml.substring(rootTagEnd + 1, firstChildStart), xml.substring(lastChildEnd));
    }

    private static int findRootStart(String xml) {
        int position = 0;
        while (true) {
            int lt = xml.indexOf('<', position);
            if (lt < 0) {
                throw new IllegalArgumentException("No root element");
            }
            if (xml.startsWith("<?", lt)) {
                position = indexOrThrow(xml, "?>", lt) + 2;
            } else if (xml.startsWith("<!--", lt)) {
                position = indexOrThrow(xml, "-->", lt) + 3;
            } else if (xml.startsWith("<!", lt)) {
                throw new IllegalArgumentException("DOCTYPE and other declarations are refused");
            } else {
                return lt;
            }
        }
    }

    private static void requireOnlyWhitespace(String xml, int from, int to) {
        for (int i = from; i < to; i++) {
            if (!Character.isWhitespace(xml.charAt(i))) {
                throw new IllegalArgumentException("Unexpected text between root children");
            }
        }
    }

    private static void requireElementStart(String xml, int lt) {
        if (xml.startsWith("<!", lt) || xml.startsWith("<?", lt)) {
            throw new IllegalArgumentException("Unexpected markup between root children");
        }
    }

    /** Exclusive end index of the element that starts at {@code start}. */
    private static int endOfElement(String xml, int start) {
        int depth = 0;
        int position = start;
        while (true) {
            int lt = xml.indexOf('<', position);
            if (lt < 0) {
                throw new IllegalArgumentException("Element is not closed");
            }
            if (xml.startsWith("<!--", lt)) {
                position = indexOrThrow(xml, "-->", lt) + 3;
                continue;
            }
            if (xml.startsWith("<![CDATA[", lt)) {
                position = indexOrThrow(xml, "]]>", lt) + 3;
                continue;
            }
            if (xml.startsWith("<?", lt)) {
                position = indexOrThrow(xml, "?>", lt) + 2;
                continue;
            }
            int gt = endOfTag(xml, lt);
            if (xml.startsWith("</", lt)) {
                depth--;
            } else if (xml.charAt(gt - 1) != '/') {
                depth++;
            }
            if (depth < 0) {
                throw new IllegalArgumentException("Unbalanced end tag");
            }
            position = gt + 1;
            if (depth == 0) {
                return position;
            }
        }
    }

    /** Index of the {@code >} that ends the tag starting at {@code lt}, skipping quoted attribute values. */
    private static int endOfTag(String xml, int lt) {
        char quote = 0;
        for (int i = lt + 1; i < xml.length(); i++) {
            char c = xml.charAt(i);
            if (quote != 0) {
                if (c == quote) {
                    quote = 0;
                }
            } else if (c == '"' || c == '\'') {
                quote = c;
            } else if (c == '>') {
                return i;
            }
        }
        throw new IllegalArgumentException("Tag is not closed");
    }

    private static int indexOrThrow(String xml, String token, int from) {
        int index = xml.indexOf(token, from);
        if (index < 0) {
            throw new IllegalArgumentException("Missing " + token);
        }
        return index;
    }
}
