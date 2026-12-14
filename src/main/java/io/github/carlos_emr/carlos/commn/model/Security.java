/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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

package io.github.carlos_emr.carlos.commn.model;

import java.util.Date;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Temporal;
import jakarta.persistence.TemporalType;

import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.password.PasswordHashHelper;


@Entity
@Table(name = "security")
public class Security extends AbstractModel<Integer> {

    /** Credential-bearing records must never dump their fields, even in debug logs. */
    @Override
    public String toString() {
        return "Security[id=" + getId() + "]";
    }
    private static Logger logger = MiscUtils.getLogger();

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "security_no")
    private Integer id;

    @Column(name = "user_name")
    private String userName;

    @Column(name = "password")
    private String password;

    @Column(name = "provider_no")
    private String providerNo;

    @Column(name = "pin")
    private String pin;

    @Column(name = "b_ExpireSet")
    private Integer BExpireset;

    @Temporal(TemporalType.DATE)
    @Column(name = "date_ExpireDate")
    private Date dateExpiredate;

    @Column(name = "b_LocalLockSet")
    private Integer BLocallockset;

    @Column(name = "b_RemoteLockSet")
    private Integer BRemotelockset;


    @Column(name = "forcePasswordReset")
    private Boolean forcePasswordReset = true;

    @Column(name = "oneIdKey")
    private String oneIdKey = "";

    @Column(name = "oneIdEmail")
    private String oneIdEmail = "";

    @Column(name = "delegateOneIdEmail")
    private String delagateOneIdEmail = "";


    @Temporal(TemporalType.TIMESTAMP)
    private Date passwordUpdateDate;

    @Temporal(TemporalType.TIMESTAMP)
    private Date pinUpdateDate;

    @Temporal(TemporalType.TIMESTAMP)
    private Date lastUpdateDate;

    private String lastUpdateUser;

	private boolean usingMfa;

	private String mfaSecret;

    // Only SecurityDao.recordMfaAttempt may change these columns. Ordinary account
    // edits can merge a detached Security and must never restore an earlier step.
    @Column(name = "last_used_totp_step", insertable = false, updatable = false)
    private Long lastUsedTotpStep;

    @Column(name = "mfa_failure_count", insertable = false, updatable = false)
    private Integer mfaFailureCount;

    @Column(name = "mfa_last_failure_ms", insertable = false, updatable = false)
    private Long mfaLastFailureMs;

    public static final int MFA_ATTEMPT_LIMIT = 5;
    private static final long MFA_BACKOFF_MS = java.time.Duration.ofMinutes(5).toMillis();

    /**
     * Whether this counter is newer than every accepted step for this account.
     * A change of secret does not allow a second acceptance in the same step.
     * @param step matching time step, or null for no match
     * @return true only for a first or strictly advancing match
     */
    public boolean canUseTotpStep(Long step) {
        return step != null && (lastUsedTotpStep == null || step > lastUsedTotpStep);
    }

    /**
     * @param now wall clock in milliseconds since the Unix epoch
     * @return failed submissions since success or five minutes of inactivity
     */
    public int recentMfaFailures(long now) {
        if (mfaLastFailureMs == null || now - mfaLastFailureMs >= MFA_BACKOFF_MS) {
            return 0;
        }
        return java.util.Objects.requireNonNullElse(mfaFailureCount, 0);
    }


    /**
     * default constructor
     */
    public Security() {
    }

    public Security(Security security) {
        setSecurityNo(security.getSecurityNo());
        setUserName(security.getUserName());
        setPassword(security.getPassword());
        setProviderNo(security.getProviderNo());
        setPin(security.getPin());
        setBRemotelockset(security.getBRemotelockset());
        setBLocallockset(security.getBLocallockset());
        setDateExpiredate(security.getDateExpiredate());
        setBExpireset(security.getBExpireset());
        setForcePasswordReset(security.isForcePasswordReset());
    }

    /**
     * full constructor
     */
    public Security(String userName, String password, String providerNo, String pin, Integer BRemotelockset, Integer BLocallockset, Date dateExpiredate, Integer BExpireset, Boolean forcePasswordReset) {
        this.userName = userName;
        this.password = password;
        this.providerNo = providerNo;
        this.pin = pin;
        this.BRemotelockset = BRemotelockset;
        this.BLocallockset = BLocallockset;
        this.dateExpiredate = dateExpiredate;
        this.BExpireset = BExpireset;
        this.forcePasswordReset = forcePasswordReset;
    }


    @Override
    public Integer getId() {
        return id;
    }

    public Integer getSecurityNo() {
        return id;
    }

    public void setSecurityNo(Integer securityNo) {
        this.id = securityNo;
    }

    public String getUserName() {
        return userName;
    }

    public void setUserName(String userName) {
        this.userName = userName;
    }

    public String getPassword() {
        return password;
    }

    public void setPassword(String password) {
        this.password = password;
    }

    public String getProviderNo() {
        return providerNo;
    }

    public void setProviderNo(String providerNo) {
        this.providerNo = providerNo;
    }

    public String getPin() {
        return pin;
    }

    public void setPin(String pin) {
        this.pin = pin;
    }

    public Integer getBExpireset() {
        return BExpireset;
    }

    public void setBExpireset(Integer bExpireset) {
        BExpireset = bExpireset;
    }

    public Date getDateExpiredate() {
        return dateExpiredate;
    }

    public void setDateExpiredate(Date dateExpiredate) {
        this.dateExpiredate = dateExpiredate;
    }

    public Integer getBLocallockset() {
        return BLocallockset;
    }

    public void setBLocallockset(Integer bLocallockset) {
        BLocallockset = bLocallockset;
    }

    public Integer getBRemotelockset() {
        return BRemotelockset;
    }

    public void setBRemotelockset(Integer bRemotelockset) {
        BRemotelockset = bRemotelockset;
    }

    public void setId(Integer id) {
        this.id = id;
    }


    /**
     * @return true if inputed password equals password in the DB, false otherwise.
     */
	@Deprecated
    public boolean checkPassword(String inputedPassword) {
        if (password == null) return (false);
        if (inputedPassword == null) {
            throttleOnFailedLogin();
            return false;
        }

        try {
            if (PasswordHashHelper.matches(inputedPassword, password)) {
                return (true);
            }
        } catch (IllegalArgumentException e) {
            throttleOnFailedLogin();
            return false;
        }

        throttleOnFailedLogin();
        return (false);
    }

    protected void throttleOnFailedLogin() {
        try {
            // sleep to throttle anyone trying to brute force hack passwords
            Thread.sleep(250);
        } catch (InterruptedException e) {
            logger.error("Error", e);
        }
    }

    public Boolean isForcePasswordReset() {
        return forcePasswordReset;
    }

    public void setForcePasswordReset(Boolean forcePasswordReset) {
        this.forcePasswordReset = forcePasswordReset;
    }

    public Date getPasswordUpdateDate() {
        return passwordUpdateDate;
    }

    public void setPasswordUpdateDate(Date passwordUpdateDate) {
        this.passwordUpdateDate = passwordUpdateDate;
    }

    public Date getPinUpdateDate() {
        return pinUpdateDate;
    }

    public void setPinUpdateDate(Date pinUpdateDate) {
        this.pinUpdateDate = pinUpdateDate;
    }

    public Date getLastUpdateDate() {
        return lastUpdateDate;
    }

    public void setLastUpdateDate(Date lastUpdateDate) {
        this.lastUpdateDate = lastUpdateDate;
    }

    /**
     * Mirrors on this copy the transparent password-hash upgrade that
     * {@code SecurityDao#upgradePasswordHashIfUnchanged} wrote to the row: the new hash, and the
     * upgrade time in both {@code passwordUpdateDate} and {@code lastUpdateDate}.
     *
     * <p>A credential version computed from this copy later in the same sign-in (the first MFA
     * enrolment compares one against the locked row) must match the row, so the copy has to carry
     * every value the upgrade changed. Pass a whole-second time: the columns store seconds.</p>
     *
     * @param newPasswordHash the hash the row now holds
     * @param upgradedAt the time the upgrade wrote to both change-time columns
     */
    public void recordPasswordHashUpgrade(String newPasswordHash, Date upgradedAt) {
        setPassword(newPasswordHash);
        setPasswordUpdateDate(upgradedAt);
        setLastUpdateDate(upgradedAt);
    }

    public String getLastUpdateUser() {
        return lastUpdateUser;
    }

    public void setLastUpdateUser(String lastUpdateUser) {
        this.lastUpdateUser = lastUpdateUser;
    }

    public String getOneIdKey() {
        return oneIdKey;
    }

    public void setOneIdKey(String oneIdKey) {
        this.oneIdKey = oneIdKey;
    }

    public String getOneIdEmail() {
        return oneIdEmail;
    }

    public void setOneIdEmail(String oneIdEmail) {
        this.oneIdEmail = oneIdEmail;
    }

    public String getDelagateOneIdEmail() {
        return delagateOneIdEmail;
    }

    public void setDelagateOneIdEmail(String delagateOneIdEmail) {
        this.delagateOneIdEmail = delagateOneIdEmail;
    }

	public boolean isUsingMfa() {
		return usingMfa;
	}

	public void setUsingMfa(boolean mfaEnabled) {
		this.usingMfa = mfaEnabled;
	}

	public void setMfaSecret(String secret) {
		this.mfaSecret = secret;
	}

	public String getMfaSecret() {
		return this.mfaSecret;
	}

	public boolean isMfaRegistrationNeeded() {
		return this.mfaSecret == null || this.mfaSecret.isEmpty();
	}
}
