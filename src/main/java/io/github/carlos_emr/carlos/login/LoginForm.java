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
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * Modifications by CARLOS Contributors, 2026.
 */

package io.github.carlos_emr.carlos.login;

/**
 * The fields of a request to {@link Login2Action}.
 *
 * @since 2026-12-29
 */
public class LoginForm {

    /** Username submitted from login form (alphanumeric, max 10 characters) */
    private String username;

    /** Password submitted from login form (plain-text, encoded before storage/comparison) */
    private String password;

    /** Provider PIN submitted from login form (4 digits) */
    private String pin;

    /** Property name for user property operations (legacy field) */
    private String propname;

    /** Old password submitted from forced password reset form */
    private String oldPassword;

    /** New password submitted from forced password reset form */
    private String newPassword;

    /** Confirmation of new password from forced password reset form */
    private String confirmPassword;

    /** MFA TOTP code submitted from MFA validation form (6 digits) */
    private String code;

    /** Flag indicating whether this is MFA registration flow vs. standard MFA validation */
    private boolean mfaRegistrationFlow;

    /**
     * Gets the username from the login form.
     *
     * @return String the username (validated to alphanumeric, max 10 characters)
     */
    public String getUsername() {
        return username;
    }

    /**
     * Sets the username from the login form parameter.
     *
     * <p>Struts2 automatically calls this method to populate the username field
     * from the "username" request parameter.
     *
     * @param username String the username submitted from the form
     */
    public void setUsername(String username) {
        this.username = username;
    }

    /**
     * Gets the password from the login form.
     *
     * @return String the plain-text password (never store in logs or session without encoding)
     */
    public String getPassword() {
        return password;
    }

    /**
     * Sets the password from the login form parameter.
     *
     * <p>Struts2 automatically calls this method to populate the password field
     * from the "password" request parameter.
     *
     * @param password String the plain-text password submitted from the form
     */
    public void setPassword(String password) {
        this.password = password;
    }

    /**
     * Gets the provider PIN from the login form.
     *
     * @return String the PIN as submitted
     */
    public String getPin() {
        return pin;
    }

    /**
     * Sets the PIN from the login form parameter.
     *
     * <p>Struts2 automatically calls this method to populate the pin field
     * from the "pin" request parameter.
     *
     * @param pin String the PIN submitted from the form; {@link #loginPinOrBlank} decides
     *            whether it is passed on to the credential check
     */
    public void setPin(String pin) {
        this.pin = pin;
    }

    public String getPropname() {
        return propname;
    }

    /**
     * Sets the property name from request parameter.
     *
     * @param propname String the property name
     */
    public void setPropname(String propname) {
        this.propname = propname;
    }

    /**
     * Gets the old password from the forced password reset form.
     *
     * @return String the old password for verification during password change
     */
    public String getOldPassword() {
        return oldPassword;
    }

    /**
     * Sets the old password from forced password reset form parameter.
     *
     * <p>Struts2 automatically calls this method to populate the oldPassword field
     * from the "oldPassword" request parameter during forced password reset flow.
     *
     * @param oldPassword String the old password for verification
     */
    public void setOldPassword(String oldPassword) {
        this.oldPassword = oldPassword;
    }

    /**
     * Gets the new password from the forced password reset form.
     *
     * @return String the new password to be set
     */
    public String getNewPassword() {
        return newPassword;
    }

    /**
     * Sets the new password from forced password reset form parameter.
     *
     * <p>Struts2 automatically calls this method to populate the newPassword field
     * from the "newPassword" request parameter during forced password reset flow.
     *
     * @param newPassword String the new password to be set
     */
    public void setNewPassword(String newPassword) {
        this.newPassword = newPassword;
    }

    /**
     * Gets the confirmation password from the forced password reset form.
     *
     * @return String the confirmation of the new password
     */
    public String getConfirmPassword() {
        return confirmPassword;
    }

    /**
     * Sets the confirmation password from forced password reset form parameter.
     *
     * <p>Struts2 automatically calls this method to populate the confirmPassword field
     * from the "confirmPassword" request parameter during forced password reset flow.
     *
     * @param confirmPassword String the confirmation of the new password
     */
    public void setConfirmPassword(String confirmPassword) {
        this.confirmPassword = confirmPassword;
    }

    /**
     * Gets the MFA TOTP code from the MFA validation form.
     *
     * @return String the 6-digit TOTP code (RFC 6238)
     */
    public String getCode() {
        return code;
    }

    /**
     * Sets the MFA code from MFA validation form parameter.
     *
     * <p>Struts2 automatically calls this method to populate the code field
     * from the "code" request parameter during MFA validation flow.
     *
     * @param code String the 6-digit TOTP code generated by the user's authenticator app
     */
    public void setCode(String code) {
        this.code = code;
    }

    /**
     * Returns the request's MFA registration hint.
     *
     * @return request hint only; server-side challenge state decides registration behavior
     */
    public boolean isMfaRegistrationFlow() {
        return mfaRegistrationFlow;
    }

    /**
     * Sets the request's MFA registration hint.
     *
     * <p>Struts2 populates this from the form, but validation derives registration mode from the
     * server-side pending challenge so clients cannot choose the security branch.</p>
     *
     * @param mfaRegistrationFlow boolean request hint from the MFA form
     */
    public void setMfaRegistrationFlow(boolean mfaRegistrationFlow) {
        this.mfaRegistrationFlow = mfaRegistrationFlow;
    }
}
