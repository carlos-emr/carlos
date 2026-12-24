/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

@Tag("unit")
class SxmlMiscPhoneUnitTest {
    private static final String FAX = "xml_p_fax";
    private static final String PREFIX = "<x>Q &amp; A</x>\n<xml_p_cell>+16045550120</xml_p_cell>"
            + "<xml_p_pager></xml_p_pager><xml_p_phone2>(604) 555-0121</xml_p_phone2>";
    private static final String XML = PREFIX + "<xml_p_fax>+16045550122</xml_p_fax>\n";

    @Test
    void shouldReplaceOnlyTheTagsText_leavingEveryOtherByte() {
        assertThat(SxmlMisc.replaceXmlContent(XML, FAX, "(604) 555-0123"))
                .isEqualTo(PREFIX + "<xml_p_fax>+16045550123</xml_p_fax>\n");
    }

    @Test
    void shouldUseTheFirstPair_whenATagAppearsTwice() {
        String repeated = XML + "<xml_p_fax>(604) 555-0130</xml_p_fax>";
        assertThat(SxmlMisc.getXmlContent(repeated, FAX)).isEqualTo("604-555-0122");
        assertThat(SxmlMisc.replaceXmlContent(repeated, FAX, "604-555-0129"))
                .isEqualTo(repeated.replace("+16045550122", "+16045550129"));
    }

    @Test
    void shouldKeepTheEmptyPair_whenAValueIsCleared() {
        assertThat(SxmlMisc.replaceXmlContent(XML, FAX, "")).isEqualTo(PREFIX + "<xml_p_fax></xml_p_fax>\n");
        assertThat(SxmlMisc.replaceXmlContent(PREFIX, FAX, "  ")).isSameAs(PREFIX);
        assertThat(SxmlMisc.replaceXmlContent(PREFIX, FAX, "604 555 0123"))
                .isEqualTo(PREFIX + "<xml_p_fax>+16045550123</xml_p_fax>");
    }

    @Test
    void shouldReturnTheSameXml_whenTheShownValueIsPostedBack() {
        assertThat(SxmlMisc.replaceXmlContent(XML, FAX, SxmlMisc.getXmlContent(XML, FAX))).isSameAs(XML);
        for (String raw : new String[]{" (604) 555-0121 ", "call &amp; ask", "  "}) {
            String xml = "<xml_p_cell>" + raw + "</xml_p_cell>";
            assertThat(SxmlMisc.replaceXmlContent(xml, "xml_p_cell", SxmlMisc.getXmlContent(xml, "xml_p_cell")))
                    .isSameAs(xml);
        }
    }

    @Test
    void shouldNormalizeEveryProviderNumber_whenCreatingComments() {
        for (String tag : new String[]{"xml_p_phone2", "xml_p_cell", "xml_p_pager", FAX}) {
            MockHttpServletRequest req = new MockHttpServletRequest();
            req.addParameter(tag, "604 555 0123");
            req.addParameter("xml_p_other", "A&B <x>");
            String xml = SxmlMisc.createXmlDataString(req, "xml_p");
            assertThat(xml).isEqualTo("<" + tag + ">+16045550123</" + tag + "><xml_p_other>A&amp;B &lt;x&gt;</xml_p_other>");
            assertThat(SxmlMisc.getXmlContent(xml, tag)).isEqualTo("604-555-0123");
        }
    }

    @Test
    void shouldPreserveUnsubmittedBytes_whenUpdatingExistingProviderComments() {
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.addParameter("xml_p_cell", "604-555-0120");
        req.addParameter(FAX, "call & ask <desk>");
        req.addParameter("xml_p_note", "");
        req.addParameter("xml_p_other", "A&B");
        String xml = XML + "<xml_p_note>remove</xml_p_note><xml_p_other>old</xml_p_other>";
        assertThat(SxmlMisc.createXmlDataString(req, "xml_p", xml))
                .isEqualTo(PREFIX + "<xml_p_fax>call &amp; ask &lt;desk&gt;</xml_p_fax>\n"
                        + "<xml_p_other>A&amp;B</xml_p_other>");
    }
}
