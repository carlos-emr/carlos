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
 * Custom JSP tag rendering OWASP-encoded discussion radio-button cells for the
 * Rourke Baby Record 2017 and 2020 clinical forms.
 *
 * <p>Always outputs {@code Ok} and {@code OkConcerns} radio cells. For the optional
 * {@code No} and {@code NotDiscussed} columns, {@code Boolean.TRUE} renders the radio cell,
 * {@code null} renders an empty spacer cell ({@code <td>&nbsp;</td>}), and
 * {@code Boolean.FALSE} omits the column entirely.</p>
 *
 * @since 2026-12-19
 */
public class FormRourkeDiscussionRadioSelect extends TagSupport {

    private static final long serialVersionUID = 1L;
    private static final Logger LOGGER = MiscUtils.getLogger();

    private String sectionName;
    private Properties formProperties;
    private Boolean showNoOption;
    private Boolean showNotDiscussedOption;

    /**
     * Constructs a new Rourke discussion radio-select tag handler.
     */
    public FormRourkeDiscussionRadioSelect() {
    }

    /**
     * Sets the Rourke form section stem used to build radio element IDs, names, and callbacks.
     *
     * @param sectionName form section field stem
     */
    public void setSectionName(String sectionName) {
        this.sectionName = sectionName;
    }

    /**
     * Sets the properties map supplying current checked states for the form fields.
     *
     * @param formProperties form properties backing the current Rourke record
     */
    public void setFormProperties(Properties formProperties) {
        this.formProperties = formProperties;
    }

    /**
     * Controls rendering of the optional {@code No} radio column.
     *
     * @param showNoOption {@code true} to render radio cell, {@code null} for spacer cell, {@code false} to omit
     */
    public void setShowNoOption(Boolean showNoOption) {
        this.showNoOption = showNoOption;
    }

    /**
     * Controls rendering of the optional {@code NotDiscussed} radio column.
     *
     * @param showNotDiscussedOption {@code true} to render radio cell, {@code null} for spacer cell, {@code false} to omit
     */
    public void setShowNotDiscussedOption(Boolean showNotDiscussedOption) {
        this.showNotDiscussedOption = showNotDiscussedOption;
    }

    /**
     * Emits the table cells for the configured Rourke discussion radio group.
     *
     * @return {@link TagSupport#SKIP_BODY}
     */
    @Override
    public int doStartTag() {
        try {
            JspWriter out = pageContext.getOut();
            String safeSection = sectionName != null ? sectionName : "";
            String htmlSection = SafeEncode.forHtmlAttribute(safeSection);
            String jsSection = SafeEncode.forHtmlAttribute(SafeEncode.forJavaScriptAttribute(safeSection));

            writeRadioCell(out, safeSection, htmlSection, jsSection, "Ok");
            writeRadioCell(out, safeSection, htmlSection, jsSection, "OkConcerns");
            writeOptionalCell(out, showNoOption, safeSection, htmlSection, jsSection, "No");
            writeOptionalCell(out, showNotDiscussedOption, safeSection, htmlSection, jsSection, "NotDiscussed");
        } catch (IOException ex) {
            LOGGER.error("Failed to render Rourke discussion radio cells", ex);
        }
        return SKIP_BODY;
    }

    /**
     * Resets optional per-invocation attributes so pooled tag instances do not leak state.
     *
     * @return {@link TagSupport#EVAL_PAGE}
     */
    @Override
    public int doEndTag() {
        resetOptionalAttributes();
        return EVAL_PAGE;
    }

    /**
     * Releases all tag state back to defaults.
     */
    @Override
    public void release() {
        super.release();
        this.sectionName = null;
        this.formProperties = null;
        resetOptionalAttributes();
    }

    private void resetOptionalAttributes() {
        this.showNoOption = null;
        this.showNotDiscussedOption = null;
    }

    private void writeOptionalCell(JspWriter out, Boolean flag, String rawSection,
                                   String htmlSection, String jsSection, String suffix) throws IOException {
        if (flag == null) {
            out.print("<td>&nbsp;</td>");
        } else if (Boolean.TRUE.equals(flag)) {
            writeRadioCell(out, rawSection, htmlSection, jsSection, suffix);
        }
    }

    private void writeRadioCell(JspWriter out, String rawSection, String htmlSection,
                                String jsSection, String suffix) throws IOException {
        String fieldNameAttr = htmlSection + suffix;
        out.print("<td valign=\"top\"><input type=\"radio\" id=\"");
        out.print(fieldNameAttr);
        out.print("\" name=\"");
        out.print(fieldNameAttr);
        out.print("\" onclick=\"onCheck(this,'");
        out.print(jsSection);
        out.print("')\"");
        if (isCheckedProperty(rawSection + suffix)) {
            out.print(" checked=\"checked\"");
        }
        out.print("></td>");
    }

    private boolean isCheckedProperty(String key) {
        if (formProperties == null) {
            return false;
        }
        String rawValue = formProperties.getProperty(key);
        if (rawValue == null) {
            return false;
        }
        String trimmed = rawValue.trim();
        if (trimmed.isEmpty()) {
            return false;
        }
        String lower = trimmed.toLowerCase(Locale.ROOT);
        return lower.contains("checked")
                || "true".equals(lower)
                || "on".equals(lower)
                || "1".equals(lower);
    }
}
