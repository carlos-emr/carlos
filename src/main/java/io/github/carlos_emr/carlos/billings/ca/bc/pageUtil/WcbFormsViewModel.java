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
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import java.util.Date;
import java.util.List;

/**
 * Immutable view model for the BC WCB forms picker fragment ({@code billing/CA/BC/wcbForms.jsp}).
 *
 * @param demographicNo  String patient identifier
 * @param userProviderNo String signed-in provider number used as default physician for new forms
 * @param billingCode    String optional billing code carried when reopening an existing WCB form
 * @param forms          List of {@link WcbFormEntry} rows belonging to the patient
 * @since 2027-01-01
 */
public record WcbFormsViewModel(
        String demographicNo,
        String userProviderNo,
        String billingCode,
        List<WcbFormEntry> forms) {

    /**
     * Normalizes nullable fields and copies the form list for immutability.
     */
    public WcbFormsViewModel {
        demographicNo = demographicNo == null ? "" : demographicNo;
        userProviderNo = userProviderNo == null ? "" : userProviderNo;
        billingCode = billingCode == null ? "" : billingCode;
        forms = forms == null ? List.of() : List.copyOf(forms);
    }

    /**
     * Single WorkSafeBC form row rendered inside the BC billing form fragment.
     *
     * @param id                    int WCB form identifier
     * @param selected              boolean whether this form matches the currently selected {@code wcbid}
     * @param icd9                  String ICD-9 code stored on the form
     * @param feeItem               String primary WCB fee item code
     * @param extraFeeItem          String secondary MSP fee item code
     * @param dateOfInjury          Date injury date (nullable)
     * @param formCreated           Date creation timestamp (nullable)
     * @param diagnosis             String free-text diagnosis
     * @param formNotNeededCount    int count of missing fields when billing without a form
     * @param formNotNeededTooltip  String localized newline-delimited tooltip text for form-not-needed errors
     * @param fullFormCount         int count of missing fields when billing with a full form
     * @param fullFormTooltip       String localized newline-delimited tooltip text for full-form errors
     */
    public record WcbFormEntry(
            int id,
            boolean selected,
            String icd9,
            String feeItem,
            String extraFeeItem,
            Date dateOfInjury,
            Date formCreated,
            String diagnosis,
            int formNotNeededCount,
            String formNotNeededTooltip,
            int fullFormCount,
            String fullFormTooltip) {
    }
}
