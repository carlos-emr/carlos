/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import java.util.List;
import java.util.Objects;

/**
 * The codes that a user ticked in a list beside a bill.
 *
 * @param selected    the codes in the order of the list
 * @param formName    the form to fill, unless it is that of a new bill
 * @param formElement the field to fill, unless all fields for such codes are meant
 * @since 2026-12-29
 */
public record BillingCodeSelectionForm(List<String> selected, String formName, String formElement) {

    public BillingCodeSelectionForm {
        selected = Objects.requireNonNullElse(selected, List.of());
        formName = Objects.toString(formName, "");
        formElement = Objects.toString(formElement, "");
    }
}
