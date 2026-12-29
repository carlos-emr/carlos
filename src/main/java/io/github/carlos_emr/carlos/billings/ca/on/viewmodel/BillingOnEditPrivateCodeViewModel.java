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
 */
package io.github.carlos_emr.carlos.billings.ca.on.viewmodel;

import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * Immutable view model for {@code billingONEditPrivateCode.jsp},
 * the manage-private-billing-code admin form.
 *
 * <p>Populated by
 * {@link io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingOnEditPrivateCodeViewModelAssembler#assemble}
 * (invoked from
 * {@link io.github.carlos_emr.carlos.billings.ca.on.web.ViewBillingOnEditPrivateCodeController})
 * and exposed to the JSP as request attribute {@code privateCodeModel}.</p>
 *
 * @since 2026-04-25
 */
public final class BillingOnEditPrivateCodeViewModel {

    /** A single private-billing-code dropdown entry: code (no leading "_") + truncated description. */
    public record PrivateCodeOption(String code, String label) { }

    /**
     * Trusted-HTML banner rendered without escape on the JSP. Built ONLY by
     * {@code BillingOnEditPrivateCodeViewModelAssembler} from compile-time
     * constants (e.g. {@code "<font color='red'>NOT</font>"}, {@code "<br>"})
     * and user values that have already passed through
     * {@link io.github.carlos_emr.carlos.utility.SafeEncode#forHtml(String)}.
     * Never set this field directly from a request parameter without going
     * through the assembler's encoding layer.
     */
    private final String message;
    private final String alertLevel;
    private final String action;
    private final List<PrivateCodeOption> options;
    private final Map<String, String> formFields;

    private BillingOnEditPrivateCodeViewModel(Builder b) {
        this.message = b.message == null ? "" : b.message;
        this.alertLevel = b.alertLevel == null ? "info" : b.alertLevel;
        this.action = b.action == null ? "search" : b.action;
        this.options = b.options == null ? Collections.emptyList() : List.copyOf(b.options);
        this.formFields = b.formFields == null
                ? Collections.emptyMap() : Map.copyOf(b.formFields);
    }

    public static Builder builder() { return new Builder(); }

    public String getMessage() { return message; }
    public String getAlertLevel() { return alertLevel; }
    public String getAction() { return action; }
    public List<PrivateCodeOption> getOptions() { return options; }
    public Map<String, String> getFormFields() { return formFields; }

    public static final class Builder {
        private String message;
        private String alertLevel;
        private String action;
        private List<PrivateCodeOption> options;
        private Map<String, String> formFields;

        public Builder message(String v) { this.message = v; return this; }
        public Builder alertLevel(String v) { this.alertLevel = v; return this; }
        public Builder action(String v) { this.action = v; return this; }
        public Builder options(List<PrivateCodeOption> v) { this.options = v; return this; }
        public Builder formFields(Map<String, String> v) { this.formFields = v; return this; }

        public BillingOnEditPrivateCodeViewModel build() {
            return new BillingOnEditPrivateCodeViewModel(this);
        }
    }
}
