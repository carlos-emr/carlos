/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.smart.web;

/**
 * The fields of a request to {@link WithdrawSmartSigningKeyController}.
 *
 * @since 2026-12-29
 */
public class WithdrawSmartSigningKeyForm {

    private String kid;

    public void setKid(String kid) {
        this.kid = kid;
    }

    public String getKid() {
        return kid;
    }
}
