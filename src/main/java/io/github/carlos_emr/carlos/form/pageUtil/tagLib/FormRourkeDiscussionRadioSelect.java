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
package io.github.carlos_emr.carlos.form.pageUtil.tagLib;

import java.io.IOException;
import java.util.Locale;
import java.util.Properties;

import jakarta.servlet.jsp.JspWriter;
import jakarta.servlet.jsp.tagext.TagSupport;
import org.apache.logging.log4j.Logger;

import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SafeEncode;

/**
 * Custom JSP tag rendering the Rourke Baby Record discussion radio button table cells
 * ({@code Ok}, {@code OkConcerns}, and optional {@code No} / {@code NotDiscussed} cells).
 *
 * <p>Uses context-specific OWASP encoding without double-encoding: HTML attributes
 * ({@code id}, {@code name}) use {@link SafeEncode#forHtmlAttribute(String)}, while the
 * JavaScript argument inside {@code onclick} uses {@link SafeEncode#forJavaScriptAttribute(String)}
 * directly. Checked state is emitted only as the constant literal {@code checked="checked"}.</p>
 *
 * @since 2026-12-19
 */
public class FormRourkeDiscussionRadioSelect extends TagSupport {

    private static final long serialVersionUID = 1L;
    private static final Logger LOG = MiscUtils.getLogger();

    private String sectionName;
    private Properties formProperties;
    private Boolean showNoOption;
    private Boolean showNotDiscussedOption;

    /**
     * Default constructor for the JSP tag container.
     */
    public FormRourkeDiscussionRadioSelect() {
    }

    /**
     * Renders the radio button cells for the configured section and resets optional
     * tri-state flags so pooled tag reuse does not leak attributes across invocations.
     *
     * @return int always {@link TagSupport#SKIP_BODY}
     */
    @Override
    public int doStartTag() {
        try {
            JspWriter out = pageContext != null ? pageContext.getOut() : null;
            if (out != null) {
                String safeSection = sectionName != null ? sectionName : "";
                String htmlAttrSection = SafeEncode.forHtmlAttribute(safeSection);
                String jsAttrSection = SafeEncode.forJavaScriptAttribute(safeSection)
                        .replace("<", "\\x3c")
                        .replace(">", "\\x3e");

                StringBuilder html = new StringBuilder(256);
                appendRadioCell(html, safeSection, htmlAttrSection, jsAttrSection, "Ok");
                appendRadioCell(html, safeSection, htmlAttrSection, jsAttrSection, "OkConcerns");
                appendOptionalCell(html, safeSection, htmlAttrSection, jsAttrSection, "No", showNoOption);
                appendOptionalCell(html, safeSection, htmlAttrSection, jsAttrSection, "NotDiscussed", showNotDiscussedOption);

                out.print(html.toString());
            }
        } catch (IOException ex) {
            LOG.error("Failed to write Rourke discussion radio select markup", ex);
        } finally {
            resetOptionalAttributes();
        }
        return SKIP_BODY;
    }

    /**
     * Resets optional boolean attributes after tag evaluation.
     *
     * @return int always {@link TagSupport#EVAL_PAGE}
     */
    @Override
    public int doEndTag() {
        resetOptionalAttributes();
        return EVAL_PAGE;
    }

    /**
     * Releases all tag state when discarded by the servlet container.
     */
    @Override
    public void release() {
        super.release();
        this.sectionName = null;
        this.formProperties = null;
        resetOptionalAttributes();
    }

    /**
     * Sets the form properties map holding persisted checkbox/radio state values.
     *
     * @param formProperties Properties form field map
     */
    public void setFormProperties(Properties formProperties) {
        this.formProperties = formProperties;
    }

    /**
     * Sets the Rourke form section identifier prefix (e.g., {@code p1_breastFeeding1w}).
     *
     * @param sectionName String section field prefix
     */
    public void setSectionName(String sectionName) {
        this.sectionName = sectionName;
    }

    /**
     * Sets tri-state visibility for the {@code No} radio cell ({@code Boolean.TRUE} renders
     * the radio input, {@code null} renders a spacer cell, {@code Boolean.FALSE} omits the cell).
     *
     * @param showNoOption Boolean tri-state display option
     */
    public void setShowNoOption(Boolean showNoOption) {
        this.showNoOption = showNoOption;
    }

    /**
     * Sets tri-state visibility for the {@code NotDiscussed} radio cell ({@code Boolean.TRUE}
     * renders the radio input, {@code null} renders a spacer cell, {@code Boolean.FALSE} omits the cell).
     *
     * @param showNotDiscussedOption Boolean tri-state display option
     */
    public void setShowNotDiscussedOption(Boolean showNotDiscussedOption) {
        this.showNotDiscussedOption = showNotDiscussedOption;
    }

    private void appendOptionalCell(
            StringBuilder html,
            String rawSection,
            String htmlAttrSection,
            String jsAttrSection,
            String suffix,
            Boolean optionFlag) {
        if (Boolean.TRUE.equals(optionFlag)) {
            appendRadioCell(html, rawSection, htmlAttrSection, jsAttrSection, suffix);
        } else if (optionFlag == null) {
            html.append("<td>&nbsp;</td>");
        }
    }

    @edu.umd.cs.findbugs.annotations.SuppressFBWarnings(
            value = {"XSS_JSP_PRINT", "XSS_SERVLET"},
            justification = "htmlAttrSection and jsAttrSection are pre-encoded via SafeEncode.forHtmlAttribute and SafeEncode.forJavaScriptAttribute; suffix is a fixed literal constant")
    private void appendRadioCell(
            StringBuilder html,
            String rawSection,
            String htmlAttrSection,
            String jsAttrSection,
            String suffix) {
        html.append("<td valign=\"top\"><input type=\"radio\" id=\"")
                .append(htmlAttrSection).append(suffix)
                .append("\" name=\"").append(htmlAttrSection).append(suffix)
                .append("\" onclick=\"onCheck(this,'").append(jsAttrSection).append("')\"");
        if (isOptionChecked(rawSection + suffix)) {
            html.append(" checked=\"checked\"");
        }
        html.append("/></td>");
    }

    private boolean isOptionChecked(String propertyKey) {
        if (formProperties == null) {
            return false;
        }
        String rawValue = formProperties.getProperty(propertyKey);
        if (rawValue == null) {
            return false;
        }
        String normalized = rawValue.trim().toLowerCase(Locale.ROOT);
        return normalized.startsWith("checked")
                || "true".equals(normalized)
                || "on".equals(normalized)
                || "1".equals(normalized);
    }

    private void resetOptionalAttributes() {
        this.showNoOption = null;
        this.showNotDiscussedOption = null;
    }
}
