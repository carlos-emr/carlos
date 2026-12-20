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
package io.github.carlos_emr.carlos.integration.oneid.session;

import io.github.carlos_emr.carlos.commn.model.Security;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.logging.log4j.Logger;

import java.util.Arrays;
import java.util.Objects;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * Immutable input parameters for {@link PrimarySessionCompletionService#completePrimarySession}.
 *
 * <p>Shared identically by native password/MFA login ({@code Login2Action}) and Direct ONE ID
 * Login ({@code OneIdDirectLoginService}) so both flows execute the same pre-load, 3-way facility
 * resolution, atomic session activation, and compensating failure-cleanup semantics.</p>
 *
 * @since 2026-12-05
 */
public final class PrimarySessionCompletionRequest {

    private final HttpServletRequest request;
    private final HttpServletResponse response;
    private final Security security;
    private final String[] strAuth;
    private final String remoteIp;
    private final boolean mobileOptimized;
    private final String submitType;
    private final boolean ajaxResponse;
    private final boolean mfaVerified;
    private final Consumer<String> nativeAuditRecorder;
    private final OneIdPrimaryGrantCommitCallback oneIdGrantCommitCallback;
    private final Consumer<CommittedOneIdPrimaryGrant> oneIdPreActivationFailureCallback;
    private final BooleanSupplier revokedSinceAuthentication;
    private final Runnable oneIdActivationAuditRecorder;
    private final Logger diagnosticLogger;

    private PrimarySessionCompletionRequest(Builder builder) {
        this.request = Objects.requireNonNull(builder.request, "request");
        this.response = Objects.requireNonNull(builder.response, "response");
        this.security = builder.security;
        Objects.requireNonNull(builder.strAuth, "strAuth");
        if (builder.strAuth.length < 6) {
            throw new IllegalArgumentException("strAuth must contain at least 6 elements");
        }
        this.strAuth = Arrays.copyOf(builder.strAuth, builder.strAuth.length);
        this.remoteIp = builder.remoteIp;
        this.mobileOptimized = builder.mobileOptimized;
        this.submitType = builder.submitType;
        this.ajaxResponse = builder.ajaxResponse;
        this.mfaVerified = builder.mfaVerified;
        this.nativeAuditRecorder = builder.nativeAuditRecorder;
        this.oneIdGrantCommitCallback = builder.oneIdGrantCommitCallback;
        this.oneIdPreActivationFailureCallback = builder.oneIdPreActivationFailureCallback;
        this.revokedSinceAuthentication = builder.revokedSinceAuthentication;
        this.oneIdActivationAuditRecorder = builder.oneIdActivationAuditRecorder;
        this.diagnosticLogger = builder.diagnosticLogger;
    }

    /**
     * Creates a new builder for {@link PrimarySessionCompletionRequest}.
     *
     * @param request  HttpServletRequest current servlet request
     * @param response HttpServletResponse current servlet response
     * @param security Security authenticated security row (may be null in legacy test fixtures)
     * @param strAuth  String[] 6-element canonical authentication metadata array
     * @return Builder mutable builder
     */
    public static Builder builder(
            HttpServletRequest request,
            HttpServletResponse response,
            Security security,
            String[] strAuth) {
        return new Builder(request, response, security, strAuth);
    }

    public HttpServletRequest getRequest() {
        return request;
    }

    public HttpServletResponse getResponse() {
        return response;
    }

    public Security getSecurity() {
        return security;
    }

    /**
     * Returns a defensive copy of the 6-element authentication metadata array.
     *
     * @return String[] defensive copy of {@code strAuth}
     */
    public String[] getStrAuth() {
        return Arrays.copyOf(strAuth, strAuth.length);
    }

    public String getRemoteIp() {
        return remoteIp;
    }

    public boolean isMobileOptimized() {
        return mobileOptimized;
    }

    public String getSubmitType() {
        return submitType;
    }

    public boolean isAjaxResponse() {
        return ajaxResponse;
    }

    /**
     * Reports whether native CARLOS password+MFA verification succeeded in this login.
     * Direct ONE ID logins MUST keep this {@code false} so mobile OAuth2 pairing remains fail-closed.
     *
     * @return boolean {@code true} only when native staff MFA succeeded in this sign-in
     */
    public boolean isMfaVerified() {
        return mfaVerified;
    }

    public Consumer<String> getNativeAuditRecorder() {
        return nativeAuditRecorder;
    }

    public OneIdPrimaryGrantCommitCallback getOneIdGrantCommitCallback() {
        return oneIdGrantCommitCallback;
    }

    public Consumer<CommittedOneIdPrimaryGrant> getOneIdPreActivationFailureCallback() {
        return oneIdPreActivationFailureCallback;
    }

    /**
     * Returns the check for a revocation that landed after the credential check began.
     *
     * @return BooleanSupplier answering {@code true} when the account or provider was revoked since
     *         authentication started, or null when the caller has no such check
     */
    public BooleanSupplier getRevokedSinceAuthentication() {
        return revokedSinceAuthentication;
    }

    /**
     * Returns the writer of the ONE ID sign-in audit, run only once a ONE ID grant has been
     * committed and the revocation check has passed.
     *
     * @return Runnable the ONE ID sign-in audit writer, or null when the caller writes none
     */
    public Runnable getOneIdActivationAuditRecorder() {
        return oneIdActivationAuditRecorder;
    }

    public Logger getDiagnosticLogger() {
        return diagnosticLogger;
    }

    /**
     * Fluent builder for {@link PrimarySessionCompletionRequest}.
     */
    public static final class Builder {
        private final HttpServletRequest request;
        private final HttpServletResponse response;
        private final Security security;
        private final String[] strAuth;
        private String remoteIp = "";
        private boolean mobileOptimized;
        private String submitType;
        private boolean ajaxResponse;
        private boolean mfaVerified;
        private Consumer<String> nativeAuditRecorder;
        private OneIdPrimaryGrantCommitCallback oneIdGrantCommitCallback;
        private Consumer<CommittedOneIdPrimaryGrant> oneIdPreActivationFailureCallback;
        private BooleanSupplier revokedSinceAuthentication;
        private Runnable oneIdActivationAuditRecorder;
        private Logger diagnosticLogger;

        private Builder(
                HttpServletRequest request,
                HttpServletResponse response,
                Security security,
                String[] strAuth) {
            this.request = request;
            this.response = response;
            this.security = security;
            this.strAuth = strAuth;
        }

        public Builder remoteIp(String remoteIp) {
            this.remoteIp = remoteIp;
            return this;
        }

        public Builder mobileOptimized(boolean mobileOptimized) {
            this.mobileOptimized = mobileOptimized;
            return this;
        }

        public Builder submitType(String submitType) {
            this.submitType = submitType;
            return this;
        }

        public Builder ajaxResponse(boolean ajaxResponse) {
            this.ajaxResponse = ajaxResponse;
            return this;
        }

        public Builder mfaVerified(boolean mfaVerified) {
            this.mfaVerified = mfaVerified;
            return this;
        }

        public Builder nativeAuditRecorder(Consumer<String> nativeAuditRecorder) {
            this.nativeAuditRecorder = nativeAuditRecorder;
            return this;
        }

        public Builder oneIdGrantCommitCallback(OneIdPrimaryGrantCommitCallback callback) {
            this.oneIdGrantCommitCallback = callback;
            return this;
        }

        public Builder oneIdPreActivationFailureCallback(Consumer<CommittedOneIdPrimaryGrant> callback) {
            this.oneIdPreActivationFailureCallback = callback;
            return this;
        }

        /**
         * Sets the check the service runs once the new session is registered, before the sign-in
         * is audited or any facility is assigned (#6861). When it answers {@code true}, the new
         * session is unregistered and invalidated and the outcome is
         * {@link PrimarySessionCompletionOutcome.Status#REVOKED}.
         *
         * @param check BooleanSupplier revocation check, or null for none
         * @return Builder this builder
         */
        public Builder revokedSinceAuthentication(BooleanSupplier check) {
            this.revokedSinceAuthentication = check;
            return this;
        }

        /**
         * Sets the writer of the ONE ID sign-in audit. The service runs it after the revocation
         * check and beside the native sign-in audit, and only when a ONE ID grant was committed,
         * so a sign-in unwound by a revocation leaves no sign-in row. A failure in it unwinds the
         * activation like any other pre-activation failure.
         *
         * @param recorder Runnable the ONE ID sign-in audit writer, or null for none
         * @return Builder this builder
         */
        public Builder oneIdActivationAuditRecorder(Runnable recorder) {
            this.oneIdActivationAuditRecorder = recorder;
            return this;
        }

        public Builder diagnosticLogger(Logger diagnosticLogger) {
            this.diagnosticLogger = diagnosticLogger;
            return this;
        }

        public PrimarySessionCompletionRequest build() {
            return new PrimarySessionCompletionRequest(this);
        }
    }
}
