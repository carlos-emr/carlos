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

import java.util.Arrays;
import java.util.Objects;

/**
 * Short-lived, auto-closeable decrypted credential bundle for outbound OLIS HL7 queries:
 * mTLS connection and PKCS#7 message signature. Zeroes sensitive key bytes and passwords on
 * {@link #close()} and redacts all secrets in {@link #toString()}.
 *
 * @since 2026-12-20
 */
public final class OlisDecryptedSoapCredentials implements AutoCloseable {

    private final String soapEndpointUrl;
    private final String sendingApplication;
    private final String sendingFacility;
    private final String hicId;
    private final String hicName;
    private final int connectTimeoutSeconds;
    private final int readTimeoutSeconds;
    private final int maxResponseBytes;
    private final byte[] mtlsKeystoreBytes;
    private final char[] mtlsPassword;
    private final byte[] wssKeystoreBytes;
    private final char[] wssPassword;
    private final String truststorePem;

    /**
     * Creates a defensive copy of the decrypted mTLS and message signing credential bundle.
     *
     * @param soapEndpointUrl       String validated HTTPS HIAL SOAP endpoint URL
     * @param sendingApplication    String HL7 MSH-3 sending application
     * @param sendingFacility       String HL7 MSH-4 sending facility
     * @param hicId                 String HIC identifier
     * @param hicName               String HIC organization name
     * @param connectTimeoutSeconds int connect timeout in seconds
     * @param readTimeoutSeconds    int read timeout in seconds
     * @param maxResponseBytes      int maximum SOAP response bytes
     * @param mtlsKeystoreBytes     byte[] decoded PKCS#12/JKS mTLS keystore bytes
     * @param mtlsPassword          char[] mTLS keystore password
     * @param wssKeystoreBytes      byte[] decoded PKCS#12/JKS message signing keystore bytes
     * @param wssPassword           char[] message signing keystore password
     * @param truststorePem         String PEM-encoded pinned CA certificates
     */
    public OlisDecryptedSoapCredentials(
            String soapEndpointUrl,
            String sendingApplication,
            String sendingFacility,
            String hicId,
            String hicName,
            int connectTimeoutSeconds,
            int readTimeoutSeconds,
            int maxResponseBytes,
            byte[] mtlsKeystoreBytes,
            char[] mtlsPassword,
            byte[] wssKeystoreBytes,
            char[] wssPassword,
            String truststorePem) {
        this.soapEndpointUrl = Objects.requireNonNull(soapEndpointUrl, "soapEndpointUrl");
        this.sendingApplication = sendingApplication;
        this.sendingFacility = sendingFacility;
        this.hicId = hicId;
        this.hicName = hicName;
        this.connectTimeoutSeconds = connectTimeoutSeconds;
        this.readTimeoutSeconds = readTimeoutSeconds;
        this.maxResponseBytes = maxResponseBytes;
        this.mtlsKeystoreBytes = Arrays.copyOf(
                Objects.requireNonNull(mtlsKeystoreBytes, "mtlsKeystoreBytes"), mtlsKeystoreBytes.length);
        this.mtlsPassword = mtlsPassword == null ? new char[0] : Arrays.copyOf(mtlsPassword, mtlsPassword.length);
        this.wssKeystoreBytes = Arrays.copyOf(
                Objects.requireNonNull(wssKeystoreBytes, "wssKeystoreBytes"), wssKeystoreBytes.length);
        this.wssPassword = wssPassword == null ? new char[0] : Arrays.copyOf(wssPassword, wssPassword.length);
        this.truststorePem = Objects.requireNonNull(truststorePem, "truststorePem");
    }

    public String getSoapEndpointUrl() {
        return soapEndpointUrl;
    }

    public String getSendingApplication() {
        return sendingApplication;
    }

    public String getSendingFacility() {
        return sendingFacility;
    }

    public String getHicId() {
        return hicId;
    }

    public String getHicName() {
        return hicName;
    }

    public int getConnectTimeoutSeconds() {
        return connectTimeoutSeconds;
    }

    public int getReadTimeoutSeconds() {
        return readTimeoutSeconds;
    }

    public int getMaxResponseBytes() {
        return maxResponseBytes;
    }

    /**
     * Returns a defensive copy of the mTLS keystore bytes.
     *
     * @return byte[] mTLS keystore bytes
     */
    public byte[] getMtlsKeystoreBytes() {
        return Arrays.copyOf(mtlsKeystoreBytes, mtlsKeystoreBytes.length);
    }

    /**
     * Returns a defensive copy of the mTLS keystore password.
     *
     * @return char[] mTLS keystore password
     */
    public char[] getMtlsPassword() {
        return Arrays.copyOf(mtlsPassword, mtlsPassword.length);
    }

    /**
     * Returns a defensive copy of the message signing keystore bytes.
     *
     * @return byte[] message signing keystore bytes
     */
    public byte[] getWssKeystoreBytes() {
        return Arrays.copyOf(wssKeystoreBytes, wssKeystoreBytes.length);
    }

    /**
     * Returns a defensive copy of the message signing keystore password.
     *
     * @return char[] message signing keystore password
     */
    public char[] getWssPassword() {
        return Arrays.copyOf(wssPassword, wssPassword.length);
    }

    public String getTruststorePem() {
        return truststorePem;
    }

    @Override
    public void close() {
        Arrays.fill(mtlsKeystoreBytes, (byte) 0);
        Arrays.fill(mtlsPassword, '\0');
        Arrays.fill(wssKeystoreBytes, (byte) 0);
        Arrays.fill(wssPassword, '\0');
    }

    @Override
    public String toString() {
        return "OlisDecryptedSoapCredentials{"
                + "soapEndpointUrl='" + soapEndpointUrl + '\''
                + ", sendingApplication='" + sendingApplication + '\''
                + ", hicId='" + hicId + '\''
                + ", mtlsKeystore=<REDACTED>, wssKeystore=<REDACTED>"
                + '}';
    }
}
