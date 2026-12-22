/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.utility.xml.tree;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Named.named;

import java.io.StringReader;
import java.util.List;
import java.util.function.Consumer;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * The output contract (Appendix A of the JDOM2 removal plan): one case per row and format, each
 * input built or parsed as the row says, each expected string written exactly as the appendix
 * prints it.
 */
@Tag("unit")
@DisplayName("XML tree writer: output contract")
class XmlTreeWriterUnitTest {

    private static final String DECLARATION = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\r\n";
    private static final XmlFormat RAW = XmlFormat.raw();
    private static final XmlFormat PRETTY = XmlFormat.pretty();
    private static final XmlFormat RAW_EXPAND = XmlFormat.raw().withExpandedEmptyElements();
    private static final XmlFormat PRETTY_EXPAND = XmlFormat.pretty().withExpandedEmptyElements();
    private static final XmlFormat RAW_LITERAL = XmlFormat.raw().withLiteralSupplementaryCharacters();
    private static final String DISABLE = "javax.xml.transform.disable-output-escaping";
    private static final String ENABLE = "javax.xml.transform.enable-output-escaping";
    private static final String DISABLE_PI = "<?" + DISABLE + "?>";
    private static final String ENABLE_PI = "<?" + ENABLE + "?>";

    private static final String A2 = "<flowsheet xmlns=\"flowsheets.oscarehr.org\" name=\"n\" display_name=\"d\" zeta=\"1\" "
            + "alpha=\"2\" xmlns:x=\"urn:x\" x:b=\"3\"><item value_name=\"v\" measurement_type=\"A1C\" display_name=\"dd\"/></flowsheet>";
    private static final String A4_TEXT = "a<b>c&d\"e'f\ng\rh\ti\u00A0j\u0085k\u2028l\uD83D\uDE00m\u00E9";
    private static final String A7 = "<r>line1\nline2\r\nline3 &lt; &amp; &gt; &quot; &apos; &#65; &#x1F600; "
            + "<![CDATA[<raw> & ]]>tail<!--c--><?pi data?><e/><e></e><e> </e></r>";
    private static final String A10 = "<a>\n  <b>  text  </b>\n  <c>one<d/>two</c>\n  <e>   </e>\n"
            + "  <f xml:space=\"preserve\">  keep <g/> </f>\n  <h><![CDATA[  cd  ]]></h><i>x<!--cm-->y</i>"
            + "<j><k><l>deep</l></k></j>\n</a>";
    private static final String A12 = "<?xml version=\"1.0\" encoding=\"ISO-8859-1\" standalone=\"yes\"?>"
            + "<!--before--><?pi x?><r a=\"1\"/><!--after-->";
    private static final String A18 = "<b:e xmlns:z='urn:z' xmlns:b='urn:b' xmlns:a='urn:a' c:p='1' xmlns:c='urn:c' q='2'>"
            + "<b:k xmlns:b='urn:b' a:r='1'/><k xmlns:b='urn:other'><b:m/></k><n xmlns='urn:d'><o/></n></b:e>";
    private static final String A42_TEXT = "<&\"'\t\r\n\uD83D\uDE00x";
    private static final String A42_TEXT_ESCAPED = "&lt;&amp;\"'\t&#xD;\r\n&#x1f600;x";
    private static final String A42_TEXT_LITERAL = "&lt;&amp;\"'\t&#xD;\r\n\uD83D\uDE00x";
    private static final String A42_ATTR_ESCAPED = "&lt;&amp;&quot;'&#x9;&#xD;&#xA;&#x1f600;x";
    private static final String A42_ATTR_LITERAL = "&lt;&amp;&quot;'&#x9;&#xD;&#xA;\uD83D\uDE00x";
    private static final String A42_RAW = "<r v=\"&lt;\">" + DISABLE_PI + A42_TEXT_ESCAPED
            + "<k v=\"" + A42_ATTR_ESCAPED + "\" /><p:m xmlns:p=\"urn:a&amp;b&lt;&quot;c\" />"
            + "<n xmlns=\"urn:d&amp;&quot;\" />" + ENABLE_PI + "&lt;b&gt;<k v=\"&lt;\" /></r>";
    private static final String A42_RAW_LITERAL = "<r v=\"&lt;\">" + DISABLE_PI + A42_TEXT_LITERAL
            + "<k v=\"" + A42_ATTR_LITERAL + "\" /><p:m xmlns:p=\"urn:a&amp;b&lt;&quot;c\" />"
            + "<n xmlns=\"urn:d&amp;&quot;\" />" + ENABLE_PI + "&lt;b&gt;<k v=\"&lt;\" /></r>";
    private static final String A44 = "<?" + DISABLE + "?><z a='&lt;'>&lt;z&gt;</z>";
    private static final String A44_AFTER = "<z/><?" + DISABLE + "?><!--m-->";
    private static final String A48 = "<r xml:space='preserve'><?" + DISABLE + "?> &lt;a&gt; <k> &lt;b&gt; </k><?" + ENABLE + "?> &lt;c&gt; </r>";
    private static final String A49 = "<r><?" + DISABLE + "?>&lt;p&gt;<?" + ENABLE + " x?>&lt;q&gt;</r>";

    @FunctionalInterface
    interface Output {
        String write() throws Exception;
    }

    static Stream<Arguments> rows() {
        return Stream.of(
                row("A1", () -> parse("<r a=\"1\"/>").toXml(RAW),
                        DECLARATION + "<r a=\"1\" />\r\n"),
                row("A2", () -> root(A2).toXml(RAW),
                        "<flowsheet xmlns=\"flowsheets.oscarehr.org\" xmlns:x=\"urn:x\" name=\"n\" display_name=\"d\" zeta=\"1\" "
                                + "alpha=\"2\" x:b=\"3\"><item value_name=\"v\" measurement_type=\"A1C\" display_name=\"dd\" /></flowsheet>"),
                row("A3", () -> parse(A2).toXml(PRETTY),
                        DECLARATION + "<flowsheet xmlns=\"flowsheets.oscarehr.org\" xmlns:x=\"urn:x\" name=\"n\" display_name=\"d\" "
                                + "zeta=\"1\" alpha=\"2\" x:b=\"3\">\r\n  <item value_name=\"v\" measurement_type=\"A1C\" "
                                + "display_name=\"dd\" />\r\n</flowsheet>\r\n"),
                row("A4 raw", () -> new XmlElement("t").setText(A4_TEXT).toXml(RAW),
                        "<t>a&lt;b&gt;c&amp;d\"e'f\r\ng&#xD;h\ti\u00A0j\u0085k\u2028l&#x1f600;m\u00E9</t>"),
                row("A4 pretty", () -> new XmlElement("t").setText(A4_TEXT).toXml(PRETTY),
                        "<t>a&lt;b&gt;c&amp;d\"e'f\r\ng&#xD;h\ti\u00A0j\u0085k\u2028l&#x1f600;m\u00E9</t>"),
                row("A5", () -> new XmlElement("t").setText(A4_TEXT).toXml(RAW_LITERAL),
                        "<t>a&lt;b&gt;c&amp;d\"e'f\r\ng&#xD;h\ti\u00A0j\u0085k\u2028l\uD83D\uDE00m\u00E9</t>"),
                row("A6 raw", () -> new XmlElement("t").setAttribute("v", A4_TEXT).toXml(RAW),
                        "<t v=\"a&lt;b&gt;c&amp;d&quot;e'f&#xA;g&#xD;h&#x9;i\u00A0j\u0085k\u2028l&#x1f600;m\u00E9\" />"),
                row("A6 raw + literal", () -> new XmlElement("t").setAttribute("v", A4_TEXT).toXml(RAW_LITERAL),
                        "<t v=\"a&lt;b&gt;c&amp;d&quot;e'f&#xA;g&#xD;h&#x9;i\u00A0j\u0085k\u2028l\uD83D\uDE00m\u00E9\" />"),
                row("A7", () -> parse(A7).toXml(RAW),
                        DECLARATION + "<r>line1\r\nline2\r\nline3 &lt; &amp; &gt; \" ' A &#x1f600; <![CDATA[<raw> & ]]>tail"
                                + "<!--c--><?pi data?><e /><e /><e> </e></r>\r\n"),
                row("A8", () -> parse(A7).toXml(PRETTY),
                        DECLARATION + "<r>\r\n  line1\r\nline2\r\nline3 &lt; &amp; &gt; \" ' A &#x1f600; <![CDATA[<raw> & ]]>tail"
                                + "\r\n  <!--c-->\r\n  <?pi data?>\r\n  <e />\r\n  <e />\r\n  <e />\r\n</r>\r\n"),
                row("A9", () -> root(A7).toXml(RAW_EXPAND),
                        "<r>line1\r\nline2\r\nline3 &lt; &amp; &gt; \" ' A &#x1f600; <![CDATA[<raw> & ]]>tail<!--c--><?pi data?>"
                                + "<e></e><e></e><e> </e></r>"),
                row("A10", () -> parse(A10).toXml(PRETTY),
                        DECLARATION + "<a>\r\n  <b>text</b>\r\n  <c>\r\n    one\r\n    <d />\r\n    two\r\n  </c>\r\n  <e />\r\n"
                                + "  <f xml:space=\"preserve\">  keep <g /> </f>\r\n  <h><![CDATA[cd]]></h>\r\n  <i>\r\n    x\r\n"
                                + "    <!--cm-->\r\n    y\r\n  </i>\r\n  <j>\r\n    <k>\r\n      <l>deep</l>\r\n    </k>\r\n  </j>\r\n"
                                + "</a>\r\n"),
                row("A11", () -> parse(A10).toXml(RAW),
                        DECLARATION + "<a>\r\n  <b>  text  </b>\r\n  <c>one<d />two</c>\r\n  <e>   </e>\r\n"
                                + "  <f xml:space=\"preserve\">  keep <g /> </f>\r\n  <h><![CDATA[  cd  ]]></h><i>x<!--cm-->y</i>"
                                + "<j><k><l>deep</l></k></j>\r\n</a>\r\n"),
                row("A12", () -> parse(A12).toXml(RAW),
                        DECLARATION + "<!--before--><?pi x?><r a=\"1\" /><!--after-->\r\n"),
                row("A13", () -> parse(A12).toXml(PRETTY),
                        DECLARATION + "<!--before-->\r\n<?pi x?>\r\n<r a=\"1\" />\r\n<!--after-->\r\n"),
                row("A14", () -> soapEnvelope("u&<", "p", "r"),
                        DECLARATION + "<soap:Envelope xmlns:soap=\"http://schemas.xmlsoap.org/soap/envelope/\"><soap:Body>"
                                + "<ns1:getSession xmlns:ns1=\"urn:OMDAutomatedAuthentication\"><username>u&amp;&lt;</username>"
                                + "<password>p</password><incomingRequestor>r</incomingRequestor></ns1:getSession></soap:Body>"
                                + "</soap:Envelope>\r\n"),
                row("A15", () -> new XmlElement("flowsheet", XmlNamespace.of("flowsheets.oscarehr.org"))
                                .addContent(new XmlElement("item").setAttribute("a", "1"))
                                .addContent(new XmlElement("item", XmlNamespace.of("flowsheets.oscarehr.org")).setAttribute("a", "2"))
                                .toXml(RAW),
                        "<flowsheet xmlns=\"flowsheets.oscarehr.org\"><item xmlns=\"\" a=\"1\" /><item a=\"2\" /></flowsheet>"),
                row("A16 raw", () -> a16().toXml(RAW), "<x><y /><z></z></x>"),
                row("A16 pretty", () -> a16().toXml(PRETTY), "<x>\r\n  <y />\r\n  <z />\r\n</x>"),
                row("A16 raw + expand", () -> a16().toXml(RAW_EXPAND), "<x><y></y><z></z></x>"),
                row("A16 pretty + expand", () -> a16().toXml(PRETTY_EXPAND), "<x>\r\n  <y></y>\r\n  <z></z>\r\n</x>"),
                row("A17", () -> a17().toXml(RAW),
                        "<b:e xmlns:b=\"urn:b\" xmlns:a=\"urn:a\" xmlns:c=\"urn:c\" xmlns:y=\"urn:y\" xmlns:z=\"urn:z\" c:p=\"1\" q=\"2\" />"),
                row("A18", () -> root(A18).toXml(RAW),
                        "<b:e xmlns:b=\"urn:b\" xmlns:a=\"urn:a\" xmlns:c=\"urn:c\" xmlns:z=\"urn:z\" c:p=\"1\" q=\"2\"><b:k a:r=\"1\" />"
                                + "<k xmlns:b=\"urn:other\"><b:m /></k><n xmlns=\"urn:d\"><o /></n></b:e>"),
                row("A19", () -> new XmlElement("host").addContent(root(A18).getChildren().get(0).detach()).toXml(RAW),
                        "<host><b:k xmlns:b=\"urn:b\" xmlns:a=\"urn:a\" a:r=\"1\" /></host>"),
                row("A20", () -> root("<r a=\" x\ty\nz \" b='q\"q'><c xmlns=\"u1\"><d xmlns=\"\"/><e xmlns=\"u1\"/></c></r>").toXml(RAW),
                        "<r a=\" x y z \" b=\"q&quot;q\"><c xmlns=\"u1\"><d xmlns=\"\" /><e /></c></r>"),
                row("A21", () -> new XmlElement("c").addContent(new XmlCdata("a]]")).addContent(new XmlText("x]]>y")).toXml(RAW),
                        "<c><![CDATA[a]]]]>x]]&gt;y</c>"),
                row("A22 pretty", () -> new XmlElement("q").setText("  select *\n  from x\n  where a >= 1  ").toXml(PRETTY),
                        "<q>select *\r\n  from x\r\n  where a &gt;= 1</q>"),
                row("A22 raw", () -> new XmlElement("q").setText("  select *\n  from x\n  where a >= 1  ").toXml(RAW),
                        "<q>  select *\r\n  from x\r\n  where a &gt;= 1  </q>"),
                row("A23", () -> new XmlElement("p").addContent(new XmlElement("q").setText(" a "))
                                .addContent(new XmlElement("q2").setText("\n")).toXml(PRETTY),
                        "<p>\r\n  <q>a</q>\r\n  <q2 />\r\n</p>"),
                row("A24 raw", () -> root("<r><![CDATA[l1\nl2\r\nl3 \t]]><?p?><?q  d  ?><!-- c\nd --></r>").toXml(RAW),
                        "<r><![CDATA[l1\nl2\nl3 \t]]><?p?><?q d  ?><!-- c\nd --></r>"),
                row("A24 pretty", () -> root("<r><![CDATA[l1\nl2\r\nl3 \t]]><?p?><?q  d  ?><!-- c\nd --></r>").toXml(PRETTY),
                        "<r>\r\n  <![CDATA[l1\nl2\nl3]]>\r\n  <?p?>\r\n  <?q d  ?>\r\n  <!-- c\nd -->\r\n</r>"),
                row("A25 first", () -> root("<r>  <![CDATA[ x ]]>  </r>").toXml(PRETTY), "<r><![CDATA[x]]></r>"),
                row("A25 second", () -> root("<r><a/><![CDATA[   ]]><b/></r>").toXml(PRETTY), "<r>\r\n  <a />\r\n  <b />\r\n</r>"),
                row("A26", () -> root("<r><a/> t1 <b/>\n\n<c/></r>").toXml(PRETTY),
                        "<r>\r\n  <a />\r\n  t1\r\n  <b />\r\n  <c />\r\n</r>"),
                row("A27", () -> root("<r xml:space='preserve'> <a xml:space='default'> <b/> </a> </r>").toXml(PRETTY),
                        "<r xml:space=\"preserve\"> <a xml:space=\"default\">\r\n    <b />\r\n  </a> </r>"),
                row("A28 first", () -> new XmlElement("o").setAttribute("a", "1").setAttribute("b", "2").setAttribute("a", "3").toXml(RAW),
                        "<o a=\"3\" b=\"2\" />"),
                row("A28 then", () -> a28().toXml(RAW), "<o b=\"2\" a=\"4\" />"),
                row("A29 first", () -> new XmlElement("i").setAttribute("z", "1").setAttribute("a", "2").setText("x\ty").toXml(PRETTY),
                        "<i z=\"1\" a=\"2\">x\ty</i>"),
                row("A29 second", () -> new XmlElement("i").setText("\u00A0").toXml(PRETTY), "<i>\u00A0</i>"),
                row("A30 1", () -> reportWrapper("<report a='1'/>"), "<report></report>"),
                row("A30 2", () -> reportWrapper("<report xmlns='urn:d'/>"), "<report xmlns=\"urn:d\"></report>"),
                row("A30 3", () -> reportWrapper("<l xmlns='urn:d' xmlns:p='urn:p'><p:report/></l>"),
                        "<p:report xmlns:p=\"urn:p\" xmlns=\"urn:d\"></p:report>"),
                row("A30 4", () -> reportWrapper("<l xmlns:p='urn:p' xmlns:q='urn:q'><p:report/></l>"),
                        "<p:report xmlns:p=\"urn:p\" xmlns:q=\"urn:q\"></p:report>"),
                row("A30 5", () -> reportWrapper("<l xmlns:q='urn:q'><report/></l>"), "<report xmlns:q=\"urn:q\"></report>"),
                row("A31", () -> a31().toXml(RAW), "<report>x<param />y<a />t2</report>"),
                row("A32 1", () -> root("<i><!--c--></i>").toXml(PRETTY), "<i>\r\n  <!--c-->\r\n</i>"),
                row("A32 2", () -> root("<i><?p d?></i>").toXml(PRETTY), "<i>\r\n  <?p d?>\r\n</i>"),
                row("A32 3", () -> root("<i><e/></i>").toXml(PRETTY), "<i>\r\n  <e />\r\n</i>"),
                row("A32 4", () -> root("<i>  <!--c-->  </i>").toXml(PRETTY), "<i>\r\n  <!--c-->\r\n</i>"),
                row("A32 5", () -> root("<i><!--a--><!--b--></i>").toXml(PRETTY), "<i>\r\n  <!--a-->\r\n  <!--b-->\r\n</i>"),
                row("A32 1 expand", () -> root("<i><!--c--></i>").toXml(PRETTY_EXPAND), "<i>\r\n  <!--c-->\r\n</i>"),
                row("A32 2 expand", () -> root("<i><?p d?></i>").toXml(PRETTY_EXPAND), "<i>\r\n  <?p d?>\r\n</i>"),
                row("A32 3 expand", () -> root("<i><e/></i>").toXml(PRETTY_EXPAND), "<i>\r\n  <e></e>\r\n</i>"),
                row("A32 4 expand", () -> root("<i>  <!--c-->  </i>").toXml(PRETTY_EXPAND), "<i>\r\n  <!--c-->\r\n</i>"),
                row("A32 5 expand", () -> root("<i><!--a--><!--b--></i>").toXml(PRETTY_EXPAND), "<i>\r\n  <!--a-->\r\n  <!--b-->\r\n</i>"),
                row("A33 1", () -> root("<i>a<![CDATA[b]]>c</i>").toXml(PRETTY), "<i>a<![CDATA[b]]>c</i>"),
                row("A33 2", () -> root("<i><![CDATA[ ]]></i>").toXml(PRETTY), "<i />"),
                row("A33 3", () -> root("<i>\n</i>").toXml(PRETTY), "<i />"),
                row("A33 4", () -> root("<i>a<!--c-->b</i>").toXml(PRETTY), "<i>\r\n  a\r\n  <!--c-->\r\n  b\r\n</i>"),
                row("A33 5", () -> root("<i> a <e/></i>").toXml(PRETTY), "<i>\r\n  a\r\n  <e />\r\n</i>"),
                row("A33 6", () -> root("<i><e/> a </i>").toXml(PRETTY), "<i>\r\n  <e />\r\n  a\r\n</i>"),
                row("A33 1 expand", () -> root("<i>a<![CDATA[b]]>c</i>").toXml(PRETTY_EXPAND), "<i>a<![CDATA[b]]>c</i>"),
                row("A33 2 expand", () -> root("<i><![CDATA[ ]]></i>").toXml(PRETTY_EXPAND), "<i></i>"),
                row("A33 3 expand", () -> root("<i>\n</i>").toXml(PRETTY_EXPAND), "<i></i>"),
                row("A33 4 expand", () -> root("<i>a<!--c-->b</i>").toXml(PRETTY_EXPAND), "<i>\r\n  a\r\n  <!--c-->\r\n  b\r\n</i>"),
                row("A33 5 expand", () -> root("<i> a <e/></i>").toXml(PRETTY_EXPAND), "<i>\r\n  a\r\n  <e></e>\r\n</i>"),
                row("A33 6 expand", () -> root("<i><e/> a </i>").toXml(PRETTY_EXPAND), "<i>\r\n  <e></e>\r\n  a\r\n</i>"),
                row("A34 1", () -> root("<r xml:space='preserve'><a><b/> </a></r>").toXml(PRETTY),
                        "<r xml:space=\"preserve\"><a><b /> </a></r>"),
                row("A34 2", () -> root("<r><a xml:space='preserve'><b> <c/> </b></a></r>").toXml(PRETTY),
                        "<r>\r\n  <a xml:space=\"preserve\"><b> <c /> </b></a>\r\n</r>"),
                row("A34 3", () -> root("<r xml:space='PRESERVE'> <a/> </r>").toXml(PRETTY),
                        "<r xml:space=\"PRESERVE\">\r\n  <a />\r\n</r>"),
                row("A34 4", () -> root("<r><a xml:space='preserve'/><b/></r>").toXml(PRETTY),
                        "<r>\r\n  <a xml:space=\"preserve\" />\r\n  <b />\r\n</r>"),
                row("A34 5", () -> root("<r xml:space='preserve'><a xml:space='foo'> <b/> </a></r>").toXml(PRETTY),
                        "<r xml:space=\"preserve\"><a xml:space=\"foo\"> <b /> </a></r>"),
                row("A34 6", () -> root("<r><a space='preserve'> <b/> </a></r>").toXml(PRETTY),
                        "<r>\r\n  <a space=\"preserve\">\r\n    <b />\r\n  </a>\r\n</r>"),
                row("A35 1", () -> i(new XmlText("x"), new XmlCdata(""), new XmlText("y")).toXml(PRETTY), "<i>x<![CDATA[]]>y</i>"),
                row("A35 2", () -> i(new XmlText("x"), new XmlCdata("")).toXml(PRETTY), "<i>x</i>"),
                row("A35 3", () -> i(new XmlCdata(""), new XmlText("y")).toXml(PRETTY), "<i>y</i>"),
                row("A35 4", () -> i(new XmlText("  a  "), new XmlCdata("  b  "), new XmlText("  c  ")).toXml(PRETTY),
                        "<i>a  <![CDATA[  b  ]]>  c</i>"),
                row("A35 5", () -> i(new XmlText(" "), new XmlCdata(" a ")).toXml(PRETTY), "<i><![CDATA[a]]></i>"),
                row("A35 6", () -> i(new XmlText("a\n"), new XmlCdata("b"), new XmlText("\nc")).toXml(PRETTY),
                        "<i>a\r\n<![CDATA[b]]>\r\nc</i>"),
                row("A35 7", () -> i(new XmlCdata(""), new XmlCdata("")).toXml(PRETTY), "<i />"),
                row("A35 8", () -> i(new XmlText("x"), new XmlCdata(""), new XmlElement("e")).toXml(PRETTY),
                        "<i>\r\n  x\r\n  <e />\r\n</i>"),
                row("A36 1", () -> i(new XmlText("x"), new XmlCdata(""), new XmlText("y")).toXml(RAW), "<i>x<![CDATA[]]>y</i>"),
                row("A36 2", () -> i(new XmlText("x"), new XmlCdata("")).toXml(RAW), "<i>x<![CDATA[]]></i>"),
                row("A36 3", () -> i(new XmlCdata(""), new XmlText("y")).toXml(RAW), "<i><![CDATA[]]>y</i>"),
                row("A36 4", () -> i(new XmlText("  a  "), new XmlCdata("  b  "), new XmlText("  c  ")).toXml(RAW),
                        "<i>  a  <![CDATA[  b  ]]>  c  </i>"),
                row("A36 5", () -> i(new XmlText(" "), new XmlCdata(" a ")).toXml(RAW), "<i> <![CDATA[ a ]]></i>"),
                row("A36 6", () -> i(new XmlText("a\n"), new XmlCdata("b"), new XmlText("\nc")).toXml(RAW),
                        "<i>a\r\n<![CDATA[b]]>\r\nc</i>"),
                row("A36 7", () -> i(new XmlCdata(""), new XmlCdata("")).toXml(RAW), "<i><![CDATA[]]><![CDATA[]]></i>"),
                row("A36 8", () -> i(new XmlText("x"), new XmlCdata(""), new XmlElement("e")).toXml(RAW), "<i>x<![CDATA[]]><e /></i>"),
                row("A37 1 raw", () -> a37(x -> x.setText(null)).toXml(RAW), "<x />"),
                row("A37 1 pretty", () -> a37(x -> x.setText(null)).toXml(PRETTY), "<x />"),
                row("A37 2 raw", () -> a37(x -> x.setText("a").setText(null)).toXml(RAW), "<x />"),
                row("A37 2 pretty", () -> a37(x -> x.setText("a").setText(null)).toXml(PRETTY), "<x />"),
                row("A37 3 raw", () -> a37(x -> x.addContent(new XmlText(null))).toXml(RAW), "<x></x>"),
                row("A37 3 pretty", () -> a37(x -> x.addContent(new XmlText(null))).toXml(PRETTY), "<x />"),
                row("A37 4 raw", () -> a37(x -> x.addContent(new XmlCdata(null))).toXml(RAW), "<x><![CDATA[]]></x>"),
                row("A37 4 pretty", () -> a37(x -> x.addContent(new XmlCdata(null))).toXml(PRETTY), "<x />"),
                row("A38 1 raw", () -> root("<i>x<![CDATA[]]>y</i>").toXml(RAW), "<i><![CDATA[x]]>y</i>"),
                row("A38 1 pretty", () -> root("<i>x<![CDATA[]]>y</i>").toXml(PRETTY), "<i><![CDATA[x]]>y</i>"),
                row("A38 2 raw", () -> root("<i><![CDATA[]]>y</i>").toXml(RAW), "<i><![CDATA[]]>y</i>"),
                row("A38 2 pretty", () -> root("<i><![CDATA[]]>y</i>").toXml(PRETTY), "<i>y</i>"),
                row("A38 3 raw", () -> root("<i>  <![CDATA[]]>  </i>").toXml(RAW), "<i><![CDATA[  ]]>  </i>"),
                row("A38 3 pretty", () -> root("<i>  <![CDATA[]]>  </i>").toXml(PRETTY), "<i />"),
                row("A39 1", () -> root("<a xmlns:xml='http://www.w3.org/XML/1998/namespace'><b xml:lang='en'/></a>").toXml(RAW),
                        "<a><b xml:lang=\"en\" /></a>"),
                row("A39 2", () -> root("<a xmlns:p='urn:p'><p:b xmlns:p='urn:p'/><c xmlns:p='urn:p' p:x='1'/></a>").toXml(RAW),
                        "<a xmlns:p=\"urn:p\"><p:b /><c p:x=\"1\" /></a>"),
                row("A39 3", () -> root("<a xmlns='urn:d'><b xmlns='urn:d'/><c xmlns=''><d xmlns=''/></c></a>").toXml(RAW),
                        "<a xmlns=\"urn:d\"><b /><c xmlns=\"\"><d /></c></a>"),
                row("A40 first", () -> a40s().toXml(RAW), "<s xmlns:p=\"u\" xmlns:q=\"u\" />"),
                row("A40 second", () -> a40q().toXml(RAW), "<q xmlns:p=\"u1\" xmlns:q=\"u1\" q:x=\"2\" />"),
                row("A41 1", () -> r(disable(), t("<a>")).toXml(RAW), "<r>" + DISABLE_PI + "&lt;a&gt;</r>"),
                row("A41 2", () -> r(new XmlProcessingInstruction(DISABLE, "x y"), t("<a>")).toXml(RAW),
                        "<r><?" + DISABLE + " x y?>&lt;a&gt;</r>"),
                row("A41 3", () -> r(new XmlProcessingInstruction("javax.xml.transform.Disable-output-escaping", ""), t("<a>")).toXml(RAW),
                        "<r><?javax.xml.transform.Disable-output-escaping?>&lt;a&gt;</r>"),
                row("A41 4", () -> r(enable(), t("<a>")).toXml(RAW), "<r>" + ENABLE_PI + "&lt;a&gt;</r>"),
                row("A42 raw", () -> a42().toXml(RAW), A42_RAW),
                row("A42 raw + literal", () -> a42().toXml(RAW_LITERAL), A42_RAW_LITERAL),
                row("A42 pretty", () -> a42().toXml(PRETTY),
                        "<r v=\"&lt;\">\r\n  " + DISABLE_PI + "\r\n  " + A42_TEXT_ESCAPED + "\r\n  <k v=\"" + A42_ATTR_ESCAPED
                                + "\" />\r\n  <p:m xmlns:p=\"urn:a&amp;b&lt;&quot;c\" />\r\n"
                                + "  <n xmlns=\"urn:d&amp;&quot;\" />\r\n  " + ENABLE_PI + "\r\n  &lt;b&gt;\r\n  <k v=\"&lt;\" />\r\n</r>"),
                row("A43 1", () -> r(new XmlElement("k").addContent(disable()).addContent(t("<k>")), t("<a>")).toXml(RAW),
                        "<r><k>" + DISABLE_PI + "&lt;k&gt;</k>&lt;a&gt;</r>"),
                row("A43 2", () -> r(disable(), new XmlElement("k").addContent(enable()).addContent(t("<k>")), t("<a>")).toXml(RAW),
                        "<r>" + DISABLE_PI + "<k>" + ENABLE_PI + "&lt;k&gt;</k>&lt;a&gt;</r>"),
                row("A43 3", () -> r(disable(), new XmlElement("k").addContent(t("<k>")), t("<a>")).toXml(RAW),
                        "<r>" + DISABLE_PI + "<k>&lt;k&gt;</k>&lt;a&gt;</r>"),
                row("A44 raw", () -> parse(A44).toXml(RAW), DECLARATION + DISABLE_PI + "<z a=\"&lt;\">&lt;z&gt;</z>\r\n"),
                row("A44 pretty", () -> parse(A44).toXml(PRETTY), DECLARATION + DISABLE_PI + "\r\n<z a=\"&lt;\">&lt;z&gt;</z>\r\n"),
                row("A44 root", () -> root(A44).toXml(RAW), "<z a=\"&lt;\">&lt;z&gt;</z>"),
                row("A44 after raw", () -> parse(A44_AFTER).toXml(RAW), DECLARATION + "<z />" + DISABLE_PI + "<!--m-->\r\n"),
                row("A44 after pretty", () -> parse(A44_AFTER).toXml(PRETTY),
                        DECLARATION + "<z />\r\n" + DISABLE_PI + "\r\n<!--m-->\r\n"),
                row("A45 1 raw", () -> r(disable()).toXml(RAW), "<r>" + DISABLE_PI + "</r>"),
                row("A45 1 raw + expand", () -> r(disable()).toXml(RAW_EXPAND), "<r>" + DISABLE_PI + "</r>"),
                row("A45 1 pretty", () -> r(disable()).toXml(PRETTY), "<r>\r\n  " + DISABLE_PI + "\r\n</r>"),
                row("A45 1 pretty + expand", () -> r(disable()).toXml(PRETTY_EXPAND), "<r>\r\n  " + DISABLE_PI + "\r\n</r>"),
                row("A45 2 raw", () -> r(disable(), enable()).toXml(RAW), "<r>" + DISABLE_PI + ENABLE_PI + "</r>"),
                row("A45 2 raw + expand", () -> r(disable(), enable()).toXml(RAW_EXPAND), "<r>" + DISABLE_PI + ENABLE_PI + "</r>"),
                row("A45 2 pretty", () -> r(disable(), enable()).toXml(PRETTY),
                        "<r>\r\n  " + DISABLE_PI + "\r\n  " + ENABLE_PI + "\r\n</r>"),
                row("A45 2 pretty + expand", () -> r(disable(), enable()).toXml(PRETTY_EXPAND),
                        "<r>\r\n  " + DISABLE_PI + "\r\n  " + ENABLE_PI + "\r\n</r>"),
                row("A46 1", () -> r(disable(), t("<a>")).toXml(PRETTY), "<r>\r\n  " + DISABLE_PI + "\r\n  &lt;a&gt;\r\n</r>"),
                row("A46 2", () -> r(enable(), t("<a>")).toXml(PRETTY), "<r>\r\n  " + ENABLE_PI + "\r\n  &lt;a&gt;\r\n</r>"),
                row("A46 3", () -> r(disable(), disable(), t("<a>")).toXml(PRETTY),
                        "<r>\r\n  " + DISABLE_PI + "\r\n  " + DISABLE_PI + "\r\n  &lt;a&gt;\r\n</r>"),
                row("A46 4", () -> r(disable(), enable(), t("<a>")).toXml(PRETTY),
                        "<r>\r\n  " + DISABLE_PI + "\r\n  " + ENABLE_PI + "\r\n  &lt;a&gt;\r\n</r>"),
                row("A46 5", () -> r(disable(), t("<a>"), enable(), t("<b>")).toXml(PRETTY),
                        "<r>\r\n  " + DISABLE_PI + "\r\n  &lt;a&gt;\r\n  " + ENABLE_PI + "\r\n  &lt;b&gt;\r\n</r>"),
                row("A46 6", () -> r(t("a"), disable()).toXml(PRETTY), "<r>\r\n  a\r\n  " + DISABLE_PI + "\r\n</r>"),
                row("A46 7", () -> r(disable(), t(" "), new XmlElement("k")).toXml(PRETTY),
                        "<r>\r\n  " + DISABLE_PI + "\r\n  <k />\r\n</r>"),
                row("A46 8", () -> r(disable(), new XmlComment("m"), t("<a>")).toXml(PRETTY),
                        "<r>\r\n  " + DISABLE_PI + "\r\n  <!--m-->\r\n  &lt;a&gt;\r\n</r>"),
                row("A46 9", () -> r(disable(), new XmlCdata("c"), t("<a>")).toXml(PRETTY),
                        "<r>\r\n  " + DISABLE_PI + "\r\n  <![CDATA[c]]>&lt;a&gt;\r\n</r>"),
                row("A46 10", () -> r(disable(), t("  a\nb\r\nc\rd  ")).toXml(PRETTY),
                        "<r>\r\n  " + DISABLE_PI + "\r\n  a\r\nb&#xD;\r\nc&#xD;d\r\n</r>"),
                row("A47 1", () -> r(disable(), new XmlElement("k").addContent(t("<k>")), t("<a>")).toXml(PRETTY),
                        "<r>\r\n  " + DISABLE_PI + "\r\n  <k>&lt;k&gt;</k>\r\n  &lt;a&gt;\r\n</r>"),
                row("A47 2", () -> r(new XmlElement("k").addContent(disable()).addContent(t("<k>")), t("<a>")).toXml(PRETTY),
                        "<r>\r\n  <k>\r\n    " + DISABLE_PI + "\r\n    &lt;k&gt;\r\n  </k>\r\n  &lt;a&gt;\r\n</r>"),
                row("A47 3", () -> r(disable(), new XmlElement("k").addContent(disable()).addContent(t("<k>"))).toXml(PRETTY),
                        "<r>\r\n  " + DISABLE_PI + "\r\n  <k>\r\n    " + DISABLE_PI + "\r\n    &lt;k&gt;\r\n  </k>\r\n</r>"),
                row("A47 4", () -> r(disable(), new XmlElement("k").addContent(enable()).addContent(t("<k>")), t("<a>")).toXml(PRETTY),
                        "<r>\r\n  " + DISABLE_PI + "\r\n  <k>\r\n    " + ENABLE_PI + "\r\n    &lt;k&gt;\r\n  </k>\r\n  &lt;a&gt;\r\n</r>"),
                row("A48", () -> root(A48).toXml(PRETTY),
                        "<r xml:space=\"preserve\">" + DISABLE_PI + " &lt;a&gt; <k> &lt;b&gt; </k>" + ENABLE_PI + " &lt;c&gt; </r>"),
                row("A49 raw", () -> root(A49).toXml(RAW),
                        "<r>" + DISABLE_PI + "&lt;p&gt;<?" + ENABLE + " x?>&lt;q&gt;</r>"),
                row("A49 pretty", () -> root(A49).toXml(PRETTY),
                        "<r>\r\n  " + DISABLE_PI + "\r\n  &lt;p&gt;\r\n  <?" + ENABLE + " x?>\r\n  &lt;q&gt;\r\n</r>"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("rows")
    @DisplayName("should write each Appendix A row as the old writer did")
    void shouldWriteRow_asAppendixAStates(Output output, String expected) throws Exception {
        assertThat(output.write()).isEqualTo(expected);
    }

    @Test
    @DisplayName("A31: the edited report keeps its content size and text")
    void shouldKeepContentSizeAndText_afterIndexedEdits() throws Exception {
        XmlElement report = a31();

        assertThat(report.getContentSize()).isEqualTo(5);
        assertThat(report.getText()).isEqualTo("xyt2");
    }

    @Test
    @DisplayName("A37: setText(null) leaves no content, a null text or CDATA node is one node")
    void shouldCountContent_forNullTextCases() {
        assertThat(a37(x -> x.setText(null)).getContentSize()).isZero();
        assertThat(a37(x -> x.setText("a").setText(null)).getContentSize()).isZero();
        assertThat(a37(x -> x.addContent(new XmlText(null))).getContentSize()).isEqualTo(1);
        assertThat(a37(x -> x.addContent(new XmlCdata(null))).getContentSize()).isEqualTo(1);
    }

    @Test
    @DisplayName("A40: two prefixes for one URI are both declared")
    void shouldDeclareBothPrefixes_forOneUri() {
        XmlElement s = new XmlElement("s");

        assertThat(s.addNamespaceDeclaration(XmlNamespace.of("p", "u"))).isTrue();
        assertThat(s.addNamespaceDeclaration(XmlNamespace.of("q", "u"))).isTrue();
    }

    @Test
    @DisplayName("B27: the allowed collisions are written as the old writer did")
    void shouldWriteAllowedBindings_asAppendixB27States() {
        XmlElement child = new XmlElement("c", XmlNamespace.of("p", "u1"));
        XmlElement parent = new XmlElement("e").addContent(child).setNamespace(XmlNamespace.of("p", "u2"));

        assertThat(new XmlElement("e").setAttribute("x", "1").setNamespace(XmlNamespace.of("u1")).toXml(RAW))
                .isEqualTo("<e xmlns=\"u1\" x=\"1\" />");
        assertThat(parent.toXml(RAW)).isEqualTo("<p:e xmlns:p=\"u2\"><p:c xmlns:p=\"u1\" /></p:e>");
        assertThat(new XmlElement("e", XmlNamespace.of("p", "u1")).addContent(new XmlElement("c", XmlNamespace.of("p", "u2")))
                .toXml(RAW)).isEqualTo("<p:e xmlns:p=\"u1\"><p:c xmlns:p=\"u2\" /></p:e>");
        assertThat(new XmlElement("e").setAttribute(new XmlAttribute("x", "1", XmlNamespace.of("p", "u1"))).setAttribute("x", "2")
                .toXml(RAW)).isEqualTo("<e xmlns:p=\"u1\" p:x=\"1\" x=\"2\" />");
    }

    @Test
    @DisplayName("a document with no content is the declaration alone")
    void shouldWriteDeclarationOnly_forEmptyDocument() {
        assertThat(new XmlDocument().toXml(RAW)).isEqualTo(DECLARATION);
        assertThat(new XmlDocument().toXml(PRETTY)).isEqualTo(DECLARATION);
        assertThat(new XmlDocument().addContent(new XmlComment("c")).toXml(RAW)).isEqualTo(DECLARATION + "<!--c-->\r\n");
    }

    @Test
    @DisplayName("B23a: white space outside the root is written verbatim in raw output and left out of pretty output")
    void shouldWriteTopLevelWhiteSpace_verbatimInRawOnly() {
        XmlDocument after = new XmlDocument(new XmlElement("r")).addContent(new XmlText(" "));
        XmlDocument before = new XmlDocument().addContent(new XmlText(" \r")).addContent(new XmlElement("r"));
        XmlDocument mixed = new XmlDocument().addContent(new XmlComment("c")).addContent(new XmlText("\n "))
                .addContent(new XmlProcessingInstruction("p", "d")).addContent(new XmlText("\t"));
        XmlDocument around = new XmlDocument().addContent(new XmlText("\r\n")).addContent(new XmlElement("r"))
                .addContent(new XmlText(" ")).addContent(new XmlComment("c"));

        assertThat(after.toXml(RAW)).isEqualTo(DECLARATION + "<r /> \r\n");
        assertThat(after.toXml(PRETTY)).isEqualTo(DECLARATION + "<r />\r\n");
        assertThat(before.toXml(RAW)).isEqualTo(DECLARATION + " \r<r />\r\n");
        assertThat(before.toXml(RAW_EXPAND)).isEqualTo(DECLARATION + " \r<r></r>\r\n");
        assertThat(before.toXml(RAW_LITERAL)).isEqualTo(DECLARATION + " \r<r />\r\n");
        assertThat(before.toXml(PRETTY)).isEqualTo(DECLARATION + "<r />\r\n");
        assertThat(mixed.toXml(RAW)).isEqualTo(DECLARATION + "<!--c-->\n <?p d?>\t\r\n");
        assertThat(mixed.toXml(PRETTY)).isEqualTo(DECLARATION + "<!--c-->\r\n<?p d?>\r\n");
        assertThat(around.toXml(RAW)).isEqualTo(DECLARATION + "\r\n<r /> <!--c-->\r\n");
        assertThat(around.toXml(PRETTY)).isEqualTo(DECLARATION + "<r />\r\n<!--c-->\r\n");
        // the closing line break follows any content in raw output, even text that writes nothing
        assertThat(new XmlDocument().addContent(new XmlText("")).toXml(RAW)).isEqualTo(DECLARATION + "\r\n");
        assertThat(new XmlDocument().addContent(new XmlText("")).toXml(PRETTY)).isEqualTo(DECLARATION);
        assertThat(new XmlDocument().addContent(new XmlText(" ")).toXml(RAW)).isEqualTo(DECLARATION + " \r\n");
        assertThat(new XmlDocument().addContent(new XmlText(" ")).toXml(PRETTY)).isEqualTo(DECLARATION);
    }

    @Test
    @DisplayName("A49: the parser keeps the TrAX escaping switches as ordinary processing instructions")
    void shouldKeepEscapingSwitches_asProcessingInstructions() throws Exception {
        assertThat(root(A49).getContent()).containsExactly(new XmlProcessingInstruction(DISABLE, ""), new XmlText("<p>"),
                new XmlProcessingInstruction(ENABLE, "x"), new XmlText("<q>"));
    }

    @Test
    @DisplayName("a processing instruction's data is written after one space, verbatim")
    void shouldWriteInstructionDataVerbatim_afterOneSpace() {
        assertThat(new XmlElement("r").addContent(new XmlProcessingInstruction("p", " d")).toXml(RAW))
                .isEqualTo("<r><?p  d?></r>");
        assertThat(new XmlElement("r").addContent(new XmlProcessingInstruction("p", "")).toXml(RAW)).isEqualTo("<r><?p?></r>");
    }

    @Test
    @DisplayName("the formats carry the options their names say")
    void shouldCarryOptions_forEachFormat() {
        assertThat(XmlFormat.raw()).isEqualTo(new XmlFormat(false, false, false));
        assertThat(XmlFormat.pretty()).isEqualTo(new XmlFormat(true, false, false));
        assertThat(XmlFormat.pretty().withExpandedEmptyElements().withLiteralSupplementaryCharacters())
                .isEqualTo(new XmlFormat(true, true, true));
    }

    @Test
    @DisplayName("whitespace trimming strips spaces, tabs, CR and LF from both ends")
    void shouldTrimXmlWhitespace_atBothEnds() {
        assertThat(new XmlElement("r").setText(" \t\r\nvalue\r\n\t ").toXml(PRETTY)).isEqualTo("<r>value</r>");
        assertThat(XmlTreeWriter.trimLeading("")).isEmpty();
        assertThat(XmlTreeWriter.trimLeading(" \t\r\n")).isEmpty();
        assertThat(XmlTreeWriter.trimTrailing("")).isEmpty();
        assertThat(XmlTreeWriter.trimTrailing(" \t\r\n")).isEmpty();
    }

    private static Arguments row(String name, Output output, String expected) {
        return Arguments.of(named(name, output), expected);
    }

    private static XmlDocument parse(String xml) throws Exception {
        return new XmlTreeParser().parse(new StringReader(xml));
    }

    private static XmlElement root(String xml) throws Exception {
        return parse(xml).getRootElement();
    }

    private static String soapEnvelope(String username, String password, String requestor) {
        XmlNamespace soap = XmlNamespace.of("soap", "http://schemas.xmlsoap.org/soap/envelope/");
        XmlElement session = new XmlElement("getSession", "ns1", "urn:OMDAutomatedAuthentication")
                .addContent(new XmlElement("username").setText(username))
                .addContent(new XmlElement("password").setText(password))
                .addContent(new XmlElement("incomingRequestor").setText(requestor));
        XmlElement root = new XmlElement("Envelope", soap).addContent(new XmlElement("Body", soap).addContent(session));
        return new XmlDocument(root).toXml(RAW);
    }

    private static XmlElement a16() {
        return new XmlElement("x").addContent(new XmlElement("y")).addContent(new XmlElement("z").setText(""));
    }

    private static XmlElement a17() {
        XmlElement e = new XmlElement("e", XmlNamespace.of("b", "urn:b"));
        e.addNamespaceDeclaration(XmlNamespace.of("a", "urn:a"));
        e.setAttribute(new XmlAttribute("p", "1", XmlNamespace.of("c", "urn:c")));
        e.setAttribute("q", "2");
        e.addNamespaceDeclaration(XmlNamespace.of("z", "urn:z"));
        e.addNamespaceDeclaration(XmlNamespace.of("y", "urn:y"));
        return e;
    }

    private static XmlElement a28() {
        XmlElement o = new XmlElement("o").setAttribute("a", "1").setAttribute("b", "2").setAttribute("a", "3");
        o.removeAttribute("a");
        return o.setAttribute("a", "4");
    }

    /** The wrapper {@code ReportManager.parseTemplateXml} builds for a report (Appendix B21). */
    private static String reportWrapper(String xml) throws Exception {
        XmlElement top = root(xml);
        XmlElement report = top.getName().equals("report") ? top : top.getChildren().get(0);
        XmlElement wrapper = new XmlElement("report", report.getNamespace());
        for (XmlNamespace namespace : report.getNamespacesInScope()) {
            wrapper.addNamespaceDeclaration(namespace);
        }
        return wrapper.toXml(RAW_EXPAND);
    }

    private static XmlElement a31() throws Exception {
        XmlElement report = root("<report>t1<a/>t2</report>");
        report.removeContent(0);
        report.addContent(0, List.of(new XmlText("x"), new XmlElement("param"), new XmlText("y")));
        return report;
    }

    private static XmlElement i(XmlContent... content) {
        XmlElement i = new XmlElement("i");
        for (XmlContent node : content) {
            i.addContent(node);
        }
        return i;
    }

    private static XmlElement r(XmlContent... content) {
        XmlElement r = new XmlElement("r");
        for (XmlContent node : content) {
            r.addContent(node);
        }
        return r;
    }

    private static XmlText t(String text) {
        return new XmlText(text);
    }

    private static XmlProcessingInstruction disable() {
        return new XmlProcessingInstruction(DISABLE, "");
    }

    private static XmlProcessingInstruction enable() {
        return new XmlProcessingInstruction(ENABLE, "");
    }

    /** A42: values written while escaping is off, then on again; the start tag of {@code r} precedes the switch. */
    private static XmlElement a42() {
        return new XmlElement("r").setAttribute("v", "<")
                .addContent(disable())
                .addContent(t(A42_TEXT))
                .addContent(new XmlElement("k").setAttribute("v", A42_TEXT))
                .addContent(new XmlElement("m", XmlNamespace.of("p", "urn:a&b<\"c")))
                .addContent(new XmlElement("n", XmlNamespace.of("urn:d&\"")))
                .addContent(enable())
                .addContent(t("<b>"))
                .addContent(new XmlElement("k").setAttribute("v", "<"));
    }

    private static XmlElement a37(Consumer<XmlElement> edit) {
        XmlElement x = new XmlElement("x");
        edit.accept(x);
        return x;
    }

    private static XmlElement a40s() {
        XmlElement s = new XmlElement("s");
        s.addNamespaceDeclaration(XmlNamespace.of("p", "u"));
        s.addNamespaceDeclaration(XmlNamespace.of("q", "u"));
        return s;
    }

    private static XmlElement a40q() {
        XmlElement q = new XmlElement("q");
        q.addNamespaceDeclaration(XmlNamespace.of("p", "u1"));
        q.setAttribute(new XmlAttribute("x", "1", XmlNamespace.of("p", "u1")));
        return q.setAttribute(new XmlAttribute("x", "2", XmlNamespace.of("q", "u1")));
    }
}
