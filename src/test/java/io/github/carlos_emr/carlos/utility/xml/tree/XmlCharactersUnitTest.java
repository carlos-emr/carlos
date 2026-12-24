/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.utility.xml.tree;

import static org.assertj.core.api.Assertions.assertThat;

import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import javax.xml.parsers.DocumentBuilderFactory;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.w3c.dom.DOMException;
import org.w3c.dom.Document;

/** Pins the XML 1.0 (Fourth Edition) name and character rules that {@link XmlCharacters} implements. */
@Tag("unit")
@DisplayName("XML 1.0 character classes")
class XmlCharactersUnitTest {

    @Test
    @DisplayName("should classify every BMP character as the frozen JDOM name rule did")
    void shouldMatchFrozenClassification_forEveryBmpCharacter() throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        int validFirst = 0;
        int validLater = 0;
        for (int c = 0; c <= 0xFFFF; c++) {
            boolean first = XmlCharacters.isNcName(String.valueOf((char) c));
            boolean later = XmlCharacters.isNcName("a" + (char) c);
            validFirst += first ? 1 : 0;
            validLater += later ? 1 : 0;
            md.update((byte) ((first ? 1 : 0) | (later ? 2 : 0)));
        }
        String hex = HexFormat.of().formatHex(md.digest());

        assertThat(hex).isEqualTo("786261546e331ffadf6606fb83c371af34d016cb6e6fd929c9cef1c71338af5f");
        assertThat(validFirst).isEqualTo(34515);
        assertThat(validLater).isEqualTo(35121);
    }

    @Test
    @DisplayName("should classify names by the start and part tables for every BMP character")
    void shouldClassifyNcName_byStartAndPartTables() {
        List<Integer> differences = new ArrayList<>();
        for (int c = 0; c <= 0xFFFF; c++) {
            char ch = (char) c;
            if (XmlCharacters.isNcName(String.valueOf(ch)) != XmlCharacters.isNameStart(ch)
                    || XmlCharacters.isNcName("a" + ch) != XmlCharacters.isNamePart(ch)) {
                differences.add(c);
            }
        }

        assertThat(differences).isEmpty();
        assertThat(XmlCharacters.isNcName(null)).isFalse();
    }

    @Test
    @DisplayName("should accept exactly the names the JDK DOM accepts, colon aside")
    void shouldAgreeWithJdkDom_forEveryBmpCharacter() throws Exception {
        Document dom = DocumentBuilderFactory.newDefaultInstance().newDocumentBuilder().newDocument();
        List<String> differences = new ArrayList<>();
        for (int c = 0; c <= 0xFFFF; c++) {
            for (String name : new String[] {String.valueOf((char) c), "a" + (char) c}) {
                boolean domAccepts = c != ':' && acceptsElementName(dom, name);
                if (XmlCharacters.isNcName(name) != domAccepts) {
                    differences.add(HexFormat.of().toHexDigits((char) c) + " in " + name.length() + "-char name");
                }
            }
        }

        assertThat(differences).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({"xml,true", "XML,true", "_a,true", "a-b,true", "a.b,true", "\u00e9,true", "a\u00b7,true",
            "a:b,false", "'',false", "a b,false", "-a,false", "1a,false"})
    @DisplayName("should classify sample names")
    void shouldClassifyName_forSample(String name, boolean valid) {
        assertThat(XmlCharacters.isNcName(name)).isEqualTo(valid);
    }

    @Test
    @DisplayName("should refuse exactly the characters XML 1.0 does not allow in text")
    void shouldRejectOnlyIllegalCharacters_inText() {
        int illegal = 0;
        List<Integer> unexpected = new ArrayList<>();
        for (int c = 0; c <= 0xFFFF; c++) {
            boolean expectedIllegal = c <= 0x08 || c == 0x0B || c == 0x0C || (c >= 0x0E && c <= 0x1F)
                    || (c >= 0xD800 && c <= 0xDFFF) || c == 0xFFFE || c == 0xFFFF;
            boolean legal = XmlCharacters.isLegalText(String.valueOf((char) c));
            illegal += legal ? 0 : 1;
            if (legal == expectedIllegal) {
                unexpected.add(c);
            }
        }

        assertThat(unexpected).isEmpty();
        assertThat(illegal).isEqualTo(2079);
        assertThat(XmlCharacters.isLegalText("\uD83D\uDE00")).isTrue();
        assertThat(XmlCharacters.isLegalText("\uDE00\uD83D")).isFalse();
        assertThat(XmlCharacters.isLegalText("\uD83D")).isFalse();
        assertThat(XmlCharacters.isLegalText("a\uD83Db")).isFalse();
        assertThat(XmlCharacters.isLegalText("")).isTrue();
        assertThat(XmlCharacters.isLegalText(null)).isFalse();
    }

    private static boolean acceptsElementName(Document dom, String name) {
        try {
            dom.createElement(name);
            return true;
        } catch (DOMException _) {
            return false;
        }
    }
}
