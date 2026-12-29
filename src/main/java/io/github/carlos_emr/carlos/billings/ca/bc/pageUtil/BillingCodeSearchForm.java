/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import java.util.Objects;

/**
 * What a page says when it opens a list of codes beside a bill. What it does not send is empty.
 *
 * @param name        the text in its first field for such codes
 * @param name1       the text in its second field
 * @param name2       the text in its third field
 * @param formName    the form to fill, unless it is that of a new bill
 * @param formElement the field to fill, unless all fields for such codes are meant
 * @since 2026-12-29
 */
public record BillingCodeSearchForm(String name, String name1, String name2, String formName, String formElement) {

    public BillingCodeSearchForm {
        name = Objects.toString(name, "");
        name1 = Objects.toString(name1, "");
        name2 = Objects.toString(name2, "");
        formName = Objects.toString(formName, "");
        formElement = Objects.toString(formElement, "");
    }
}
