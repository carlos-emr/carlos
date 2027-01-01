/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 * <p>
 * Modifications by CARLOS Contributors, 2026: derived from billType_frag.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.bc.data;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

import org.apache.commons.lang3.StringUtils;

import io.github.carlos_emr.carlos.billing.CA.BC.dao.BillingStatusTypesDao;
import io.github.carlos_emr.carlos.billing.CA.BC.model.BillingStatusTypes;

/**
 * View model for the BC billing type drop-down fragment ({@code billType_frag.jsp}).
 *
 * @param currentLabel String display text matching {@code billType} when no {@code billTypeKey} overrides it
 * @param billType     String current billing status code stored in {@code xml_status}
 * @param options      List<StatusOption> choices rendered in the {@code status} select control
 * @since 2026-12-31
 */
public record BillTypeFragmentViewModel(String currentLabel, String billType, List<StatusOption> options) {

    /**
     * Single option in the billing status select control.
     *
     * @param code  String billing status code
     * @param label String display label for the option
     */
    public record StatusOption(String code, String label) {
    }

    /**
     * Creates an empty model carrying only the current status code.
     *
     * @param billType String current billing status code
     * @return BillTypeFragmentViewModel view model with no options or label
     */
    public static BillTypeFragmentViewModel empty(String billType) {
        return new BillTypeFragmentViewModel("", StringUtils.defaultString(billType), List.of(new StatusOption("", "")));
    }

    /**
     * Builds the fragment view model from persisted billing status definitions.
     *
     * @param statusTypesDao BillingStatusTypesDao providing billing status definitions
     * @param billType       String current billing status code
     * @param codes          String[] allowed status codes to offer, or null/empty for all
     * @return BillTypeFragmentViewModel populated view model
     */
    public static BillTypeFragmentViewModel from(BillingStatusTypesDao statusTypesDao, String billType, String[] codes) {
        String safeBillType = StringUtils.defaultString(billType);
        List<BillingStatusTypes> allTypes = statusTypesDao.findAll();
        String currentLabel = "";
        if (!safeBillType.isEmpty() && allTypes != null) {
            for (BillingStatusTypes type : allTypes) {
                if (safeBillType.equals(Objects.toString(type.getId(), ""))) {
                    currentLabel = StringUtils.defaultString(type.getDisplayNameExt());
                }
            }
        }
        List<BillingStatusTypes> selectedTypes = (codes == null || codes.length == 0)
                ? allTypes
                : statusTypesDao.findByCodes(Arrays.asList(codes));
        List<StatusOption> options = new ArrayList<>();
        // Prepends a default empty option matching BillingFormData.getStatusTypes.
        options.add(new StatusOption("", ""));
        if (selectedTypes != null) {
            for (BillingStatusTypes type : selectedTypes) {
                options.add(new StatusOption(
                        Objects.toString(type.getId(), ""),
                        StringUtils.defaultString(type.getDisplayNameExt())));
            }
        }
        return new BillTypeFragmentViewModel(currentLabel, safeBillType, List.copyOf(options));
    }
}
