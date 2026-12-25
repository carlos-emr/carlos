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
 */
package io.github.carlos_emr.carlos.managers;

import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.commn.dao.SecurityArchiveDao;
import io.github.carlos_emr.carlos.commn.dao.SecurityDao;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.utility.EncryptionUtils;
import io.github.carlos_emr.carlos.security.PinCredentials;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Propagation;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.www.admin.SecurityEditVersion;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.log.LogAction;

import java.util.Date;
import java.util.List;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

@Service
public class SecurityManager {

	private static final Logger logger = MiscUtils.getLogger();

    @Autowired
    private SecurityDao securityDao;

    @Autowired
    private SecurityArchiveDao securityArchiveDao;


    public void saveNewSecurityRecord(LoggedInInfo loggedInInfo, Security security) {
        if (!isSecurityObjectValid(security)) {
            throw new IllegalArgumentException("Invalid Security object built");
        }
        security.setLastUpdateUser(loggedInInfo.getLoggedInProviderNo());
        security.setLastUpdateDate(new Date());

        securityDao.persist(security);

        LogAction.addLogSynchronous(loggedInInfo, "SecurityManager.saveNewSecurityRecord", "id=" + security.getId());
    }

    public void updateSecurityRecord(LoggedInInfo loggedInInfo, Security security) {
        if (!isSecurityObjectValid(security)) {
            throw new IllegalArgumentException("Invalid Security object built");
        }

        Security dbSecurity = securityDao.find(security.getId());

        securityArchiveDao.archiveRecord(dbSecurity);

        security.setLastUpdateUser(loggedInInfo.getLoggedInProviderNo());
        security.setLastUpdateDate(new Date());

        securityDao.merge(security);

        LogAction.addLogSynchronous(loggedInInfo, "SecurityManager.updateSecurityRecord", "id=" + security.getId());
    }

    /**
     * Stores a first-time MFA enrollment secret only while the locked login still has no secret.
     *
     * <p>The submitted login copy is read when the one-time code is posted, so a second setup
     * window that was opened before the first one finished can read the secret the first window
     * just committed. Comparing against that copy would then let the later window replace a
     * working authenticator. Checking for an empty secret under the row lock makes concurrent
     * first-time setups produce exactly one enrollment.</p>
     *
     * @param actor LoggedInInfo the user completing enrollment
     * @param verified Security the login copy verified during sign-in
     * @param encryptedSecret String the encrypted secret staged for this setup
     * @throws MfaEnrollmentRefusedException if the login changed or already has an MFA secret
     */
    // The refusal comes before anything is written, so a caller's own transaction can still save what
    // it records about the refusal.
    @org.springframework.transaction.annotation.Transactional(noRollbackFor = MfaEnrollmentRefusedException.class)
    public void enrollMfaSecretIfUnregistered(LoggedInInfo actor, Security verified, String encryptedSecret) {
        if (encryptedSecret == null || encryptedSecret.isEmpty()) {
            throw new IllegalArgumentException("An MFA enrollment needs a secret");
        }
        String expectedVersion = SecurityEditVersion.forPasswordReset(verified);
        Security current = securityDao.findForUpdate(verified.getId());
        if (current == null || !SecurityEditVersion.forPasswordReset(current).equals(expectedVersion)) {
            throw new MfaEnrollmentRefusedException("Login credentials changed before the MFA update");
        }
        if (!current.isMfaRegistrationNeeded()) {
            throw new MfaEnrollmentRefusedException("Login already completed MFA enrollment");
        }
        storeMfaSecret(actor, current, encryptedSecret);
    }

    /** A first MFA enrollment that was refused before anything was written. */
    public static final class MfaEnrollmentRefusedException extends IllegalStateException {
        private static final long serialVersionUID = 1L;

        MfaEnrollmentRefusedException(String message) {
            super(message);
        }
    }

    private void storeMfaSecret(LoggedInInfo actor, Security current, String encryptedSecret) {
        securityArchiveDao.archiveRecord(current);
        current.setMfaSecret(encryptedSecret);
        current.setLastUpdateUser(actor.getLoggedInProviderNo());
        current.setLastUpdateDate(new Date());
        LogAction.addLogSynchronous(actor, "SecurityManager.updateSecurityRecord", "id=" + current.getId());
    }

    @SuppressFBWarnings(value = "HARD_CODE_PASSWORD",
            justification = "\"0\" is a policy threshold sentinel (zero past passwords to check), "
                    + "not a credential; compared against the pastPasswordsToNotUse config property")
    // "0" = policy threshold, not a password — prevents false positive on method name containing "password"
    public boolean checkPasswordAgainstPrevious(String newPassword, String providerNo) {
        //check previous passwords policy if the password is being changed
        String previousPasswordPolicy = CarlosProperties.getInstance().getProperty("password.pastPasswordsToNotUse", "0");
        try {
            Security dbSecurity = securityDao.getByProviderNo(providerNo);

			if (!"0".equals(previousPasswordPolicy) && !this.matchesPassword(newPassword, dbSecurity.getPassword())) {

                int numToGoBack = Integer.parseInt(previousPasswordPolicy);
                List<String> archives = securityArchiveDao.findPreviousPasswordsByProviderNo(providerNo, numToGoBack);

                boolean foundItInPast = false;

                for (String a : archives) {
					if (this.matchesPassword(newPassword, a)) {
                        foundItInPast = true;
                        break;
                    }
                }

                if (foundItInPast) {
                    return true;
                }
            }
        } catch (Exception e) {
            MiscUtils.getLogger().error("Error", e);
            throw new RuntimeException(e);
        }
        return false;
    }

	/**
	 * Encode the given password using the configured hashing algorithm.
	 *
	 * @param password The password to encrypt.
	 * @return The encrypted password.
	 */
	public String encodePassword(CharSequence password) {
		return EncryptionUtils.hash(password);
	}

	/**
	 * Validates the password against the provided sec's stored password. If the password is valid and an upgrade
	 * is needed to the existing stored password, the stored password will be upgraded.
	 *
	 * @param rawPassword The password to validate.
	 * @param security    The sec object containing the stored password.
	 */
	public boolean validatePassword(CharSequence rawPassword, Security security) {
		boolean isValid = this.matchesPassword(rawPassword, security.getPassword());
		if (isValid && EncryptionUtils.isPasswordHashUpgradeNeeded(security.getPassword())) {
			boolean isHashUpgraded = this.upgradeSavePasswordHash(rawPassword, security);
			if (!isHashUpgraded)
				logger.error("Error while upgrading password hash");
		}
		return isValid;
	}

	/**
	 * Validates the password against the provided encoded password.
	 *
	 * @param rawPassword     The password to validate.
	 * @param encodedPassword The encoded password to compare against.
	 * @return True if the password is valid, false otherwise.
	 */
	public boolean matchesPassword(CharSequence rawPassword, String encodedPassword) {
		return EncryptionUtils.verify(rawPassword, encodedPassword);
	}

	/**
	 * Upgrades the password hash using a conditional targeted {@code UPDATE} so concurrent
	 * administrative edits (MFA, forced reset, expiration, or password rotation) cannot be
	 * overwritten by a stale detached {@link Security} snapshot.
	 *
	 * @param rawPassword The raw password to hash.
	 * @param security    The Security object to update.
	 * @return True if the password hash was successfully upgraded and saved, false otherwise.
	 */
	public boolean upgradeSavePasswordHash(CharSequence rawPassword, Security security) {
		return upgradeSavePasswordHash(rawPassword, security, security != null ? security.getPassword() : null);
	}

	/**
	 * Upgrades the password hash using an explicit {@code expectedCurrentPassword} precondition
	 * captured at authentication time, preventing a reload between primary authentication and
	 * upgrade from overwriting a concurrent password rotation.
	 *
	 * @param rawPassword             The raw password to hash.
	 * @param security                The Security object to update.
	 * @param expectedCurrentPassword The exact stored password value verified during authentication.
	 * @return True if the password hash was successfully upgraded and saved, false otherwise.
	 */
	public boolean upgradeSavePasswordHash(CharSequence rawPassword, Security security, String expectedCurrentPassword) {
		if (security == null || security.getId() == null || expectedCurrentPassword == null) {
			return false;
		}
		String hash = this.encodePassword(rawPassword);
		boolean matched = this.matchesPassword(rawPassword, hash);

		if (!matched) { // should never happen, but if password upgrade fails.
			return false;
		}

		// Whole seconds: the columns store seconds, and the copy must match the row it mirrors.
		Date now = Date.from(java.time.Instant.now().truncatedTo(java.time.temporal.ChronoUnit.SECONDS));
		int updated = this.securityDao.upgradePasswordHashIfUnchanged(
				security.getId(), expectedCurrentPassword, hash, now);
		if (updated != 1) {
			logger.info("Skipped password hash upgrade for securityId={}: row missing or password concurrently changed",
					security.getId());
			return false;
		}

		security.recordPasswordHashUpgrade(hash, now);
		return true;
	}

    public Security findByProviderNo(LoggedInInfo loggedInInfo, String providerNo) {

        List<Security> results = securityDao.findByProviderNo(providerNo);

        LogAction.addLogSynchronous(loggedInInfo, "SecurityManager.findByProviderNo", "providerNo=" + providerNo);

        if (!results.isEmpty()) {
            return results.get(0);
        }

        return null;
    }

    public Security find(LoggedInInfo loggedInInfo, Integer id) {

        Security result = securityDao.find(id);

        LogAction.addLogSynchronous(loggedInInfo, "SecurityManager.find", "id=" + id);

        return result;
    }

    public List<Security> findByUserName(LoggedInInfo loggedInInfo, String userName) {

        List<Security> results = securityDao.findByUserName(userName);

        LogAction.addLogSynchronous(loggedInInfo, "SecurityManager.findByUserName", "userName=" + userName);

        return results;
    }

    public boolean getPasswordResetFlag(String userName) {

        List<Security> results = securityDao.findByUserName(userName);

        if (results.isEmpty()) {
            return false;
        }

        return (results.get(0).isForcePasswordReset() != null && results.get(0).isForcePasswordReset().equals(Boolean.TRUE));
    }

    public List<Security> findByProviderSite(LoggedInInfo loggedInInfo, String providerNo) {

        List<Security> results = securityDao.findByProviderSite(providerNo);

        LogAction.addLogSynchronous(loggedInInfo, "SecurityManager.findByProviderSite", "providerNo=" + providerNo);

        return results;
    }

    public List<Security> findAllOrderByUserName(LoggedInInfo loggedInInfo) {

        List<Security> results = securityDao.findAllOrderBy("userName");

        LogAction.addLogSynchronous(loggedInInfo, "SecurityManager.findAllOrderByUserName", "");

        return results;

    }

    public List<Security> findByLikeProviderNo(LoggedInInfo loggedInInfo, String providerNo) {
        List<Security> results = securityDao.findByLikeProviderNo(providerNo);

        LogAction.addLogSynchronous(loggedInInfo, "SecurityManager.findByLikeProviderNo", "providerNo=" + providerNo);

        return results;
    }

    public List<Security> findByLikeUserName(LoggedInInfo loggedInInfo, String userName) {
        List<Security> results = securityDao.findByLikeUserName(userName);

        LogAction.addLogSynchronous(loggedInInfo, "SecurityManager.findByLikeUserName", "userName=" + userName);

        return results;
    }

    public void remove(LoggedInInfo loggedInInfo, Integer id) {

        securityDao.remove(id);

        LogAction.addLogSynchronous(loggedInInfo, "SecurityManager.remove", "id=" + id);
    }

    public List<Object[]> findProviders(LoggedInInfo loggedInInfo) {

        List<Object[]> results = securityDao.findProviders();

        LogAction.addLogSynchronous(loggedInInfo, "SecurityManager.findProviders", "");

        return results;
    }

    protected boolean isSecurityObjectValid(Security security) {
        if (security == null) {
            return false;
        }

        if (security.getPassword() == null || security.getPassword().trim().isEmpty()) {
            return false;
        }

        if (security.getProviderNo() == null || security.getProviderNo().trim().isEmpty()) {
            return false;
        }

        if (security.getUserName() == null || security.getUserName().trim().isEmpty()) {
            return false;
        }

        return true;
    }

    /** Recheck the verified version under lock. Migration does not rotate the PIN or password. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean upgradeVerifiedPin(Security verified, String raw) {
        String previous = verified.getPin();
        String password = verified.getPassword();
        String provider = verified.getProviderNo();
        if (!PinCredentials.matches(this, raw, previous)) {
            return false;
        }
        Security current = securityDao.findForUpdate(verified.getId());
        if (current == null || !java.util.Objects.equals(password, current.getPassword())
                || !java.util.Objects.equals(provider, current.getProviderNo())) {
            return false;
        }
        if (PinCredentials.isHashed(current.getPin())) {
            // A concurrent eligible login may already have migrated this exact value.
            return PinCredentials.matches(this, raw, current.getPin());
        }
        if (!java.util.Objects.equals(previous, current.getPin())) {
            return false;
        }
        String hashed = PinCredentials.encode(this, raw);
        current.setPin(hashed);
        verified.setPin(hashed);
        return true;
    }
}
