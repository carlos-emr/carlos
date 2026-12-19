/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.form.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.io.StringWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Properties;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import jakarta.servlet.jsp.JspWriter;
import jakarta.servlet.jsp.PageContext;
import jakarta.servlet.jsp.tagext.TagSupport;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import io.github.carlos_emr.carlos.form.pageUtil.tagLib.FormRourkeDiscussionRadioSelect;

/**
 * Clean-room unit tests for Batch 8b2 Cluster 2 (Rourke Baby Record 2017/2020):
 * {@link FormRourkeDiscussionRadioSelect}, {@link FormValuePK},
 * {@link FormRourke2017Constants}, and {@link FormRourke2020Constants}.
 *
 * @since 2026-12-19
 */
@Tag("unit")
@Tag("cleanroom")
@DisplayName("Batch 8b2 Rourke Tag, FormValuePK, and Boolean Field Constants Clean-Room Tests")
class RourkeBatch8b2CleanRoomUnitTest {

    private static final List<String> SUFFIXES_LONGEST_FIRST =
            List.of("OkConcerns", "NotDiscussed", "Ok", "No");
    private static final Pattern JSP_SCRIPTLET = Pattern.compile("<%.*?%>", Pattern.DOTALL);
    private static final Pattern ROURKE_TAG = Pattern.compile("<rourke:discussionRadioSelect\\b([^>]*)>", Pattern.DOTALL);
    private static final Pattern SECTION_ATTR = Pattern.compile("sectionName\\s*=\\s*[\"']([^\"']+)[\"']");
    private static final Pattern INPUT_TAG = Pattern.compile("<input\\b([^>]*)>", Pattern.DOTALL | Pattern.CASE_INSENSITIVE);
    private static final Pattern CHECK_OR_RADIO = Pattern.compile("type\\s*=\\s*[\"']?(checkbox|radio)[\"']?", Pattern.CASE_INSENSITIVE);
    private static final Pattern NAME_ATTR = Pattern.compile("\\bname\\s*=\\s*[\"']([^\"']+)[\"']", Pattern.CASE_INSENSITIVE);

    @Test
    void shouldResetOptionalAttributesAcrossTagReuseAndEvaluateCheckedStatesSafely() {
        FormRourkeDiscussionRadioSelect tag = new FormRourkeDiscussionRadioSelect();
        PageContext pageContext = mock(PageContext.class);

        StringWriter firstBuf = new StringWriter();
        when(pageContext.getOut()).thenReturn(new CapturingJspWriter(firstBuf));
        Properties props = new Properties();
        props.setProperty("p1_feedOk", "on");
        props.setProperty("p1_feedOkConcerns", "1");
        props.setProperty("p1_feedNo", "false");
        props.setProperty("p1_feedNotDiscussed", "checked='checked' onclick='evil()'");

        tag.setPageContext(pageContext);
        tag.setSectionName("p1_feed");
        tag.setFormProperties(props);
        tag.setShowNoOption(Boolean.TRUE);
        tag.setShowNotDiscussedOption(Boolean.TRUE);
        assertThat(tag.doStartTag()).isEqualTo(TagSupport.SKIP_BODY);
        assertThat(tag.doEndTag()).isEqualTo(TagSupport.EVAL_PAGE);

        String firstHtml = firstBuf.toString();
        assertThat(firstHtml)
                .contains("id=\"p1_feedOk\" name=\"p1_feedOk\" onclick=\"onCheck(this,'p1_feed')\" checked=\"checked\"")
                .contains("id=\"p1_feedOkConcerns\" name=\"p1_feedOkConcerns\" onclick=\"onCheck(this,'p1_feed')\" checked=\"checked\"")
                .contains("id=\"p1_feedNo\" name=\"p1_feedNo\" onclick=\"onCheck(this,'p1_feed')\">")
                .contains("id=\"p1_feedNotDiscussed\" name=\"p1_feedNotDiscussed\" onclick=\"onCheck(this,'p1_feed')\" checked=\"checked\"")
                .doesNotContain("evil()");

        // Reusing tag without setting optional attributes must default back to null -> spacer cells
        StringWriter secondBuf = new StringWriter();
        when(pageContext.getOut()).thenReturn(new CapturingJspWriter(secondBuf));
        tag.setSectionName("p1_reused");
        tag.setFormProperties(new Properties());
        assertThat(tag.doStartTag()).isEqualTo(TagSupport.SKIP_BODY);
        assertThat(secondBuf.toString())
                .contains("id=\"p1_reusedOk\"", "id=\"p1_reusedOkConcerns\"", "<td>&nbsp;</td>")
                .doesNotContain("id=\"p1_reusedNo\"", "id=\"p1_reusedNotDiscussed\"");
    }

    @Test
    void shouldHandleAllAccessorsAndNullSafeEquality_inFormValuePK() {
        FormValuePK pk = new FormValuePK();
        pk.setFormName("formRourke2020");
        pk.setFormId(99);
        pk.setFieldName("p1_carSeatOk");

        FormValuePK same = new FormValuePK("formRourke2020", 99, "p1_carSeatOk");
        FormValuePK empty1 = new FormValuePK();
        FormValuePK empty2 = new FormValuePK();

        assertThat(pk.getFormName()).isEqualTo("formRourke2020");
        assertThat(pk.getFormId()).isEqualTo(99);
        assertThat(pk.getFieldName()).isEqualTo("p1_carSeatOk");
        assertThat(pk).isEqualTo(same).hasSameHashCodeAs(same);
        assertThat(empty1).isEqualTo(empty2).hasSameHashCodeAs(empty2);
    }

    @Test
    void shouldCoverAllTemplateBooleanStemsSortedAlphabetically_inRourke2017And2020Constants() throws IOException {
        assertSortedAndUnique(FormRourke2017Constants.BOOLEAN_FIELD_NAMES);
        assertSortedAndUnique(FormRourke2020Constants.BOOLEAN_FIELD_NAMES);
        assertThat(FormRourke2017Constants.BOOLEAN_FIELD_SUFFIXES)
                .containsExactly("", "Ok", "OkConcerns", "No", "NotDiscussed");
        assertThat(FormRourke2020Constants.BOOLEAN_FIELD_SUFFIXES)
                .containsExactly("", "Ok", "OkConcerns", "No", "NotDiscussed");

        Set<String> expected2017 = extractJspStems("formrourke2017p", 1, 4);
        assertThat(Set.of(FormRourke2017Constants.BOOLEAN_FIELD_NAMES)).containsAll(expected2017);

        Set<String> expected2020 = extractJspStems("formRourke2020p", 1, 4);
        assertThat(Set.of(FormRourke2020Constants.BOOLEAN_FIELD_NAMES)).containsAll(expected2020);
    }

    private static void assertSortedAndUnique(String[] names) {
        assertThat(names).isNotEmpty();
        List<String> actual = Arrays.asList(names);
        List<String> sortedUnique = new TreeSet<>(actual).stream().toList();
        assertThat(actual).isEqualTo(sortedUnique);
    }

    private static Set<String> extractJspStems(String prefix, int start, int end) throws IOException {
        Set<String> stems = new TreeSet<>();
        for (int page = start; page <= end; page++) {
            Path path = Path.of("src/main/webapp/WEB-INF/jsp/form/" + prefix + page + ".jsp");
            String cleaned = JSP_SCRIPTLET.matcher(Files.readString(path)).replaceAll("JSP_EXPR");
            Matcher tagMatcher = ROURKE_TAG.matcher(cleaned);
            while (tagMatcher.find()) {
                Matcher sec = SECTION_ATTR.matcher(tagMatcher.group(1));
                if (sec.find()) {
                    stems.add(stripSuffix(sec.group(1)));
                }
            }
            Matcher inputMatcher = INPUT_TAG.matcher(cleaned);
            while (inputMatcher.find()) {
                String attrs = inputMatcher.group(1);
                if (CHECK_OR_RADIO.matcher(attrs).find()) {
                    Matcher name = NAME_ATTR.matcher(attrs);
                    if (name.find()) {
                        stems.add(stripSuffix(name.group(1)));
                    }
                }
            }
        }
        return stems;
    }

    private static String stripSuffix(String name) {
        for (String suffix : SUFFIXES_LONGEST_FIRST) {
            if (name.endsWith(suffix) && name.length() > suffix.length()) {
                return name.substring(0, name.length() - suffix.length());
            }
        }
        return name;
    }

    private static final class CapturingJspWriter extends JspWriter {

        private final StringWriter writer;

        private CapturingJspWriter(StringWriter writer) {
            super(DEFAULT_BUFFER, true);
            this.writer = writer;
        }

        @Override public void newLine() { writer.write('\n'); }
        @Override public void print(boolean b) { writer.write(String.valueOf(b)); }
        @Override public void print(char c) { writer.write(c); }
        @Override public void print(int i) { writer.write(String.valueOf(i)); }
        @Override public void print(long l) { writer.write(String.valueOf(l)); }
        @Override public void print(float f) { writer.write(String.valueOf(f)); }
        @Override public void print(double d) { writer.write(String.valueOf(d)); }
        @Override public void print(char[] s) { writer.write(s, 0, s.length); }
        @Override public void print(String s) { writer.write(s == null ? "null" : s); }
        @Override public void print(Object obj) { writer.write(String.valueOf(obj)); }
        @Override public void println() { newLine(); }
        @Override public void println(boolean x) { print(x); newLine(); }
        @Override public void println(char x) { print(x); newLine(); }
        @Override public void println(int x) { print(x); newLine(); }
        @Override public void println(long x) { print(x); newLine(); }
        @Override public void println(float x) { print(x); newLine(); }
        @Override public void println(double x) { print(x); newLine(); }
        @Override public void println(char[] x) { print(x); newLine(); }
        @Override public void println(String x) { print(x); newLine(); }
        @Override public void println(Object x) { print(x); newLine(); }
        @Override public void clear() { writer.getBuffer().setLength(0); }
        @Override public void clearBuffer() { writer.getBuffer().setLength(0); }
        @Override public void flush() { writer.flush(); }
        @Override public void close() throws IOException { writer.close(); }
        @Override public int getRemaining() { return DEFAULT_BUFFER; }
        @Override public void write(char[] cbuf, int off, int len) { writer.write(cbuf, off, len); }
    }
}
