/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * Copyright (c) 2008-2012 Indivica Inc.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; version 2
 * of the License.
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
 */
package io.github.carlos_emr.carlos.billings.ca.on.viewmodel;

import io.github.carlos_emr.carlos.billings.ca.on.support.BillingViewStrings;

/**
 * Immutable view model for {@code billingLreport.jsp}, the Ontario MOH
 * report page that shows an EDT response file as HTML.
 *
 * <ul>
 *   <li>{@code reportHtml}: the report as an HTML fragment, transformed on the
 *       server by {@code BillingMohReportHtmlComposer} with the bundled
 *       stylesheet, which escapes every report value; empty when no file was
 *       selected or the file could not be shown.</li>
 *   <li>{@code renderFailed}: a file was selected but could not be read or
 *       transformed, so the page shows its error banner.</li>
 *   <li>{@code xslName}: {@code "OU"} or {@code "ES"} chosen by the third
 *       and fourth characters of the filename (legacy heuristic).</li>
 *   <li>{@code filename}: the user-supplied filename.</li>
 * </ul>
 *
 * @since 2026-04-25
 */
public final class BillingLegacyReportViewModel {

    private final String reportHtml;
    private final boolean renderFailed;
    private final String xslName;
    private final String filename;

    private BillingLegacyReportViewModel(Builder b) {
        this.reportHtml = BillingViewStrings.nullToEmpty(b.reportHtml);
        this.renderFailed = b.renderFailed;
        this.xslName = BillingViewStrings.nullToEmpty(b.xslName);
        this.filename = BillingViewStrings.nullToEmpty(b.filename);
    }

    public static Builder builder() { return new Builder(); }

    public String getReportHtml() { return reportHtml; }
    public boolean isRenderFailed() { return renderFailed; }
    public String getXslName() { return xslName; }
    public String getFilename() { return filename; }

    public static final class Builder {
        private String reportHtml;
        private boolean renderFailed;
        private String xslName;
        private String filename;

        public Builder reportHtml(String v) { this.reportHtml = v; return this; }
        public Builder renderFailed(boolean v) { this.renderFailed = v; return this; }
        public Builder xslName(String v) { this.xslName = v; return this; }
        public Builder filename(String v) { this.filename = v; return this; }

        public BillingLegacyReportViewModel build() { return new BillingLegacyReportViewModel(this); }
    }
}
