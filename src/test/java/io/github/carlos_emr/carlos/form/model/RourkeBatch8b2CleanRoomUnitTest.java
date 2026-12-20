/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.form.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.form.pageUtil.tagLib.FormRourkeDiscussionRadioSelect;
import io.github.carlos_emr.carlos.utility.SafeEncode;
import jakarta.servlet.jsp.JspWriter;
import jakarta.servlet.jsp.PageContext;
import jakarta.servlet.jsp.tagext.TagSupport;
import java.io.IOException;
import java.io.StringWriter;
import java.util.Properties;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Clean-room unit tests for {@link FormRourkeDiscussionRadioSelect} verifying single-encoded
 * {@code SafeEncode.forJavaScriptAttribute} on {@code onclick}, XSS-safe checked-state rendering,
 * tri-state optional columns, and pool-safe attribute reset across invocations.
 *
 * @since 2026-12-19
 */
@Tag("unit")
@Tag("cleanroom")
@DisplayName("Batch 8b2 FormRourkeDiscussionRadioSelect clean-room tests")
class RourkeBatch8b2CleanRoomUnitTest {

    @Test
    void shouldSingleEncodeOnclickWithForJavaScriptAttribute_withoutHtmlDoubleEncoding() {
        String sectionWithQuotes = "p1_baby's\"feed\\item";
        Properties props = new Properties();
        props.setProperty(sectionWithQuotes + "Ok", "checked\" onclick=\"evil()");
        props.setProperty(sectionWithQuotes + "No", "ON");

        String html = renderTag(new FormRourkeDiscussionRadioSelect(), sectionWithQuotes, props, Boolean.TRUE, Boolean.TRUE);

        String expectedJsArg = SafeEncode.forJavaScriptAttribute(sectionWithQuotes);
        String expectedHtmlAttr = SafeEncode.forHtmlAttribute(sectionWithQuotes);

        assertThat(html)
                .contains("id=\"" + expectedHtmlAttr + "Ok\"")
                .contains("name=\"" + expectedHtmlAttr + "Ok\"")
                .contains("onclick=\"onCheck(this,'" + expectedJsArg + "')\"")
                .contains("checked=\"checked\"")
                .doesNotContain("evil()")
                .doesNotContain("&amp;#x27;")
                .doesNotContain("&amp;#x22;")
                .doesNotContain("&#x27;")
                .doesNotContain("&#39;s\\x22");

        // Angle brackets are hex-escaped in JS string context without HTML double-encoding
        String tagSection = "p1_feed\"'><script>alert(1)</script>";
        String tagHtml = renderTag(new FormRourkeDiscussionRadioSelect(), tagSection, new Properties(), Boolean.FALSE, Boolean.FALSE);
        assertThat(tagHtml)
                .doesNotContain("<script>")
                .contains("\\x3cscript\\x3e")
                .doesNotContain("&amp;");
    }

    @Test
    void shouldResetOptionalBooleanAttributesAcrossPooledTagReuse() {
        FormRourkeDiscussionRadioSelect pooledTag = new FormRourkeDiscussionRadioSelect();
        Properties props = new Properties();

        // First invocation explicitly sets both optional flags to FALSE (cells omitted)
        String firstHtml = renderTag(pooledTag, "p1_first", props, Boolean.FALSE, Boolean.FALSE);
        assertThat(firstHtml).doesNotContain("p1_firstNo").doesNotContain("p1_firstNotDiscussed").doesNotContain("&nbsp;");

        // Second invocation omits optional setters (simulating JSP tag pooling) -> must behave as null spacers
        StringWriter buf = new StringWriter();
        PageContext pageContext = mock(PageContext.class);
        when(pageContext.getOut()).thenReturn(new CapturingJspWriter(buf));
        pooledTag.setPageContext(pageContext);
        pooledTag.setSectionName("p1_second");
        pooledTag.setFormProperties(props);

        assertThat(pooledTag.doStartTag()).isEqualTo(TagSupport.SKIP_BODY);
        String secondHtml = buf.toString();
        assertThat(secondHtml)
                .contains("id=\"p1_secondOk\"")
                .contains("id=\"p1_secondOkConcerns\"")
                .contains("<td>&nbsp;</td>")
                .doesNotContain("p1_secondNo")
                .doesNotContain("p1_secondNotDiscussed");
    }

    private static String renderTag(
            FormRourkeDiscussionRadioSelect tag,
            String section,
            Properties props,
            Boolean showNo,
            Boolean showNotDiscussed) {
        StringWriter buf = new StringWriter();
        PageContext pageContext = mock(PageContext.class);
        when(pageContext.getOut()).thenReturn(new CapturingJspWriter(buf));
        tag.setPageContext(pageContext);
        tag.setSectionName(section);
        tag.setFormProperties(props);
        tag.setShowNoOption(showNo);
        tag.setShowNotDiscussedOption(showNotDiscussed);
        assertThat(tag.doStartTag()).isEqualTo(TagSupport.SKIP_BODY);
        return buf.toString();
    }

    private static final class CapturingJspWriter extends JspWriter {

        private final StringWriter writer;

        private CapturingJspWriter(StringWriter writer) {
            super(DEFAULT_BUFFER, true);
            this.writer = writer;
        }

        @Override
        public void newLine() {
            writer.write('\n');
        }

        @Override
        public void print(boolean b) {
            writer.write(String.valueOf(b));
        }

        @Override
        public void print(char c) {
            writer.write(c);
        }

        @Override
        public void print(int i) {
            writer.write(String.valueOf(i));
        }

        @Override
        public void print(long l) {
            writer.write(String.valueOf(l));
        }

        @Override
        public void print(float f) {
            writer.write(String.valueOf(f));
        }

        @Override
        public void print(double d) {
            writer.write(String.valueOf(d));
        }

        @Override
        public void print(char[] s) {
            writer.write(s, 0, s.length);
        }

        @Override
        public void print(String s) {
            writer.write(s == null ? "null" : s);
        }

        @Override
        public void print(Object obj) {
            writer.write(String.valueOf(obj));
        }

        @Override
        public void println() {
            newLine();
        }

        @Override
        public void println(boolean x) {
            print(x);
            newLine();
        }

        @Override
        public void println(char x) {
            print(x);
            newLine();
        }

        @Override
        public void println(int x) {
            print(x);
            newLine();
        }

        @Override
        public void println(long x) {
            print(x);
            newLine();
        }

        @Override
        public void println(float x) {
            print(x);
            newLine();
        }

        @Override
        public void println(double x) {
            print(x);
            newLine();
        }

        @Override
        public void println(char[] x) {
            print(x);
            newLine();
        }

        @Override
        public void println(String x) {
            print(x);
            newLine();
        }

        @Override
        public void println(Object x) {
            print(x);
            newLine();
        }

        @Override
        public void clear() {
            writer.getBuffer().setLength(0);
        }

        @Override
        public void clearBuffer() {
            writer.getBuffer().setLength(0);
        }

        @Override
        public void flush() {
            writer.flush();
        }

        @Override
        public void close() throws IOException {
            writer.close();
        }

        @Override
        public int getRemaining() {
            return DEFAULT_BUFFER;
        }

        @Override
        public void write(char[] cbuf, int off, int len) {
            writer.write(cbuf, off, len);
        }
    }
}
