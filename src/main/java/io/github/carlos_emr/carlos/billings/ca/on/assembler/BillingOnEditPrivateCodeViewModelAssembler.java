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
package io.github.carlos_emr.carlos.billings.ca.on.assembler;

import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.billings.ca.on.dto.BillingCodeAttribute;
import io.github.carlos_emr.carlos.billings.ca.on.dto.PrivateBillingCode;
import io.github.carlos_emr.carlos.billings.ca.on.service.ServiceCodeLoader;
import io.github.carlos_emr.carlos.billings.ca.on.service.ServiceCodePersister;
import io.github.carlos_emr.carlos.billings.ca.on.service.ServiceCodePersister.PrivateCodeResult;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingOnEditPrivateCodeViewModel;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingOnEditPrivateCodeViewModel.PrivateCodeOption;

/**
 * Prepares the page of the private service codes: before a search, for the code that was searched, and after a change.
 *
 * @since 2026-04-25
 */
@Service
public class BillingOnEditPrivateCodeViewModelAssembler {

    private static final int LISTED_DESCRIPTION_LENGTH = 30;

    private final ServiceCodeLoader codeLoader;

    public BillingOnEditPrivateCodeViewModelAssembler(ServiceCodeLoader codeLoader) {
        this.codeLoader = codeLoader;
    }

    public BillingOnEditPrivateCodeViewModel beforeSearch() {
        return page("info", ServiceCodePersister.SEARCH_PROMPT, null, false, Map.of());
    }

    /** Shows the values of the code, or empty fields for a code that does not exist yet. */
    public BillingOnEditPrivateCodeViewModel search(String code) {
        List<BillingCodeAttribute> found = codeLoader.getBillingCodeAttr(ServiceCodePersister.PRIVATE_CODE_PREFIX + code);
        if (found.isEmpty()) {
            return page("info", "It is a NEW service code. You can add it.", code, true, Map.of("service_code", code));
        }
        BillingCodeAttribute values = found.getFirst();
        return page("info", "You can edit the service code.", code, false, Map.of(
                "service_code", code,
                "description", values.description(),
                "value", values.value(),
                "billingservice_date", values.billingServiceDate(),
                "gstFlag", "true".equals(values.gstFlag()) ? "1" : "0"));
    }

    public BillingOnEditPrivateCodeViewModel afterChange(PrivateCodeResult result) {
        return page(result.alert(), result.message(), null, false, Map.of("service_code", result.code()));
    }

    private BillingOnEditPrivateCodeViewModel page(String alert, String message, String searchedCode, boolean newCode,
                                                   Map<String, String> formFields) {
        List<PrivateCodeOption> options = codeLoader.getPrivateBillingCodeDesc().stream()
                .map(BillingOnEditPrivateCodeViewModelAssembler::option).toList();
        return new BillingOnEditPrivateCodeViewModel(alert, message, searchedCode, newCode, formFields, options);
    }

    private static PrivateCodeOption option(PrivateBillingCode privateCode) {
        String code = privateCode.serviceCode().substring(ServiceCodePersister.PRIVATE_CODE_PREFIX.length());
        String description = privateCode.description();
        if (description.length() > LISTED_DESCRIPTION_LENGTH) {
            description = description.substring(0, LISTED_DESCRIPTION_LENGTH);
        }
        return new PrivateCodeOption(code, code + "| " + description);
    }
}
