/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.oneid.web;

/**
 * The fields of a request to {@link OneIdDirectChallengeController}.
 *
 * @since 2026-12-29
 */
public class OneIdDirectChallengeForm {

    private String localPassword;
    private String newPassword;
    private String confirmNewPassword;
    private String pin;
    private String mfaCode;
    private String auaAccepted;
    private String submitType;
    private boolean mobileOptimized;

    public void setLocalPassword(String localPassword) {
        this.localPassword = localPassword;
    }

    public void setNewPassword(String newPassword) {
        this.newPassword = newPassword;
    }

    public void setConfirmNewPassword(String confirmNewPassword) {
        this.confirmNewPassword = confirmNewPassword;
    }

    public void setPin(String pin) {
        this.pin = pin;
    }

    public void setMfaCode(String mfaCode) {
        this.mfaCode = mfaCode;
    }

    public void setAuaAccepted(String auaAccepted) {
        this.auaAccepted = auaAccepted;
    }

    public void setSubmitType(String submitType) {
        this.submitType = submitType;
    }

    public void setMobileOptimized(boolean mobileOptimized) {
        this.mobileOptimized = mobileOptimized;
    }

    public String getAuaAccepted() {
        return auaAccepted;
    }

    public String getConfirmNewPassword() {
        return confirmNewPassword;
    }

    public String getLocalPassword() {
        return localPassword;
    }

    public String getMfaCode() {
        return mfaCode;
    }

    public boolean isMobileOptimized() {
        return mobileOptimized;
    }

    public String getNewPassword() {
        return newPassword;
    }

    public String getPin() {
        return pin;
    }

    public String getSubmitType() {
        return submitType;
    }
}
