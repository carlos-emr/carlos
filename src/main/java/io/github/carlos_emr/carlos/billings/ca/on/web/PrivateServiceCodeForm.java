/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.billings.ca.on.web;

import java.util.Objects;

/**
 * The fields of the private code page. Its codes stand without the "_" that marks them in the table.
 *
 * @param searchedCode the code of the last search. A save is refused when the user has typed another code since
 * @param gstFlag      1 with GST, 0 without
 * @since 2026-12-29
 */
public record PrivateServiceCodeForm(String searchedCode, String service_code, String description, String value,
                                     String billingservice_date, String gstFlag) {

    public PrivateServiceCodeForm {
        service_code = Objects.toString(service_code, "");
    }
}
