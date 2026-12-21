/**
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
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
 * This software was written for
 * Centre for Research on Inner City Health, St. Michael's Hospital,
 * Toronto, Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */

package io.github.carlos_emr.carlos.utility.password;


import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.security.MessageDigest;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;


/**
 * Verifies legacy unprefixed SHA-1 password hashes while accounts migrate to BCrypt.
 * This encoder must not create new SHA-1 hashes; new password creation is handled by
 * {@link PasswordHashHelper} through Spring Security's BCrypt encoder.
 *
 * @deprecated Legacy verification adapter retained for pre-BCrypt password rows only.
 * Do not use for new password hashes; use {@link PasswordHashHelper}.
 */
@Deprecated(since = "2026-06-20", forRemoval = false)
@SuppressWarnings("java:S1133") // Sonar: removal depends on completion of legacy password migration.
public class Deprecated_SHA_PasswordEncoder implements PasswordEncoder {

    /**
     * Rejects creation of new legacy SHA-1 password hashes.
     *
     * @param rawPassword ignored; SHA-1 password hash creation is disabled.
     * @return never returns normally.
     * @throws UnsupportedOperationException always, because legacy SHA-1 is verification-only.
     */
    @Override
    public String encode(CharSequence rawPassword) {
        throw new UnsupportedOperationException(
                "Legacy SHA-1 password hashes are verification-only; use PasswordHashHelper for new hashes");
    }

    /**
     * Verifies a raw password against an existing legacy unprefixed SHA-1 hash.
     *
     * @param rawPassword candidate password; must not be {@code null}.
     * @param encodedPassword existing legacy SHA-1 hash in signed-byte concatenation format.
     * @return {@code true} when the password matches the legacy hash, otherwise {@code false}.
     */
    @Override
    public boolean matches(CharSequence rawPassword, String encodedPassword) {
        return rawPassword != null && encodedPassword != null
                && this.validateShaPassword(rawPassword.toString(), encodedPassword, Charset.defaultCharset());
    }

    boolean validateShaPassword(String newPassword, String existingPassword, Charset legacy) {

        try {
            byte[] expected = existingPassword.getBytes(StandardCharsets.UTF_8);
            boolean matched = MessageDigest.isEqual(encodeShaPassword(newPassword, StandardCharsets.UTF_8), expected);
            // A pre-UTF-8 installation can still be running with its legacy default charset.
            // Never try a lossy conversion that substitutes unrepresentable characters.
            if (!StandardCharsets.UTF_8.equals(legacy) && legacy.newEncoder().canEncode(newPassword)) {
                matched |= MessageDigest.isEqual(encodeShaPassword(newPassword, legacy), expected);
            }
            return matched;
        } catch (java.security.NoSuchAlgorithmException e) {
            MiscUtils.getLogger().error("Error", e);
        }

        return false;
    }

    // FindSecBugs WEAK_MESSAGE_DIGEST_SHA1: existing unprefixed password rows need SHA-1 verification.
    // BCrypt remains the password write path because encode() rejects legacy SHA-1 creation.
    @SuppressFBWarnings(value = "WEAK_MESSAGE_DIGEST_SHA1",
            justification = "SHA-1 retained only to verify legacy unprefixed password rows; "
                    + "encode() rejects SHA-1 creation and new hashes use BCrypt")
    @SuppressWarnings("java:S4790") // Sonar: legacy SHA-1 verifier only; new hashes use BCrypt.
    private byte[] encodeShaPassword(String password, Charset charset) throws java.security.NoSuchAlgorithmException {

        MessageDigest md = MessageDigest.getInstance("SHA-1"); // nosemgrep: java.lang.security.audit.crypto.use-of-sha1.use-of-sha1 -- legacy prefixless password rows require SHA-1 verification; new hashes use BCrypt

        StringBuilder sbTemp = new StringBuilder();
        byte[] btNewPasswd = md.digest(password.getBytes(charset));
        for (int i = 0; i < btNewPasswd.length; i++) sbTemp = sbTemp.append(btNewPasswd[i]);

        return sbTemp.toString().getBytes(StandardCharsets.UTF_8);

    }
}
