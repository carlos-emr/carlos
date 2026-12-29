/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.utility.xml.tree;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.junit.jupiter.api.Named.named;

import java.util.List;
import java.util.stream.Stream;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * One test per row of the tree semantics (Appendix B of the JDOM2 removal plan), for
 * {@link XmlElement}, {@link XmlNamespace}, {@link XmlAttribute} and the leaf nodes. The
 * document rows (B23, B24) are in {@link XmlDocumentUnitTest}.
 */
@Tag("unit")
@DisplayName("XML tree: elements, namespaces, attributes and leaf nodes")
class XmlElementUnitTest {

    static final String XML_URI = "http://www.w3.org/XML/1998/namespace";
    static final String XMLNS_URI = "http://www.w3.org/2000/xmlns/";

    private static final XmlNamespace U = XmlNamespace.of("p", "urn:u");

    /** Calls that the old tree refused with an unchecked exception; the new one throws {@code IllegalArgumentException}. */
    static Stream<Arguments> illegal() {
        return Stream.of(
                call("setAttribute(\"a\", \"bad\\u0001\")", () -> new XmlElement("x").setAttribute("a", "bad\u0001")),
                call("setAttribute(\"1a\", \"v\")", () -> new XmlElement("x").setAttribute("1a", "v")),
                call("setAttribute(\"a:b\", \"v\")", () -> new XmlElement("x").setAttribute("a:b", "v")),
                call("setAttribute(\"xmlns\", \"v\")", () -> new XmlElement("x").setAttribute("xmlns", "v")),
                call("setText(\"bad\\u0001\")", () -> new XmlElement("x").setText("bad\u0001")),
                call("new XmlElement(\"1x\")", () -> new XmlElement("1x")),
                call("setAttribute(\"a\", \"\\uD83D\")", () -> new XmlElement("x").setAttribute("a", "\uD83D")),
                call("new XmlComment(\"a--b\")", () -> new XmlComment("a--b")),
                call("new XmlCdata(\"a]]>b\")", () -> new XmlCdata("a]]>b")));
    }

    /** Every pair Appendix B25 lists: prefix, URI, accepted. */
    static Stream<Arguments> namespaceCases() {
        return Stream.of(
                Arguments.of("", "", true),
                Arguments.of(null, null, true),
                Arguments.of("", "urn:d", true),
                Arguments.of("xml", XML_URI, true),
                Arguments.of("p", "x y", true),
                Arguments.of("p", "#x", true),
                Arguments.of("p", ".x", true),
                Arguments.of("XML", "urn:x", true),
                Arguments.of("Xml", "urn:x", true),
                Arguments.of("XMLNS", "urn:x", true),
                Arguments.of("Xmlns", "urn:x", true),
                Arguments.of("xmlfoo", "urn:x", true),
                Arguments.of("XMLfoo", "urn:x", true),
                // (1) a prefix needs a URI
                Arguments.of("p", "", false),
                Arguments.of("p", null, false),
                // (2) illegal XML 1.0 characters anywhere in the URI
                Arguments.of("p", "x\u0000y", false),
                Arguments.of("p", "urn:\u0001x", false),
                Arguments.of("p", "x\uD83Dy", false),
                Arguments.of("p", "x\uFFFEy", false),
                // (3) the URI's first character
                Arguments.of("p", "1x", false),
                Arguments.of("p", "\u0660x", false),
                Arguments.of("p", "$x", false),
                Arguments.of("p", "-x", false),
                Arguments.of("p", " x", false),
                Arguments.of("p", "\tx", false),
                Arguments.of("p", "\rx", false),
                Arguments.of("p", "\nx", false),
                Arguments.of("", "1abc", false),
                // (4) the XML namespace URI with another prefix
                Arguments.of("p", XML_URI, false),
                Arguments.of("", XML_URI, false),
                Arguments.of("XML", XML_URI, false),
                // (5) the xmlns URI with any prefix, including xmlns
                Arguments.of("xmlns", XMLNS_URI, false),
                Arguments.of("p", XMLNS_URI, false),
                Arguments.of("", XMLNS_URI, false),
                // (6) the reserved prefixes with another URI
                Arguments.of("xml", "urn:x", false),
                Arguments.of("xmlns", "urn:x", false),
                // (7) a prefix that is not an NCName
                Arguments.of("1p", "urn:x", false),
                Arguments.of("p:q", "urn:x", false));
    }

    /** Every refused case of Appendix B27. */
    static Stream<Arguments> collisions() {
        return Stream.of(
                call("setNamespace over an earlier declaration", () -> {
                    XmlElement e = new XmlElement("e");
                    e.addNamespaceDeclaration(XmlNamespace.of("p", "u1"));
                    e.setNamespace(XmlNamespace.of("p", "u2"));
                }),
                call("setNamespace over an attribute's prefix",
                        () -> new XmlElement("e").setAttribute(new XmlAttribute("x", "1", XmlNamespace.of("p", "u1")))
                                .setNamespace(XmlNamespace.of("p", "u2"))),
                call("addNamespaceDeclaration over the element's namespace",
                        () -> new XmlElement("e", XmlNamespace.of("p", "u1")).addNamespaceDeclaration(XmlNamespace.of("p", "u2"))),
                call("addNamespaceDeclaration of NONE in a default namespace",
                        () -> new XmlElement("e", XmlNamespace.of("u")).addNamespaceDeclaration(XmlNamespace.NONE)),
                call("addNamespaceDeclaration over an earlier declaration", () -> {
                    XmlElement e = new XmlElement("e");
                    e.addNamespaceDeclaration(XmlNamespace.of("p", "u1"));
                    e.addNamespaceDeclaration(XmlNamespace.of("p", "u2"));
                }),
                call("addNamespaceDeclaration over an attribute's prefix",
                        () -> new XmlElement("e").setAttribute(new XmlAttribute("x", "1", XmlNamespace.of("p", "u1")))
                                .addNamespaceDeclaration(XmlNamespace.of("p", "u2"))),
                call("setAttribute over the element's namespace",
                        () -> new XmlElement("e", XmlNamespace.of("p", "u1"))
                                .setAttribute(new XmlAttribute("x", "1", XmlNamespace.of("p", "u2")))),
                call("setAttribute over a declaration", () -> {
                    XmlElement e = new XmlElement("e");
                    e.addNamespaceDeclaration(XmlNamespace.of("p", "u1"));
                    e.setAttribute(new XmlAttribute("x", "1", XmlNamespace.of("p", "u2")));
                }),
                call("setAttribute over another attribute's prefix",
                        () -> new XmlElement("e").setAttribute(new XmlAttribute("y", "1", XmlNamespace.of("p", "u1")))
                                .setAttribute(new XmlAttribute("x", "2", XmlNamespace.of("p", "u2")))),
                call("setAttribute over the prefix of the attribute of the same local name",
                        () -> new XmlElement("e").setAttribute(new XmlAttribute("x", "1", XmlNamespace.of("p", "u1")))
                                .setAttribute(new XmlAttribute("x", "2", XmlNamespace.of("p", "u2")))),
                call("an attribute in a default namespace", () -> new XmlAttribute("x", "1", XmlNamespace.of("u1"))));
    }

    private static Arguments call(String name, ThrowingCallable callable) {
        return Arguments.of(named(name, callable));
    }

    @Nested
    @DisplayName("Review Focus 3: refused values")
    class RefusedValues {

        @Test
        @DisplayName("a null attribute value is a NullPointerException")
        void shouldThrowNullPointer_whenAttributeValueIsNull() {
            assertThatThrownBy(() -> new XmlElement("x").setAttribute("a", null)).isInstanceOf(NullPointerException.class);
        }

        @ParameterizedTest
        @MethodSource("io.github.carlos_emr.carlos.utility.xml.tree.XmlElementUnitTest#illegal")
        @DisplayName("an illegal name or character is an IllegalArgumentException")
        void shouldThrowIllegalArgument_forIllegalNameOrData(ThrowingCallable call) {
            assertThatThrownBy(call).isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Nested
    @DisplayName("Children and descendants")
    class Children {

        @Test
        @DisplayName("B1: getChild, getChildren, removeChildren and getChildText see direct no-namespace children only")
        void shouldFindDirectNoNamespaceChildren_byName() {
            XmlElement first = new XmlElement("a").setText("1");
            XmlElement namespaced = new XmlElement("a", U).setText("2");
            XmlElement grandchild = new XmlElement("a").setText("g");
            XmlElement last = new XmlElement("a").setText("3");
            XmlElement root = new XmlElement("r").addContent(first).addContent(namespaced)
                    .addContent(new XmlElement("b").addContent(grandchild)).addContent(last);

            assertThat(root.getChildren("a")).containsExactly(first, last);
            assertThat(root.getChild("a")).isSameAs(first);
            assertThat(root.getChild("z")).isNull();
            assertThat(root.getChildText("a")).isEqualTo("1");
            assertThat(root.removeChildren("a")).isTrue();
            assertThat(root.getChildren()).extracting(XmlElement::getQualifiedName).containsExactly("p:a", "b");
            assertThat(first.detach()).isSameAs(first);
            assertThat(root.getChild("b").getChild("a")).isSameAs(grandchild);
        }

        @Test
        @DisplayName("B2: the two-argument forms match the namespace URI, whatever the prefix")
        void shouldFindChildrenByNamespaceUri_whateverThePrefix() {
            XmlElement p = new XmlElement("a", XmlNamespace.of("p", "urn:u"));
            XmlElement q = new XmlElement("a", XmlNamespace.of("q", "urn:u"));
            XmlElement other = new XmlElement("a", XmlNamespace.of("p", "urn:v"));
            XmlElement none = new XmlElement("a");
            XmlElement root = new XmlElement("r").addContent(p).addContent(none).addContent(q).addContent(other);

            assertThat(root.getChildren("a", XmlNamespace.of("x", "urn:u"))).containsExactly(p, q);
            assertThat(root.getChild("a", XmlNamespace.of("urn:u"))).isSameAs(p);
            assertThat(root.getChild("a", XmlNamespace.NONE)).isSameAs(none);
            assertThat(root.getChild("b", XmlNamespace.of("urn:u"))).isNull();
        }

        @Test
        @DisplayName("B3: getChildren() lists every direct child element, in any namespace")
        void shouldListEveryChildElement_inAnyNamespace() {
            XmlElement a = new XmlElement("a");
            XmlElement b = new XmlElement("b", U);
            XmlElement root = new XmlElement("r").addContent(new XmlText("t")).addContent(a)
                    .addContent(new XmlComment("c")).addContent(b);

            assertThat(root.getChildren()).containsExactly(a, b);
            assertThat(new XmlElement("e").getChildren()).isEmpty();
        }

        @Test
        @DisplayName("B4: getDescendants(n) lists every descendant of that name in any namespace, in document order")
        void shouldListDescendantsInDocumentOrder_inAnyNamespace() {
            XmlElement inner = new XmlElement("a", U);
            XmlElement outer = new XmlElement("a").addContent(inner);
            XmlElement deep = new XmlElement("a");
            XmlElement root = new XmlElement("a").addContent(outer).addContent(new XmlElement("b").addContent(deep));

            assertThat(root.getDescendants("a")).containsExactly(outer, inner, deep);
            assertThat(root.getDescendants("z")).isEmpty();
        }

        @Test
        @DisplayName("B5: getDescendants(n, ns) matches the namespace URI")
        void shouldListDescendants_byNameAndNamespaceUri() {
            XmlElement inner = new XmlElement("a", XmlNamespace.of("q", "urn:u"));
            XmlElement outer = new XmlElement("a").addContent(inner);
            XmlElement root = new XmlElement("r").addContent(outer).addContent(new XmlElement("a", U));

            assertThat(root.getDescendants("a", U)).containsExactly(inner, root.getChildren().get(1));
            assertThat(root.getDescendants("a", XmlNamespace.NONE)).containsExactly(outer);
        }
    }

    @Nested
    @DisplayName("Attributes")
    class Attributes {

        @Test
        @DisplayName("B6: getAttributeValue(n) reads the no-namespace attribute, null when absent")
        void shouldReadNoNamespaceAttribute_byLocalName() {
            XmlElement e = new XmlElement("e").setAttribute("a", "1").setAttribute("empty", "")
                    .setAttribute(new XmlAttribute("p", "2", XmlNamespace.of("c", "urn:c")))
                    .setAttribute(new XmlAttribute("space", "preserve", XmlNamespace.XML));

            assertThat(e.getAttributeValue("a")).isEqualTo("1");
            assertThat(e.getAttributeValue("empty")).isEmpty();
            assertThat(e.getAttributeValue("missing")).isNull();
            assertThat(e.getAttributeValue("p")).isNull();
            assertThat(e.getAttributeValue("space")).isNull();
            assertThat(e.getAttribute("a").getValue()).isEqualTo("1");
            assertThat(e.getAttribute("p")).isNull();
        }

        @Test
        @DisplayName("B7: getAttributeValue(n, d) is d when the attribute is absent")
        void shouldReturnDefault_whenAttributeIsAbsent() {
            XmlElement e = new XmlElement("e").setAttribute("a", "");

            assertThat(e.getAttributeValue("missing", "d")).isEqualTo("d");
            assertThat(e.getAttributeValue("a", "d")).isEmpty();
        }

        @Test
        @DisplayName("B8: getAttributes() keeps order and never lists namespace declarations")
        void shouldListAttributesInOrder_withoutNamespaceDeclarations() {
            XmlElement e = new XmlElement("e", XmlNamespace.of("u")).setAttribute("z", "1").setAttribute("a", "2")
                    .setAttribute(new XmlAttribute("m", "3", U));
            e.addNamespaceDeclaration(XmlNamespace.of("d", "urn:d"));

            assertThat(e.getAttributes()).extracting(XmlAttribute::getQualifiedName).containsExactly("z", "a", "p:m");
            assertThatThrownBy(() -> e.getAttributes().add(new XmlAttribute("x", "y")))
                    .isInstanceOf(UnsupportedOperationException.class);
        }

        @Test
        @DisplayName("B9: setAttribute(n, v) replaces in place or appends, and returns the element")
        void shouldReplaceInPlaceOrAppend_whenSettingAttribute() {
            XmlElement e = new XmlElement("o");

            assertThat(e.setAttribute("a", "1")).isSameAs(e);
            e.setAttribute("b", "2").setAttribute("a", "3");
            assertThat(e.getAttributes()).extracting(XmlAttribute::getName, XmlAttribute::getValue)
                    .containsExactly(tuple("a", "3"), tuple("b", "2"));
            e.removeAttribute("a");
            e.setAttribute("a", "4");
            assertThat(e.getAttributes()).extracting(XmlAttribute::getName).containsExactly("b", "a");
        }

        @Test
        @DisplayName("B11: a null attribute value or name is a NullPointerException, a null element name is not")
        void shouldThrowNullPointer_forNullAttributeValueOrName() {
            assertThatThrownBy(() -> new XmlElement("x").setAttribute("a", null)).isInstanceOf(NullPointerException.class);
            assertThatThrownBy(() -> new XmlElement("x").setAttribute(null, "v")).isInstanceOf(NullPointerException.class);
            assertThatThrownBy(() -> new XmlAttribute(null, "v")).isInstanceOf(NullPointerException.class);
            assertThatThrownBy(() -> new XmlAttribute("a", null)).isInstanceOf(NullPointerException.class);
            assertThatThrownBy(() -> new XmlElement((String) null)).isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> new XmlElement("x").setAttribute("a", "1").setAttribute("a", null))
                    .isInstanceOf(NullPointerException.class);
        }

        @Test
        @DisplayName("B11: the name is checked before the value, so an illegal name with a null value is refused as illegal")
        void shouldRefuseIllegalName_beforeCheckingANullValue() {
            assertThatThrownBy(() -> new XmlElement("x").setAttribute("1a", null)).isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> new XmlElement("x").setAttribute("xmlns", null)).isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> new XmlAttribute("1a", null)).isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> new XmlAttribute("xmlns", null)).isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> new XmlAttribute("1a", null, XmlNamespace.of("p", "u"))).isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> new XmlAttribute(null, null)).isInstanceOf(NullPointerException.class);
            // a null value is reported before a default namespace, which no attribute can have
            assertThatThrownBy(() -> new XmlAttribute("a", null, XmlNamespace.of("u"))).isInstanceOf(NullPointerException.class);
        }

        @Test
        @DisplayName("B12: an element or attribute name that is not an NCName, or an attribute named xmlns, is refused")
        void shouldThrowIllegalArgument_forIllegalNames() {
            for (String name : new String[] {"", "1x", "a:b", "a b", "-a"}) {
                assertThatThrownBy(() -> new XmlElement(name)).as(name).isInstanceOf(IllegalArgumentException.class);
                assertThatThrownBy(() -> new XmlAttribute(name, "v")).as(name).isInstanceOf(IllegalArgumentException.class);
            }
            assertThatThrownBy(() -> new XmlAttribute("xmlns", "v")).isInstanceOf(IllegalArgumentException.class);
            assertThat(new XmlAttribute("XMLNS", "v").getName()).isEqualTo("XMLNS");
            assertThat(new XmlAttribute("xmlnsfoo", "v").getName()).isEqualTo("xmlnsfoo");
            assertThat(new XmlElement("xmlns").getName()).isEqualTo("xmlns");
        }

        @Test
        @DisplayName("B13: removeAttribute and removeChildren report whether something was removed")
        void shouldReportRemoval_whenRemovingAttributesOrChildren() {
            XmlElement e = new XmlElement("e").setAttribute("a", "1").addContent(new XmlElement("c"));

            assertThat(e.removeAttribute("a")).isTrue();
            assertThat(e.removeAttribute("a")).isFalse();
            assertThat(e.removeChildren("c")).isTrue();
            assertThat(e.removeChildren("c")).isFalse();
            assertThat(e.getAttributes()).isEmpty();
            assertThat(e.getContentSize()).isZero();
        }

        @Test
        @DisplayName("B26: setAttribute(XmlAttribute) replaces by local name and namespace URI, whatever the prefix")
        void shouldReplaceAttributeByLocalNameAndUri_whenPrefixDiffers() {
            XmlElement e = new XmlElement("q").setAttribute("first", "0");
            e.addNamespaceDeclaration(XmlNamespace.of("p", "u1"));
            e.setAttribute(new XmlAttribute("x", "1", XmlNamespace.of("p", "u1")));
            e.setAttribute("last", "9");
            XmlAttribute replacement = new XmlAttribute("x", "2", XmlNamespace.of("q", "u1"));

            assertThat(e.setAttribute(replacement)).isSameAs(e);
            assertThat(e.getAttributes()).extracting(XmlAttribute::getQualifiedName).containsExactly("first", "q:x", "last");
            assertThat(e.getAttributes().get(1)).isSameAs(replacement);
            e.setAttribute(new XmlAttribute("x", "3", XmlNamespace.of("r", "u2")));
            assertThat(e.getAttributes()).extracting(XmlAttribute::getQualifiedName)
                    .containsExactly("first", "q:x", "last", "r:x");
        }
    }

    @Nested
    @DisplayName("Character data")
    class CharacterData {

        @Test
        @DisplayName("B10: every constructor and setter that takes text refuses illegal characters")
        void shouldRefuseIllegalCharacters_inEveryTextTakingCall() {
            for (String bad : new String[] {"\u0000", "a\u0001", "\u000B", "\uFFFE", "\uFFFF", "\uD83D", "\uDE00x"}) {
                assertThatThrownBy(() -> new XmlText(bad)).isInstanceOf(IllegalArgumentException.class);
                assertThatThrownBy(() -> new XmlCdata(bad)).isInstanceOf(IllegalArgumentException.class);
                assertThatThrownBy(() -> new XmlComment(bad)).isInstanceOf(IllegalArgumentException.class);
                assertThatThrownBy(() -> new XmlProcessingInstruction("p", bad)).isInstanceOf(IllegalArgumentException.class);
                assertThatThrownBy(() -> new XmlAttribute("a", bad)).isInstanceOf(IllegalArgumentException.class);
                assertThatThrownBy(() -> new XmlElement("e").setAttribute("a", bad)).isInstanceOf(IllegalArgumentException.class);
                assertThatThrownBy(() -> new XmlElement("e").setText(bad)).isInstanceOf(IllegalArgumentException.class);
            }
            String legal = "\t\n\r \uD7FF\uE000\uFFFD\uD83D\uDE00";
            assertThatCode(() -> {
                new XmlText(legal);
                new XmlCdata(legal);
                new XmlComment(legal);
                new XmlProcessingInstruction("p", legal);
                new XmlElement("e").setAttribute("a", legal).setText(legal);
            }).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("B10: setText clears the content before it refuses an illegal character")
        void shouldLeaveNoContent_whenSetTextRefusesItsText() {
            XmlElement e = new XmlElement("e").setText("a");

            assertThatThrownBy(() -> e.setText("bad\u0001")).isInstanceOf(IllegalArgumentException.class);
            assertThat(e.getContentSize()).isZero();
        }

        @Test
        @DisplayName("B14: getText() joins the direct text and CDATA children, and is empty when there are none")
        void shouldJoinDirectTextAndCdata_forGetText() {
            XmlElement e = new XmlElement("e").addContent(new XmlText("a")).addContent(new XmlComment("c"))
                    .addContent(new XmlCdata("b")).addContent(new XmlElement("x").setText("no"))
                    .addContent(new XmlProcessingInstruction("p", "d")).addContent(new XmlText("c"));

            assertThat(e.getText()).isEqualTo("abc");
            assertThat(new XmlElement("empty").getText()).isEmpty();
        }

        @Test
        @DisplayName("B15: getTextTrim and getChildText(Trim): trimmed text, null for an absent child, empty for an empty one")
        void shouldTrimText_andReportAbsentChildAsNull() {
            XmlElement e = new XmlElement("e").setText("  a b \n")
                    .addContent(new XmlElement("c").setText(" v ")).addContent(new XmlElement("empty"));

            assertThat(e.getTextTrim()).isEqualTo("a b");
            assertThat(e.getChildText("c")).isEqualTo(" v ");
            assertThat(e.getChildTextTrim("c")).isEqualTo("v");
            assertThat(e.getChildText("empty")).isEmpty();
            assertThat(e.getChildTextTrim("empty")).isEmpty();
            assertThat(e.getChildText("absent")).isNull();
            assertThat(e.getChildTextTrim("absent")).isNull();
        }

        @Test
        @DisplayName("B16: getValue() is all descendant text for an element and the text or data of a leaf")
        void shouldReturnDescendantText_forGetValue() {
            XmlElement m = new XmlElement("m").addContent(new XmlText("a")).addContent(new XmlComment("z"))
                    .addContent(new XmlElement("b").setText("B")).addContent(new XmlCdata("c"))
                    .addContent(new XmlProcessingInstruction("p", "q"));

            assertThat(m.getValue()).isEqualTo("aBc");
            assertThat(new XmlText("t").getValue()).isEqualTo("t");
            assertThat(new XmlCdata("d").getValue()).isEqualTo("d");
            assertThat(new XmlComment("cc").getValue()).isEqualTo("cc");
            assertThat(new XmlProcessingInstruction("p", "dd").getValue()).isEqualTo("dd");
        }

        @Test
        @DisplayName("B17: setText replaces all content with one text node, or with nothing for null")
        void shouldReplaceAllContent_whenSettingText() {
            XmlElement child = new XmlElement("c");
            XmlElement e = new XmlElement("e").addContent(child).addContent(new XmlComment("x"));

            assertThat(e.setText("t")).isSameAs(e);
            assertThat(e.getContent()).containsExactly(new XmlText("t"));
            assertThat(child.detach()).isSameAs(child);
            assertThat(new XmlElement("host").addContent(child).getChildren()).containsExactly(child);
            e.setText(null);
            assertThat(e.getContentSize()).isZero();
            e.setText("");
            assertThat(e.getContent()).containsExactly(new XmlText(""));
        }

        @Test
        @DisplayName("B28: a null text or CDATA holds the empty string")
        void shouldHoldEmptyText_whenTextOrCdataIsNull() {
            assertThat(new XmlText(null).text()).isEmpty();
            assertThat(new XmlCdata(null).text()).isEmpty();
            assertThat(new XmlText(null).getValue()).isEmpty();
            assertThat(new XmlCdata(null).getValue()).isEmpty();
            assertThatThrownBy(() -> new XmlCdata("]]>")).isInstanceOf(IllegalArgumentException.class);
            assertThat(new XmlText("]]>").text()).isEqualTo("]]>");
            assertThat(new XmlCdata("]]").text()).isEqualTo("]]");
        }
    }

    @Nested
    @DisplayName("Comments and processing instructions")
    class Leaves {

        @Test
        @DisplayName("B21a: comments and processing instructions refuse what XML cannot write")
        void shouldRefuseUnwritableCommentsAndInstructions_asListedInB21a() {
            for (ThrowingCallable refused : List.<ThrowingCallable>of(
                    () -> new XmlComment(null), () -> new XmlComment("a--b"), () -> new XmlComment("--"),
                    () -> new XmlComment("a-"), () -> new XmlComment("-"),
                    () -> new XmlProcessingInstruction(null, "d"), () -> new XmlProcessingInstruction("a:b", "d"),
                    () -> new XmlProcessingInstruction("a b", "d"), () -> new XmlProcessingInstruction("", "d"),
                    () -> new XmlProcessingInstruction("1p", "d"), () -> new XmlProcessingInstruction("xml", "d"),
                    () -> new XmlProcessingInstruction("XML", "d"), () -> new XmlProcessingInstruction("xMl", "d"),
                    () -> new XmlProcessingInstruction("p", null), () -> new XmlProcessingInstruction("p", "a?>b"))) {
                assertThatThrownBy(refused).isInstanceOf(IllegalArgumentException.class);
            }
            assertThat(new XmlComment("").text()).isEmpty();
            assertThat(new XmlComment("-a").text()).isEqualTo("-a");
            assertThat(new XmlProcessingInstruction("p", "").data()).isEmpty();
            assertThat(new XmlProcessingInstruction("xml-stylesheet", "href='x'").target()).isEqualTo("xml-stylesheet");
            assertThat(new XmlProcessingInstruction("xmlfoo", "d").target()).isEqualTo("xmlfoo");
            assertThat(new XmlProcessingInstruction("p", "a?b>").data()).isEqualTo("a?b>");
        }
    }

    @Nested
    @DisplayName("Parents and content")
    class Parents {

        @Test
        @DisplayName("B18: an element that has a parent cannot be added again until it is detached")
        void shouldRefuseSecondParent_untilDetached() {
            XmlElement child = new XmlElement("c");
            XmlElement first = new XmlElement("a").addContent(child);
            XmlElement second = new XmlElement("b");

            assertThatThrownBy(() -> second.addContent(child)).isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> first.addContent(child)).isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> second.addContent(0, List.of(child))).isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> new XmlDocument(child)).isInstanceOf(IllegalArgumentException.class);
            assertThat(second.getContentSize()).isZero();
            assertThat(first.getChildren()).containsExactly(child);

            child.detach();

            assertThat(second.addContent(child).getChildren()).containsExactly(child);
            assertThat(first.getContentSize()).isZero();
        }

        @Test
        @DisplayName("B18: an element cannot be added to itself or below itself")
        void shouldRefuseCycle_whenAddingAnAncestor() {
            XmlElement root = new XmlElement("r");
            XmlElement child = new XmlElement("c");
            root.addContent(child);

            assertThatThrownBy(() -> root.addContent(root)).isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> child.addContent(root)).isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> child.addContent(0, List.of(new XmlText("t"), root)))
                    .isInstanceOf(IllegalArgumentException.class);
            assertThat(child.getContentSize()).isZero();
        }

        @Test
        @DisplayName("B19: detach() removes the element from its parent element or document and returns it")
        void shouldRemoveFromParent_whenDetached() {
            XmlElement child = new XmlElement("c");
            XmlElement parent = new XmlElement("p").addContent(new XmlText("a")).addContent(child).addContent(new XmlText("b"));
            XmlElement root = new XmlElement("r");
            XmlDocument document = new XmlDocument(root);

            assertThat(child.detach()).isSameAs(child);
            assertThat(parent.getContent()).containsExactly(new XmlText("a"), new XmlText("b"));
            assertThat(root.detach()).isSameAs(root);
            assertThat(document.toXml(XmlFormat.raw())).isEqualTo("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\r\n");
            assertThat(new XmlElement("lone").detach().getName()).isEqualTo("lone");
        }

        @Test
        @DisplayName("content is read and changed by index, and lists are unmodifiable snapshots")
        void shouldEditContentByIndex_withSnapshotLists() {
            XmlElement a = new XmlElement("a");
            XmlElement e = new XmlElement("report").addContent(new XmlText("t1")).addContent(a).addContent(new XmlText("t2"));
            List<XmlContent> before = e.getContent();

            assertThat(e.removeContent(0)).isEqualTo(new XmlText("t1"));
            XmlElement param = new XmlElement("param");
            assertThat(e.addContent(0, List.of(new XmlText("x"), param, new XmlText("y")))).isSameAs(e);

            assertThat(e.getContentSize()).isEqualTo(5);
            assertThat(e.getContent(1)).isSameAs(param);
            assertThat(e.getText()).isEqualTo("xyt2");
            assertThat(before).hasSize(3);
            assertThatThrownBy(() -> e.getContent().clear()).isInstanceOf(UnsupportedOperationException.class);
            assertThatThrownBy(() -> e.getContent(9)).isInstanceOf(IndexOutOfBoundsException.class);
            assertThatThrownBy(() -> e.addContent(9, List.of(new XmlText("z")))).isInstanceOf(IndexOutOfBoundsException.class);
            assertThatThrownBy(() -> e.addContent((XmlContent) null)).isInstanceOf(NullPointerException.class);
            assertThat(e.removeContent(1)).isSameAs(param);
            assertThat(new XmlElement("host").addContent(param).getChildren()).containsExactly(param);
        }

        @Test
        @DisplayName("setContent replaces all content with one node, even one that was already a child")
        void shouldReplaceAllContent_whenSettingContent() {
            XmlElement child = new XmlElement("c");
            XmlElement e = new XmlElement("e").addContent(new XmlText("a")).addContent(child);

            assertThat(e.setContent(child)).isSameAs(e);
            assertThat(e.getContent()).containsExactly(child);
            XmlElement elsewhere = new XmlElement("x");
            new XmlElement("p").addContent(elsewhere);
            assertThatThrownBy(() -> e.setContent(elsewhere)).isInstanceOf(IllegalArgumentException.class);
            assertThat(e.getContentSize()).isZero();
        }
    }

    @Nested
    @DisplayName("Namespaces")
    class Namespaces {

        @Test
        @DisplayName("B20: setNamespace(null) is no namespace, whose URI is empty")
        void shouldUseNoNamespace_whenNamespaceIsNull() {
            XmlElement e = new XmlElement("e", "p", "urn:u");

            assertThat(e.getQualifiedName()).isEqualTo("p:e");
            assertThat(e.setNamespace(null)).isSameAs(e);
            assertThat(e.getNamespace()).isSameAs(XmlNamespace.NONE);
            assertThat(e.getNamespaceURI()).isEmpty();
            assertThat(e.getQualifiedName()).isEqualTo("e");
            assertThat(new XmlElement("f", (XmlNamespace) null).getNamespace()).isSameAs(XmlNamespace.NONE);
        }

        @Test
        @DisplayName("B21: addNamespaceDeclaration records each new binding and refuses a second URI for a prefix")
        void shouldRecordEachBinding_whenDeclaringNamespaces() {
            XmlElement own = new XmlElement("e", XmlNamespace.of("p", "u"));
            XmlElement none = new XmlElement("n");
            XmlElement s = new XmlElement("s");

            assertThat(own.addNamespaceDeclaration(XmlNamespace.of("p", "u"))).isTrue();
            assertThat(own.addNamespaceDeclaration(XmlNamespace.of("p", "u"))).isFalse();
            assertThat(none.addNamespaceDeclaration(XmlNamespace.NONE)).isTrue();
            assertThat(none.addNamespaceDeclaration(XmlNamespace.XML)).isTrue();
            assertThat(s.addNamespaceDeclaration(XmlNamespace.of("p", "u"))).isTrue();
            assertThat(s.addNamespaceDeclaration(XmlNamespace.of("q", "u"))).isTrue();
            assertThatThrownBy(() -> s.addNamespaceDeclaration(XmlNamespace.of("q", "v"))).isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> new XmlElement("d", XmlNamespace.of("u")).addNamespaceDeclaration(XmlNamespace.NONE))
                    .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> s.addNamespaceDeclaration(null)).isInstanceOf(NullPointerException.class);
        }

        @Test
        @DisplayName("B22: getNamespacesInScope lists the element's own namespace, then every other binding by prefix")
        void shouldListNamespacesInScope_ownFirstThenByPrefix() {
            XmlElement r = new XmlElement("r");
            r.addNamespaceDeclaration(XmlNamespace.of("a", "urn:a"));
            XmlElement be = new XmlElement("e", XmlNamespace.of("b", "urn:b"));
            be.addNamespaceDeclaration(XmlNamespace.of("z", "urn:z"));
            XmlElement f = new XmlElement("f", XmlNamespace.of("urn:d"));
            r.addContent(be).addContent(f);

            assertThat(be.getNamespacesInScope()).containsExactly(XmlNamespace.of("b", "urn:b"), XmlNamespace.NONE,
                    XmlNamespace.of("a", "urn:a"), XmlNamespace.XML, XmlNamespace.of("z", "urn:z"));
            assertThat(f.getNamespacesInScope()).containsExactly(XmlNamespace.of("urn:d"),
                    XmlNamespace.of("a", "urn:a"), XmlNamespace.XML);
            assertThat(new XmlElement("lone").getNamespacesInScope()).containsExactly(XmlNamespace.NONE, XmlNamespace.XML);
        }

        @Test
        @DisplayName("B22: getNamespacesInScope includes the namespaces attributes bring in")
        void shouldIncludeAttributeNamespaces_inScope() {
            XmlElement parent = new XmlElement("r").setAttribute(new XmlAttribute("x", "1", XmlNamespace.of("c", "urn:c")));
            XmlElement child = new XmlElement("k");
            parent.addContent(child);

            assertThat(child.getNamespacesInScope()).containsExactly(XmlNamespace.NONE, XmlNamespace.of("c", "urn:c"),
                    XmlNamespace.XML);
        }

        @Test
        @DisplayName("B25: every BMP first character of a namespace URI enforces XML 1.0 legal text and the first-char rule")
        void shouldMatchFrozenNamespaceUriRule_forEveryFirstCharacter() {
            int refused = 0;
            for (int c = 0; c <= 0xFFFF; c++) {
                char first = (char) c;
                boolean expectedAccepted = XmlCharacters.isLegalText(String.valueOf(first))
                        && !(Character.isDigit(first) || first == '$' || first == '-' || first == ' '
                                || first == '\t' || first == '\r' || first == '\n');
                boolean accepted;
                try {
                    XmlNamespace.of("p", first + "x");
                    accepted = true;
                } catch (IllegalArgumentException _) {
                    accepted = false;
                }
                assertThat(accepted).as("URI first char U+%04X", c).isEqualTo(expectedAccepted);
                refused += accepted ? 0 : 1;
            }

            assertThat(refused).isEqualTo(376 + 29 + 2048 + 2);
        }

        @ParameterizedTest
        @MethodSource("io.github.carlos_emr.carlos.utility.xml.tree.XmlElementUnitTest#namespaceCases")
        @DisplayName("B25: of(prefix, uri) accepts and refuses as listed")
        void shouldValidateNamespace_asListedInB25(String prefix, String uri, boolean accepted) {
            if (accepted) {
                XmlNamespace namespace = XmlNamespace.of(prefix, uri);
                assertThat(namespace.prefix()).isEqualTo(prefix == null ? "" : prefix);
                assertThat(namespace.uri()).isEqualTo(uri == null ? "" : uri);
            } else {
                assertThatThrownBy(() -> XmlNamespace.of(prefix, uri)).isInstanceOf(IllegalArgumentException.class);
            }
        }

        @Test
        @DisplayName("B25: the reserved bindings are the shared constants")
        void shouldReturnConstants_forReservedBindings() {
            assertThat(XmlNamespace.of("", "")).isSameAs(XmlNamespace.NONE);
            assertThat(XmlNamespace.of(null, null)).isSameAs(XmlNamespace.NONE);
            assertThat(XmlNamespace.of("xml", XML_URI)).isSameAs(XmlNamespace.XML);
            assertThat(XmlNamespace.of("urn:d")).isEqualTo(new XmlNamespace("", "urn:d"));
            assertThat(XmlNamespace.of((String) null)).isSameAs(XmlNamespace.NONE);
            assertThat(new XmlElement("a", new XmlNamespace("", "")).getNamespace()).isSameAs(XmlNamespace.NONE);
            assertThat(new XmlElement("a").setNamespace(new XmlNamespace("", "")).getNamespace()).isSameAs(XmlNamespace.NONE);
            assertThat(new XmlElement("a", new XmlNamespace("xml", XML_URI)).getNamespace()).isSameAs(XmlNamespace.XML);
            assertThatThrownBy(() -> new XmlNamespace("1p", "urn:x")).isInstanceOf(IllegalArgumentException.class);
        }

        @ParameterizedTest
        @MethodSource("io.github.carlos_emr.carlos.utility.xml.tree.XmlElementUnitTest#collisions")
        @DisplayName("B27: a prefix cannot be bound to two URIs on one element")
        void shouldThrowIllegalArgument_whenPrefixWouldBeBoundTwice(ThrowingCallable call) {
            assertThatThrownBy(call).isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        @DisplayName("B27: the allowed cases leave the element as built")
        void shouldAllowBindings_thatDoNotCollide() {
            XmlElement defaulted = new XmlElement("e").setAttribute("x", "1").setNamespace(XmlNamespace.of("u1"));
            XmlElement parent = new XmlElement("e").addContent(new XmlElement("c", XmlNamespace.of("p", "u1")));
            parent.setNamespace(XmlNamespace.of("p", "u2"));
            XmlElement nested = new XmlElement("e", XmlNamespace.of("p", "u1"))
                    .addContent(new XmlElement("c", XmlNamespace.of("p", "u2")));
            XmlElement appended = new XmlElement("e").setAttribute(new XmlAttribute("x", "1", XmlNamespace.of("p", "u1")))
                    .setAttribute("x", "2");

            assertThat(defaulted.getNamespaceURI()).isEqualTo("u1");
            assertThat(parent.getQualifiedName()).isEqualTo("p:e");
            assertThat(nested.getChild("c", XmlNamespace.of("u2"))).isNotNull();
            assertThat(appended.getAttributes()).extracting(XmlAttribute::getQualifiedName).containsExactly("p:x", "x");
            XmlElement withOtherDecl = new XmlElement("e");
            withOtherDecl.addNamespaceDeclaration(XmlNamespace.of("q", "u1"));
            withOtherDecl.setNamespace(XmlNamespace.of("p", "u2"));
            assertThat(withOtherDecl.getQualifiedName()).isEqualTo("p:e");
            assertThat(new XmlElement("e").setAttribute(new XmlAttribute("x", "1", XmlNamespace.of("p", "u1")))
                    .removeAttribute("x")).isFalse();
        }

        @Test
        @DisplayName("B29: namespaces are equal when prefix and URI are both equal")
        void shouldCompareNamespaces_byPrefixAndUri() {
            assertThat(XmlNamespace.of("p", "u")).isEqualTo(XmlNamespace.of("p", "u"))
                    .hasSameHashCodeAs(XmlNamespace.of("p", "u"));
            assertThat(XmlNamespace.of("p", "u")).isNotEqualTo(XmlNamespace.of("q", "u"));
            assertThat(XmlNamespace.of("p", "u")).isNotEqualTo(XmlNamespace.of("p", "v"));
        }
    }

    @Nested
    @DisplayName("Null arguments")
    class NullArguments {

        @Test
        @DisplayName("B30: a null name matches any name, a null namespace is no namespace, and nothing throws")
        void shouldMatchAnyName_whenNameIsNull() {
            XmlElement a = new XmlElement("a").setText(" A ");
            XmlElement b = new XmlElement("b");
            XmlElement inU = new XmlElement("c", U);
            XmlElement deep = new XmlElement("d", U);
            XmlElement root = new XmlElement("r").setAttribute("x", "1").addContent(a).addContent(inU.addContent(deep))
                    .addContent(b);

            assertThat(root.getChild(null)).isSameAs(a);
            assertThat(root.getChildren(null)).containsExactly(a, b);
            assertThat(root.getChildText(null)).isEqualTo(" A ");
            assertThat(root.getChildTextTrim(null)).isEqualTo("A");
            assertThat(root.getChild(null, U)).isSameAs(inU);
            assertThat(root.getChildren(null, U)).containsExactly(inU);
            assertThat(root.getChild("a", null)).isSameAs(a);
            assertThat(root.getChildren("c", null)).isEmpty();
            assertThat(root.getDescendants(null)).containsExactly(a, inU, deep, b);
            assertThat(root.getDescendants(null, U)).containsExactly(inU, deep);
            assertThat(root.getDescendants("a", null)).containsExactly(a);
            assertThat(root.getAttribute(null)).isNull();
            assertThat(root.getAttributeValue(null)).isNull();
            assertThat(root.getAttributeValue(null, "d")).isEqualTo("d");
            assertThat(root.removeAttribute(null)).isFalse();
            assertThat(root.removeChildren(null)).isTrue();
            assertThat(root.getChildren()).containsExactly(inU);
        }
    }
}
