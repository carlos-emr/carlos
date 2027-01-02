/*
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.form.web;

import java.util.List;

/**
 * Immutable view model for {@code addRhInjection.jsp}.
 *
 * @param demographicNo      patient demographic number
 * @param workflowId         active pregnancy workflow identifier
 * @param formId             saved RH form revision identifier
 * @param prevDate           default injection date ({@code yyyy-MM-dd})
 * @param providerName       free-text provider name initial value
 * @param selectedProviderNo logged-in provider number selected by default
 * @param providers          active provider options for the dropdown
 * @param otherReasonText    localized label/value for the "Other" reason radio option
 * @since 2027-01-02
 */
public record AddRhInjectionPageViewModel(
        String demographicNo,
        String workflowId,
        String formId,
        String prevDate,
        String providerName,
        String selectedProviderNo,
        List<ProviderOption> providers,
        String otherReasonText) {

    public AddRhInjectionPageViewModel {
        demographicNo = demographicNo == null ? "" : demographicNo;
        workflowId = workflowId == null ? "" : workflowId;
        formId = formId == null ? "0" : formId;
        prevDate = prevDate == null ? "" : prevDate;
        providerName = providerName == null ? "" : providerName;
        selectedProviderNo = selectedProviderNo == null ? "" : selectedProviderNo;
        providers = providers == null ? List.of() : List.copyOf(providers);
        otherReasonText = otherReasonText == null ? "" : otherReasonText;
    }

    /**
     * Selectable provider entry for the injection editor.
     *
     * @param providerNo provider identifier
     * @param lastName   provider last name
     * @param firstName  provider first name
     */
    public record ProviderOption(String providerNo, String lastName, String firstName) {
        public ProviderOption {
            providerNo = providerNo == null ? "" : providerNo;
            lastName = lastName == null ? "" : lastName;
            firstName = firstName == null ? "" : firstName;
        }
    }
}
