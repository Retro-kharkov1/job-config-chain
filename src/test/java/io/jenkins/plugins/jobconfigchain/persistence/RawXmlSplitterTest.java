package io.jenkins.plugins.jobconfigchain.persistence;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Plain-JUnit tests of the tag scanner used to carry refused elements verbatim (UI-42 AC-10 support). */
@Tag("current")
public class RawXmlSplitterTest {

    private static final String HEADER = "<?xml version='1.1' encoding='UTF-8'?>\n";

    @Test
    public void split_cutsTheDirectChildrenAndRebuildsTheDocumentExactly() {
        String xml = HEADER + "<list>\n  <a x=\"1\">\n    <b>t</b>\n  </a>\n  <c/>\n  <a>\n    <b/>\n  </a>\n</list>\n";

        SplitXml parts = RawXmlSplitter.split(xml);

        assertEquals(3, parts.children().size());
        assertEquals("<a x=\"1\">\n    <b>t</b>\n  </a>", parts.children().get(0));
        assertEquals("<c/>", parts.children().get(1));
        assertEquals("\n  ", parts.separator());
        assertEquals(xml, parts.prefix() + String.join(parts.separator(), parts.children()) + parts.suffix());
    }

    @Test
    public void split_honoursQuotedAttributeValuesThatContainAngleBrackets() {
        String xml = "<list>\n  <a note=\"x&gt;y\" odd='a>b'>v</a>\n</list>";

        SplitXml parts = RawXmlSplitter.split(xml);

        assertEquals(List.of("<a note=\"x&gt;y\" odd='a>b'>v</a>"), parts.children());
    }

    @Test
    public void split_ofAnEmptyRoot_hasNoChildren() {
        assertTrue(RawXmlSplitter.split(HEADER + "<list/>").children().isEmpty());
        assertTrue(RawXmlSplitter.split("<list>\n</list>").children().isEmpty());
    }

    @Test
    public void split_skipsCommentsAndCdataInsideAChild() {
        String xml = "<list>\n  <a><!-- </a> --><![CDATA[</a>]]></a>\n</list>";

        assertEquals(List.of("<a><!-- </a> --><![CDATA[</a>]]></a>"), RawXmlSplitter.split(xml).children());
    }

    @Test
    public void split_refusesWhatItCannotCarryExactly() {
        assertThrows(IllegalArgumentException.class, () -> RawXmlSplitter.split("<!DOCTYPE list><list/>"));
        assertThrows(IllegalArgumentException.class, () -> RawXmlSplitter.split("<list><a/>text<a/></list>"));
        assertThrows(IllegalArgumentException.class, () -> RawXmlSplitter.split("<list><a/><!-- c --></list>"));
        assertThrows(IllegalArgumentException.class, () -> RawXmlSplitter.split("<list><a>"));
        assertThrows(IllegalArgumentException.class, () -> RawXmlSplitter.split("<list><a b=\"x></a></list>"));
        assertThrows(IllegalArgumentException.class, () -> RawXmlSplitter.split("no xml here"));
    }
}
