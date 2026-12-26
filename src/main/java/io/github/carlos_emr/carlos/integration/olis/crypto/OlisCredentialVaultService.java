/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; version 3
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
package io.github.carlos_emr.carlos.integration.olis.crypto;

import io.github.carlos_emr.carlos.integration.olis.config.OlisFeatureAvailability;
import io.github.carlos_emr.carlos.integration.olis.config.OlisPrivileges;
import io.github.carlos_emr.carlos.integration.olis.config.OlisValidationException;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisConfigDao;
import io.github.carlos_emr.carlos.integration.olis.model.OlisConfig;
import io.github.carlos_emr.carlos.integration.olis.soap.OlisSoapEndpointValidator;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdProfileRuntimeLoader;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.EncryptionUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.security.Key;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.security.PrivateKey;
import java.security.cert.Certificate;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.time.Clock;
import java.time.Instant;
import java.util.Arrays;
import java.util.Base64;
import java.util.Collection;
import java.util.Enumeration;
import java.util.Objects;
import java.util.function.BooleanSupplier;
import java.util.regex.Pattern;
import org.springframework.transaction.annotation.Transactional;

/**
 * Encrypted credential vault service for OntarioMD OLIS configuration and cryptographic materials.
 *
 * <p>Enforces {@code _admin.olis} ({@code r} for status reads, {@code w} for saves), encrypts
 * mTLS client keystores, message signing keystores, keystore passwords, and optional custom
 * client secrets at rest using {@link EncryptionUtils#encrypt(String)} (AES-GCM), validates all
 * keystores and truststore PEM certificates strictly in memory, and validates fail-closed before
 * allowing {@code enabled = true}.</p>
 *
 * <p>While {@link OlisFeatureAvailability#isHl7TransportOffered()} says that the HL7 connection and
 * polling are not offered, a stored HL7 switch counts as off, a save stores it as off and leaves the
 * other HL7 and polling values as they are, and the SOAP credentials are not handed out.</p>
 *
 * @since 2026-12-20
 */
public class OlisCredentialVaultService {

    private static final String ENCRYPTED_PREFIX = "{ENC}";
    private static final Pattern SERVICE_CODE_PATTERN = Pattern.compile("^[A-Za-z0-9_-]{1,32}$");
    private static final int MIN_POLL_INTERVAL_MINUTES = 1;
    private static final int MAX_POLL_INTERVAL_MINUTES = 1440;
    private static final int MIN_TIMEOUT_SECONDS = 1;
    private static final int MAX_CONNECT_TIMEOUT_SECONDS = 60;
    private static final int MAX_READ_TIMEOUT_SECONDS = 120;
    private static final int MIN_MAX_RESPONSE_BYTES = 65_536;
    private static final int HARD_MAX_SOAP_RESPONSE_BYTES = 25 * 1024 * 1024;
    private static final int MIN_OUTAGE_THRESHOLD = 1;
    private static final int MAX_OUTAGE_THRESHOLD = 100;

    private final OlisConfigDao configDao;
    private final SecurityInfoManager securityInfoManager;
    private final OlisFeatureAvailability featureAvailability;
    private final BooleanSupplier oneIdProfileAvailableSupplier;
    private final Clock clock;

    /**
     * Constructs the credential vault service with a ONE ID profile loader availability check.
     *
     * @param configDao           OlisConfigDao singleton configuration DAO
     * @param securityInfoManager SecurityInfoManager RBAC evaluator
     * @param featureAvailability OlisFeatureAvailability says whether the HL7 transport is offered
     * @param oneIdProfileLoader  OneIdProfileRuntimeLoader optional ONE ID active-profile loader
     * @param clock               Clock UTC clock
     */
    public OlisCredentialVaultService(
            OlisConfigDao configDao,
            SecurityInfoManager securityInfoManager,
            OlisFeatureAvailability featureAvailability,
            OneIdProfileRuntimeLoader oneIdProfileLoader,
            Clock clock) {
        this(
                configDao,
                securityInfoManager,
                featureAvailability,
                oneIdProfileLoader == null
                        ? () -> false
                        : () -> oneIdProfileLoader.loadActiveProfile().isPresent(),
                clock);
    }

    /**
     * Constructs the credential vault service with an explicit ONE ID readiness supplier.
     *
     * @param configDao                     OlisConfigDao singleton configuration DAO
     * @param securityInfoManager           SecurityInfoManager RBAC evaluator
     * @param featureAvailability           OlisFeatureAvailability says whether the HL7 transport is offered
     * @param oneIdProfileAvailableSupplier BooleanSupplier returning {@code true} when ONE ID is active
     * @param clock                         Clock UTC clock
     */
    public OlisCredentialVaultService(
            OlisConfigDao configDao,
            SecurityInfoManager securityInfoManager,
            OlisFeatureAvailability featureAvailability,
            BooleanSupplier oneIdProfileAvailableSupplier,
            Clock clock) {
        this.configDao = Objects.requireNonNull(configDao, "configDao");
        this.securityInfoManager = Objects.requireNonNull(securityInfoManager, "securityInfoManager");
        this.featureAvailability = Objects.requireNonNull(featureAvailability, "featureAvailability");
        this.oneIdProfileAvailableSupplier = Objects.requireNonNull(
                oneIdProfileAvailableSupplier, "oneIdProfileAvailableSupplier");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    /**
     * Returns a non-secret operational status snapshot of the OLIS configuration.
     *
     * @return OlisVaultStatus status view containing zero plaintext or encrypted secrets
     */
    @Transactional(readOnly = true)
    public OlisVaultStatus getStatus() {
        return getStatusInternal();
    }

    /**
     * Returns a non-secret operational status snapshot after enforcing {@code _admin.olis r}.
     *
     * @param loggedInInfo LoggedInInfo authenticated administrator context
     * @return OlisVaultStatus non-secret status view
     * @throws SecurityException if the caller lacks {@code _admin.olis r}
     */
    @Transactional(readOnly = true)
    public OlisVaultStatus getStatus(LoggedInInfo loggedInInfo) {
        requireAdminPrivilege(loggedInInfo, "r");
        return getStatusInternal();
    }

    private OlisVaultStatus getStatusInternal() {
        OlisConfig config = configDao.findSingleton().orElseGet(OlisConfig::new);
        return toVaultStatus(config);
    }

    /**
     * Validates, encrypts, and persists updated OLIS configuration and vault credentials after
     * enforcing {@code _admin.olis w}.
     *
     * @param loggedInInfo LoggedInInfo authenticated administrator context
     * @param request      OlisConfigUpdateRequest update payload
     * @return OlisVaultStatus updated non-secret status view
     * @throws SecurityException            if caller lacks {@code _admin.olis w}
     * @throws OlisCredentialVaultException if validation, keystore loading, or encryption fails
     */
    @Transactional
    public OlisVaultStatus saveConfig(LoggedInInfo loggedInInfo, OlisConfigUpdateRequest request) {
        requireAdminPrivilege(loggedInInfo, "w");
        String actor = loggedInInfo.getLoggedInProviderNo();
        OlisVaultStatus saved = saveConfigInternal(request, actor);
        LogAction.addLogSynchronous(
                loggedInInfo,
                "olis.config.save",
                "enabled=" + saved.enabled()
                        + ",fhirEnabled=" + saved.fhirEnabled()
                        + ",hl7SoapEnabled=" + saved.hl7SoapEnabled());
        return saved;
    }

    /**
     * Persists validated, encrypted OLIS configuration for authorized internal workflows and tests.
     *
     * @param request OlisConfigUpdateRequest update payload
     * @param actor   String audit provider number or operator tag
     * @return OlisVaultStatus updated non-secret status view
     * @throws OlisCredentialVaultException if any validation or encryption requirement fails
     */
    OlisVaultStatus saveConfigInternal(OlisConfigUpdateRequest request, String actor) {
        if (request == null) {
            throw new OlisCredentialVaultException("OLIS configuration update request must not be null");
        }
        boolean hl7Offered = featureAvailability.isHl7TransportOffered();
        validateSettings(request);
        if (hl7Offered) {
            validateHl7AndPollingSettings(request);
        }

        Instant now = clock.instant();
        OlisConfig config = configDao.findSingletonForUpdate().orElseGet(OlisConfig::new);
        config.setId(OlisConfig.SINGLETON_ID);

        config.setFhirEnabled(request.isFhirEnabled());
        config.setHl7SoapEnabled(hl7Offered && request.isHl7SoapEnabled());
        config.setFhirServiceCode(defaultIfBlank(request.getFhirServiceCode(), OlisConfig.DEFAULT_FHIR_SERVICE_CODE));
        config.setFhirEndpointPath(defaultIfBlank(request.getFhirEndpointPath(), OlisConfig.DEFAULT_FHIR_ENDPOINT_PATH));
        config.setConnectTimeoutSeconds(request.getConnectTimeoutSeconds());
        config.setReadTimeoutSeconds(request.getReadTimeoutSeconds());
        config.setPcoiToolbarKey(defaultIfBlank(request.getPcoiToolbarKey(), OlisConfig.DEFAULT_PCOI_TOOLBAR_KEY));
        config.setFhirIssuerToolbarKey(
                defaultIfBlank(request.getFhirIssuerToolbarKey(), OlisConfig.DEFAULT_FHIR_ISSUER_TOOLBAR_KEY));

        if (hl7Offered) {
            applyHl7AndPollingSettings(config, request);
        }

        if (request.isClearCustomClientSecret()) {
            config.setEncryptedClientSecret(null);
        } else if (hasText(request.getCustomClientSecret())) {
            config.setEncryptedClientSecret(encryptSecret(request.getCustomClientSecret(), "custom client secret"));
        }

        if (request.isEnabled()) {
            validateReadyToEnable(config);
        }
        config.setEnabled(request.isEnabled());
        config.setLastUpdateUser(trimToNull(actor));
        config.setLastUpdateDate(now);

        OlisConfig persisted = configDao.saveOrUpdate(config);
        return toVaultStatus(persisted);
    }

    /** Takes over the values that only the HL7/SOAP transport and polling use. */
    private void applyHl7AndPollingSettings(OlisConfig config, OlisConfigUpdateRequest request) {
        config.setSoapEndpointUrl(trimToNull(request.getSoapEndpointUrl()));
        config.setSendingApplication(trimToNull(request.getSendingApplication()));
        config.setSendingFacility(trimToNull(request.getSendingFacility()));
        config.setHicId(trimToNull(request.getHicId()));
        config.setHicName(trimToNull(request.getHicName()));
        config.setPollIntervalMinutes(request.getPollIntervalMinutes());
        config.setMaxResponseBytes(request.getMaxResponseBytes());
        config.setOutageAlertThreshold(request.getOutageAlertThreshold());

        if (hasText(request.getTruststorePem())) {
            String trimmedPem = request.getTruststorePem().trim();
            validateTruststorePem(trimmedPem);
            config.setTruststorePem(trimmedPem);
        }

        updateKeystorePair(
                request.getMtlsKeystoreBase64(),
                request.getMtlsPassword(),
                config.getEncryptedMtlsKeystore(),
                config.getEncryptedMtlsPassword(),
                "mTLS keystore",
                config::setEncryptedMtlsKeystore,
                config::setEncryptedMtlsPassword);

        updateKeystorePair(
                request.getWssKeystoreBase64(),
                request.getWssPassword(),
                config.getEncryptedWssKeystore(),
                config.getEncryptedWssPassword(),
                "message signing keystore",
                config::setEncryptedWssKeystore,
                config::setEncryptedWssPassword);
    }

    /**
     * Loads and decrypts the active OLIS HL7 SOAP credential bundle strictly for transport
     * execution. Fails closed if the HL7 transport is not offered, configuration is absent, HL7 SOAP
     * is disabled, or any secret column is missing or stored unencrypted.
     *
     * @return OlisDecryptedSoapCredentials short-lived auto-closeable credential bundle
     * @throws OlisCredentialVaultException if credentials are unavailable or invalid
     */
    @Transactional(readOnly = true)
    public OlisDecryptedSoapCredentials loadDecryptedSoapCredentials() {
        // Every HL7 message needs these credentials first, so this also stops a caller that did not ask.
        if (!featureAvailability.isHl7TransportOffered()) {
            throw new OlisCredentialVaultException("OLIS HL7 SOAP transport is not offered in this release");
        }
        OlisConfig config = configDao.findSingleton()
                .orElseThrow(() -> new OlisCredentialVaultException("OLIS configuration row is missing"));
        if (!config.isEnabled() || !config.isHl7SoapEnabled()) {
            throw new OlisCredentialVaultException("OLIS HL7 SOAP transport is disabled");
        }
        validateHl7SoapReady(config);

        String mtlsBase64 = decryptRequiredEncryptedSecret(config.getEncryptedMtlsKeystore(), "mTLS keystore");
        String mtlsPass = decryptRequiredEncryptedSecret(config.getEncryptedMtlsPassword(), "mTLS keystore password");
        String wssBase64 = decryptRequiredEncryptedSecret(config.getEncryptedWssKeystore(), "message signing keystore");
        String wssPass = decryptRequiredEncryptedSecret(
                config.getEncryptedWssPassword(), "message signing keystore password");

        byte[] mtlsBytes = decodeBase64Strict(mtlsBase64, "mTLS keystore");
        byte[] wssBytes = decodeBase64Strict(wssBase64, "message signing keystore");
        char[] mtlsChars = mtlsPass.toCharArray();
        char[] wssChars = wssPass.toCharArray();
        try {
            return new OlisDecryptedSoapCredentials( // NOSONAR java:S2093 - ownership of AutoCloseable credentials transfers to caller
                    config.getSoapEndpointUrl(),
                    config.getSendingApplication(),
                    config.getSendingFacility(),
                    config.getHicId(),
                    config.getHicName(),
                    config.getConnectTimeoutSeconds(),
                    config.getReadTimeoutSeconds(),
                    config.getMaxResponseBytes(),
                    mtlsBytes,
                    mtlsChars,
                    wssBytes,
                    wssChars,
                    config.getTruststorePem());
        } finally {
            Arrays.fill(mtlsBytes, (byte) 0);
            Arrays.fill(wssBytes, (byte) 0);
            Arrays.fill(mtlsChars, '\0');
            Arrays.fill(wssChars, '\0');
        }
    }

    /**
     * Verifies a candidate custom client secret against the stored encrypted secret using
     * constant-time {@link MessageDigest#isEqual(byte[], byte[])}.
     *
     * @param candidateSecret String candidate secret to verify
     * @return boolean {@code true} iff a secret is configured and matches in constant time
     */
    @Transactional(readOnly = true)
    public boolean verifyCustomClientSecret(String candidateSecret) {
        if (!hasText(candidateSecret)) {
            return false;
        }
        OlisConfig config = configDao.findSingleton().orElse(null);
        if (config == null || !hasText(config.getEncryptedClientSecret())) {
            return false;
        }
        String stored = decryptRequiredEncryptedSecret(config.getEncryptedClientSecret(), "custom client secret");
        byte[] expectedBytes = stored.getBytes(StandardCharsets.UTF_8);
        byte[] actualBytes = candidateSecret.getBytes(StandardCharsets.UTF_8);
        try {
            return MessageDigest.isEqual(expectedBytes, actualBytes);
        } finally {
            Arrays.fill(expectedBytes, (byte) 0);
            Arrays.fill(actualBytes, (byte) 0);
        }
    }

    /**
     * Loads a PKCS#12 or JKS keystore from memory and validates that it holds a usable private key
     * entry and X.509 certificate.
     *
     * @param keystoreBytes byte[] decoded keystore binary
     * @param password      char[] keystore password
     * @param label         String non-secret label for diagnostics
     * @return KeyStoreMetadata extracted non-secret certificate subject DN and expiry instant
     * @throws OlisCredentialVaultException if the keystore cannot be parsed or lacks a private key
     */
    public static KeyStoreMetadata loadAndValidateKeyStore(byte[] keystoreBytes, char[] password, String label) {
        KeyStore ks = loadKeyStoreInMemory(keystoreBytes, password, label);
        try {
            Enumeration<String> aliases = ks.aliases();
            while (aliases.hasMoreElements()) {
                String alias = aliases.nextElement();
                if (ks.isKeyEntry(alias)) {
                    Key key = ks.getKey(alias, password);
                    Certificate cert = ks.getCertificate(alias);
                    if (key instanceof PrivateKey && cert instanceof X509Certificate x509) {
                        return new KeyStoreMetadata(
                                alias,
                                x509.getSubjectX500Principal().getName(),
                                x509.getNotAfter() == null ? null : x509.getNotAfter().toInstant());
                    }
                }
            }
            throw new OlisCredentialVaultException(
                    "OLIS " + label + " does not contain a private key with an X.509 certificate");
        } catch (OlisCredentialVaultException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new OlisCredentialVaultException("Failed to inspect OLIS " + label, ex);
        }
    }

    /**
     * Loads a PKCS#12 or JKS keystore strictly in memory.
     *
     * @param keystoreBytes byte[] keystore bytes
     * @param password      char[] keystore password
     * @param label         String non-secret label
     * @return KeyStore loaded keystore
     */
    public static KeyStore loadKeyStoreInMemory(byte[] keystoreBytes, char[] password, String label) {
        if (keystoreBytes == null || keystoreBytes.length == 0) {
            throw new OlisCredentialVaultException("OLIS " + label + " must not be empty");
        }
        Exception lastFailure = null;
        for (String type : new String[]{"PKCS12", "JKS"}) {
            try {
                KeyStore ks = KeyStore.getInstance(type);
                ks.load(new ByteArrayInputStream(keystoreBytes), password);
                return ks;
            } catch (Exception ex) {
                lastFailure = ex;
            }
        }
        throw new OlisCredentialVaultException(
                "OLIS " + label + " could not be loaded as PKCS12 or JKS with the supplied password",
                lastFailure);
    }

    /**
     * Validates that a truststore PEM string parses into at least one X.509 CA certificate.
     *
     * @param pem String PEM certificate bundle
     * @return Collection&lt;X509Certificate&gt; parsed certificates
     * @throws OlisCredentialVaultException if the PEM is invalid or contains zero certificates
     */
    public static Collection<X509Certificate> validateTruststorePem(String pem) {
        if (!hasText(pem)) {
            throw new OlisCredentialVaultException("OLIS truststore PEM must not be blank");
        }
        try {
            CertificateFactory cf = CertificateFactory.getInstance("X.509");
            Collection<? extends Certificate> certs = cf.generateCertificates(
                    new ByteArrayInputStream(pem.getBytes(StandardCharsets.UTF_8)));
            if (certs == null || certs.isEmpty()) {
                throw new OlisCredentialVaultException("OLIS truststore PEM contains no X.509 certificates");
            }
            java.util.List<X509Certificate> x509Certs = new java.util.ArrayList<>(certs.size());
            for (Certificate cert : certs) {
                if (!(cert instanceof X509Certificate x509)) {
                    throw new OlisCredentialVaultException("OLIS truststore PEM contains non-X.509 certificate");
                }
                x509Certs.add(x509);
            }
            return x509Certs;
        } catch (OlisCredentialVaultException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new OlisCredentialVaultException("OLIS truststore PEM could not be parsed", ex);
        }
    }

    /** Non-secret certificate metadata extracted from an in-memory keystore. */
    public record KeyStoreMetadata(String alias, String subjectDn, Instant expiresAt) {
    }

    private void requireAdminPrivilege(LoggedInInfo loggedInInfo, String right) {
        if (loggedInInfo == null
                || !securityInfoManager.hasPrivilege(loggedInInfo, OlisPrivileges.ADMIN_OLIS, right, null)) {
            throw new SecurityException("missing required sec object (_admin.olis)");
        }
    }

    private void validateSettings(OlisConfigUpdateRequest request) {
        if (request.getConnectTimeoutSeconds() < MIN_TIMEOUT_SECONDS
                || request.getConnectTimeoutSeconds() > MAX_CONNECT_TIMEOUT_SECONDS) {
            throw new OlisCredentialVaultException("Connect timeout must be between 1 and 60 seconds");
        }
        if (request.getReadTimeoutSeconds() < MIN_TIMEOUT_SECONDS
                || request.getReadTimeoutSeconds() > MAX_READ_TIMEOUT_SECONDS) {
            throw new OlisCredentialVaultException("Read timeout must be between 1 and 120 seconds");
        }
        String serviceCode = defaultIfBlank(request.getFhirServiceCode(), OlisConfig.DEFAULT_FHIR_SERVICE_CODE);
        if (!SERVICE_CODE_PATTERN.matcher(serviceCode).matches()) {
            throw new OlisCredentialVaultException("FHIR serviceCode must match [A-Za-z0-9_-]{1,32}");
        }
        String endpointPath = defaultIfBlank(request.getFhirEndpointPath(), OlisConfig.DEFAULT_FHIR_ENDPOINT_PATH);
        validateRelativeFhirPath(endpointPath);
        validateMaxLength(endpointPath, 255, "FHIR endpoint path");
        validateMaxLength(request.getPcoiToolbarKey(), 64, "PCOI toolbar key");
        validateMaxLength(request.getFhirIssuerToolbarKey(), 64, "FHIR issuer toolbar key");
    }

    private static void validateHl7AndPollingSettings(OlisConfigUpdateRequest request) {
        if (request.getPollIntervalMinutes() < MIN_POLL_INTERVAL_MINUTES
                || request.getPollIntervalMinutes() > MAX_POLL_INTERVAL_MINUTES) {
            throw new OlisCredentialVaultException("Poll interval must be between 1 and 1440 minutes");
        }
        if (request.getMaxResponseBytes() < MIN_MAX_RESPONSE_BYTES
                || request.getMaxResponseBytes() > HARD_MAX_SOAP_RESPONSE_BYTES) {
            throw new OlisCredentialVaultException("Max response bytes must be between 64 KiB and 25 MiB");
        }
        if (request.getOutageAlertThreshold() < MIN_OUTAGE_THRESHOLD
                || request.getOutageAlertThreshold() > MAX_OUTAGE_THRESHOLD) {
            throw new OlisCredentialVaultException("Outage alert threshold must be between 1 and 100");
        }
        if (hasText(request.getSoapEndpointUrl())) {
            if (request.getSoapEndpointUrl().trim().length() > 512) {
                throw new OlisCredentialVaultException("SOAP endpoint URL must not exceed 512 characters");
            }
            try {
                OlisSoapEndpointValidator.validateEndpointUrl(request.getSoapEndpointUrl());
            } catch (OlisValidationException ex) {
                throw new OlisCredentialVaultException(ex.getMessage(), ex);
            }
        }
        validateMaxLength(request.getSendingApplication(), 64, "Sending application");
        validateMaxLength(request.getSendingFacility(), 64, "Sending facility");
        validateMaxLength(request.getHicId(), 64, "HIC ID");
        validateMaxLength(request.getHicName(), 128, "HIC name");
    }

    private static void validateMaxLength(String value, int maxLen, String fieldLabel) {
        if (value != null && value.trim().length() > maxLen) {
            throw new OlisCredentialVaultException(fieldLabel + " must not exceed " + maxLen + " characters");
        }
    }

    private void validateReadyToEnable(OlisConfig config) {
        if (!config.isFhirEnabled() && !config.isHl7SoapEnabled()) {
            throw new OlisCredentialVaultException(
                    "Enable at least one OLIS transport (FHIR R4 or HL7 SOAP) before activating OLIS");
        }
        if (config.isFhirEnabled()) {
            validateFhirReady(config);
        }
        if (config.isHl7SoapEnabled()) {
            validateHl7SoapReady(config);
        }
    }

    private void validateFhirReady(OlisConfig config) {
        if (!hasText(config.getFhirServiceCode())
                || !SERVICE_CODE_PATTERN.matcher(config.getFhirServiceCode().trim()).matches()) {
            throw new OlisCredentialVaultException("Valid FHIR serviceCode (e.g. OLIS) is required");
        }
        validateRelativeFhirPath(config.getFhirEndpointPath());
        if (!oneIdProfileAvailableSupplier.getAsBoolean()) {
            throw new OlisCredentialVaultException(
                    "An active Ontario ONE ID registration profile is required before enabling OLIS FHIR R4 mode");
        }
    }

    private void validateHl7SoapReady(OlisConfig config) {
        if (!hasText(config.getSoapEndpointUrl())) {
            throw new OlisCredentialVaultException(
                    "OLIS HIAL HTTPS SOAP endpoint URL is required before enabling HL7 SOAP mode");
        }
        try {
            OlisSoapEndpointValidator.validateEndpointUrl(config.getSoapEndpointUrl());
        } catch (OlisValidationException ex) {
            throw new OlisCredentialVaultException(ex.getMessage(), ex);
        }
        if (!hasText(config.getEncryptedMtlsKeystore()) || !hasText(config.getEncryptedMtlsPassword())) {
            throw new OlisCredentialVaultException(
                    "Encrypted mTLS client keystore and password are required before enabling HL7 SOAP mode");
        }
        if (!hasText(config.getEncryptedWssKeystore()) || !hasText(config.getEncryptedWssPassword())) {
            throw new OlisCredentialVaultException(
                    "Encrypted message signing keystore and password are required before enabling HL7 SOAP mode");
        }
        validateTruststorePem(config.getTruststorePem());

        validateStoredKeystorePair(
                config.getEncryptedMtlsKeystore(), config.getEncryptedMtlsPassword(), "mTLS keystore");
        validateStoredKeystorePair(
                config.getEncryptedWssKeystore(), config.getEncryptedWssPassword(), "message signing keystore");
    }

    private void updateKeystorePair(
            String newKeystoreBase64,
            String newPassword,
            String existingEncryptedKeystore,
            String existingEncryptedPassword,
            String label,
            java.util.function.Consumer<String> keystoreSetter,
            java.util.function.Consumer<String> passwordSetter) {
        boolean hasNewKs = hasText(newKeystoreBase64);
        boolean hasNewPw = hasText(newPassword);
        if (!hasNewKs && !hasNewPw) {
            return;
        }
        String effectiveBase64 = hasNewKs
                ? newKeystoreBase64.trim()
                : decryptRequiredEncryptedSecret(existingEncryptedKeystore, label);
        String effectivePassword = hasNewPw
                ? newPassword
                : decryptRequiredEncryptedSecret(existingEncryptedPassword, label + " password");

        byte[] ksBytes = decodeBase64Strict(effectiveBase64, label);
        char[] pwChars = effectivePassword.toCharArray();
        try {
            loadAndValidateKeyStore(ksBytes, pwChars, label);
        } finally {
            Arrays.fill(ksBytes, (byte) 0);
            Arrays.fill(pwChars, '\0');
        }
        if (hasNewKs) {
            keystoreSetter.accept(encryptSecret(effectiveBase64, label));
        }
        if (hasNewPw) {
            passwordSetter.accept(encryptSecret(effectivePassword, label + " password"));
        }
    }

    private void validateStoredKeystorePair(String encKeystore, String encPassword, String label) {
        String base64 = decryptRequiredEncryptedSecret(encKeystore, label);
        String password = decryptRequiredEncryptedSecret(encPassword, label + " password");
        byte[] ksBytes = decodeBase64Strict(base64, label);
        char[] pwChars = password.toCharArray();
        try {
            loadAndValidateKeyStore(ksBytes, pwChars, label);
        } finally {
            Arrays.fill(ksBytes, (byte) 0);
            Arrays.fill(pwChars, '\0');
        }
    }

    private OlisVaultStatus toVaultStatus(OlisConfig config) {
        boolean mtlsConfigured = hasText(config.getEncryptedMtlsKeystore())
                && hasText(config.getEncryptedMtlsPassword());
        boolean wssConfigured = hasText(config.getEncryptedWssKeystore())
                && hasText(config.getEncryptedWssPassword());

        KeyStoreMetadata mtlsMeta = mtlsConfigured
                ? safeExtractMetadata(config.getEncryptedMtlsKeystore(), config.getEncryptedMtlsPassword(), "mTLS")
                : null;
        KeyStoreMetadata wssMeta = wssConfigured
                ? safeExtractMetadata(config.getEncryptedWssKeystore(), config.getEncryptedWssPassword(), "WSS")
                : null;

        return new OlisVaultStatus(
                config.isEnabled(),
                config.isFhirEnabled(),
                featureAvailability.isHl7TransportOffered() && config.isHl7SoapEnabled(),
                config.getFhirServiceCode(),
                config.getFhirEndpointPath(),
                config.getSoapEndpointUrl(),
                config.getSendingApplication(),
                config.getSendingFacility(),
                config.getHicId(),
                config.getHicName(),
                config.getPollIntervalMinutes(),
                config.getConnectTimeoutSeconds(),
                config.getReadTimeoutSeconds(),
                config.getMaxResponseBytes(),
                config.getOutageAlertThreshold(),
                config.getConsecutiveFailureCount(),
                config.getPcoiToolbarKey(),
                config.getFhirIssuerToolbarKey(),
                mtlsConfigured,
                mtlsMeta != null ? mtlsMeta.subjectDn() : null,
                mtlsMeta != null ? mtlsMeta.expiresAt() : null,
                wssConfigured,
                wssMeta != null ? wssMeta.subjectDn() : null,
                wssMeta != null ? wssMeta.expiresAt() : null,
                hasText(config.getTruststorePem()),
                hasText(config.getEncryptedClientSecret()),
                config.getLastSuccessAt(),
                config.getLastFailureAt(),
                config.getLastFailureCategory());
    }

    private KeyStoreMetadata safeExtractMetadata(String encKs, String encPw, String label) {
        try {
            String base64 = decryptRequiredEncryptedSecret(encKs, label);
            String password = decryptRequiredEncryptedSecret(encPw, label + " password");
            byte[] bytes = decodeBase64Strict(base64, label);
            char[] pw = password.toCharArray();
            try {
                return loadAndValidateKeyStore(bytes, pw, label);
            } finally {
                Arrays.fill(bytes, (byte) 0);
                Arrays.fill(pw, '\0');
            }
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    private static void validateRelativeFhirPath(String path) {
        if (!hasText(path)) {
            throw new OlisCredentialVaultException("FHIR endpoint path must not be blank");
        }
        String trimmed = path.trim();
        if (!trimmed.startsWith("/") || trimmed.startsWith("//")
                || trimmed.contains("://") || trimmed.contains("..")
                || trimmed.contains("\r") || trimmed.contains("\n") || trimmed.contains("?")) {
            throw new OlisCredentialVaultException("FHIR endpoint path must be a clean relative path starting with '/'");
        }
    }

    private static byte[] decodeBase64Strict(String base64, String label) {
        try {
            return Base64.getMimeDecoder().decode(base64.trim());
        } catch (IllegalArgumentException ex) {
            throw new OlisCredentialVaultException("OLIS " + label + " is not valid Base64", ex);
        }
    }

    private static String encryptSecret(String plaintext, String label) {
        try {
            String encrypted = EncryptionUtils.encrypt(plaintext);
            if (encrypted == null || !encrypted.startsWith(ENCRYPTED_PREFIX)) {
                throw new OlisCredentialVaultException("Failed to encrypt OLIS " + label);
            }
            return encrypted;
        } catch (OlisCredentialVaultException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new OlisCredentialVaultException("Failed to encrypt OLIS " + label + " at rest", ex);
        }
    }

    private static String decryptRequiredEncryptedSecret(String ciphertext, String label) {
        if (!hasText(ciphertext)) {
            throw new OlisCredentialVaultException("OLIS " + label + " is not configured");
        }
        if (!ciphertext.startsWith(ENCRYPTED_PREFIX)) {
            throw new OlisCredentialVaultException("OLIS " + label + " is not stored in encrypted form");
        }
        try {
            String decrypted = EncryptionUtils.decrypt(ciphertext);
            if (!hasText(decrypted)) {
                throw new OlisCredentialVaultException("OLIS " + label + " decrypted to empty value");
            }
            return decrypted;
        } catch (OlisCredentialVaultException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new OlisCredentialVaultException("Failed to decrypt OLIS " + label + " from vault", ex);
        }
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static String defaultIfBlank(String value, String fallback) {
        return hasText(value) ? value.trim() : fallback;
    }
}
