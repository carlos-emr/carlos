/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.billings.ca.on.web;

import java.util.Objects;

/**
 * The fields of the service code page.
 *
 * @param searchedCode      the code of the last search. A save is refused when the user has typed another code since
 * @param billingservice_no the entry that is changed, null for a code that has none yet
 * @param servicecode_style the number of the style, a comma and its CSS text; "-1,None" for no style
 * @since 2026-12-29
 */
public record ServiceCodeForm(String searchedCode, String service_code, Integer billingservice_no, String description,
                              String value, String percentage, String billingservice_date, String termination_date,
                              boolean sliFlag, String servicecode_style, String min, String max) {

    public ServiceCodeForm {
        service_code = Objects.toString(service_code, "");
    }
}
