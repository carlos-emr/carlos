/*
 * Copyright (c) 2026 CARLOS EMR Project. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form;

import java.util.Properties;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for {@link FormPropertyEncoder}.
 *
 * @since 2026-12-06
 */
@Tag("unit")
@Tag("form")
@DisplayName("FormPropertyEncoder context-aware encoding")
class FormPropertyEncoderUnitTest {

    @Test
    @DisplayName("should encode HTML content while preserving ordinary punctuation")
    void shouldEncodeHtmlContent_whenMarkupPresent() {
        Properties props = new Properties();
        props.setProperty("comments", "O'Brien & Co <script>alert(1)</script> > 5");

        assertThat(FormPropertyEncoder.propHtml(props, "comments"))
                .isEqualTo("O'Brien &amp; Co &lt;script&gt;alert(1)&lt;/script&gt; &gt; 5");
        assertThat(FormPropertyEncoder.propHtml(props, "missing", "<b>fallback</b>"))
                .isEqualTo("&lt;b&gt;fallback&lt;/b&gt;");
    }

    @Test
    @DisplayName("should encode HTML attribute quotes and tags")
    void shouldEncodeHtmlAttribute_whenQuotesPresent() {
        Properties props = new Properties();
        props.setProperty("patientName", "\" onfocus=\"alert(1)\" data-x='1'");

        String encoded = FormPropertyEncoder.propAttr(props, "patientName");
        assertThat(encoded).doesNotContain("\"");
        assertThat(encoded).contains("&#34;");
        assertThat(FormPropertyEncoder.propAttr(props, "missing", "Dr. \"A\"")).contains("&#34;");
    }

    @Test
    @DisplayName("should encode JavaScript block and attribute strings safely")
    void shouldEncodeJavaScriptStrings_whenBreakoutAttempted() {
        Properties props = new Properties();
        props.setProperty("dateOfBirth", "2000/01/01\";alert(1);//</script>");

        String jsBlock = FormPropertyEncoder.propJs(props, "dateOfBirth");
        assertThat(jsBlock).contains("\\\";");
        assertThat(jsBlock).doesNotContain("</script>");

        String jsAttr = FormPropertyEncoder.propJsAttr(props, "dateOfBirth");
        assertThat(jsAttr).doesNotContain("\"");
        assertThat(jsAttr).doesNotContain("'");
        assertThat(FormPropertyEncoder.propJsAttr(props, "missing", "a'b\"c"))
                .doesNotContain("\"").doesNotContain("'");
    }

    @Test
    @DisplayName("should coalesce null properties, null keys, and null defaults to empty string")
    void shouldReturnEmptyString_whenInputsAreNullOrMissing() {
        Properties props = new Properties();

        assertThat(FormPropertyEncoder.propHtml(null, "k")).isEmpty();
        assertThat(FormPropertyEncoder.propHtml(props, null)).isEmpty();
        assertThat(FormPropertyEncoder.propHtml(props, "missing", null)).isEmpty();
        assertThat(FormPropertyEncoder.propAttr(null, "k", null)).isEmpty();
        assertThat(FormPropertyEncoder.propJs(null, "k", null)).isEmpty();
        assertThat(FormPropertyEncoder.propJsAttr(null, "k", null)).isEmpty();
    }

    @Test
    @DisplayName("should emit only literal checked for valid checkbox states")
    void shouldReturnCheckedOnly_forAllowedCheckboxValues() {
        Properties props = new Properties();
        props.setProperty("a", "checked");
        props.setProperty("b", "CHECKED");
        props.setProperty("c", "checked=\"checked\"");
        props.setProperty("d", "checked='checked'");
        props.setProperty("e", "true");
        props.setProperty("f", "1");
        props.setProperty("xss", "checked onmouseover=alert(1)");

        assertThat(FormPropertyEncoder.propChecked(props, "a")).isEqualTo("checked");
        assertThat(FormPropertyEncoder.propChecked(props, "b")).isEqualTo("checked");
        assertThat(FormPropertyEncoder.propChecked(props, "c")).isEqualTo("checked");
        assertThat(FormPropertyEncoder.propChecked(props, "d")).isEqualTo("checked");
        assertThat(FormPropertyEncoder.propChecked(props, "e")).isEqualTo("checked");
        assertThat(FormPropertyEncoder.propChecked(props, "f")).isEqualTo("checked");
        assertThat(FormPropertyEncoder.propChecked(props, "xss")).isEmpty();
        assertThat(FormPropertyEncoder.propChecked(null, "a")).isEmpty();
    }

    @Test
    @DisplayName("should read the on/off values FrmRecordHelp loads for boolean columns")
    void shouldReturnChecked_forStoredBooleanColumnOn() {
        Properties props = new Properties();
        props.setProperty("ticked", "on");
        props.setProperty("tickedUpper", "ON");
        props.setProperty("unticked", "off");

        assertThat(FormPropertyEncoder.propChecked(props, "ticked")).isEqualTo("checked");
        assertThat(FormPropertyEncoder.propChecked(props, "tickedUpper")).isEqualTo("checked");
        assertThat(FormPropertyEncoder.propChecked(props, "unticked")).isEmpty();
    }
}
