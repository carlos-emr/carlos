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

/**
 * View model carrying derived display flags and preview blocks for {@code billing/CA/BC/billingPreferences.jsp}.
 *
 * @param autoPopulateRefer             boolean whether auto-populate referring physician is active for the provider
 * @param globalAutoPopulateRefer       boolean whether clinic-wide auto-populate overrides the provider setting
 * @param invoicePayeeDisplayClinicInfo boolean whether clinic info displays under the payee on private invoices
 * @param examplePayeeInfo              String resolved example payee block text
 * @param useCustomClinic               boolean whether custom multi-line clinic info is active
 * @param clinicCustomText              String custom clinic text when {@code useCustomClinic} is true
 * @param clinicName                    String default clinic name
 * @param clinicAddressLine             String formatted default clinic address line
 * @param clinicPhone                   String default clinic phone number
 * @param clinicFax                     String default clinic fax number
 * @param clinicDefaultValue            String sentinel value representing clinic default override
 * @since 2027-01-01
 */
public record BillingPreferencesViewModel(
        boolean autoPopulateRefer,
        boolean globalAutoPopulateRefer,
        boolean invoicePayeeDisplayClinicInfo,
        String examplePayeeInfo,
        boolean useCustomClinic,
        String clinicCustomText,
        String clinicName,
        String clinicAddressLine,
        String clinicPhone,
        String clinicFax,
        String clinicDefaultValue) {
}
