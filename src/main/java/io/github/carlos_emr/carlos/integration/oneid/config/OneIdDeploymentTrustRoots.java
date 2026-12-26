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
package io.github.carlos_emr.carlos.integration.oneid.config;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import org.apache.logging.log4j.Logger;

import java.io.File;
import java.net.URI;
import java.nio.file.Path;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Optional;
import java.util.Properties;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Immutable server-owned ONE ID trust roots loaded exclusively from server configuration files
 * outside the web root (never from browser-editable database settings).
 *
 * <p>Default allowed origins permit only Ontario Health {@link OneIdEnvironment#PROD} and
 * {@link OneIdEnvironment#PST} endpoints. Non-production {@code PPE}, {@code QA}, and {@code DEV}
 * origins (or local simulator origins in automated tests) require explicit opt-in via server-owned
 * properties {@code oneid.trust.allowedOrigins} and {@code oneid.gateway.allowedOrigins}.</p>
 *
 * @since 2026-12-05
 */
public final class OneIdDeploymentTrustRoots {

    private static final Logger logger = MiscUtils.getLogger();

    /** Server property defining this CARLOS deployment's stable byte-exact identifier. */
    public static final String PROP_DEPLOYMENT_ID = "oneid.deployment.id";

    /** Comma-separated server-owned allowlist of trusted ONE ID OIDC HTTPS origins. */
    public static final String PROP_ALLOWED_OIDC_ORIGINS = "oneid.trust.allowedOrigins";

    /** Comma-separated server-owned allowlist of trusted ONE Access Provider Gateway HTTPS origins. */
    public static final String PROP_ALLOWED_GATEWAY_ORIGINS = "oneid.gateway.allowedOrigins";

    /**
     * Comma-separated server-owned allowlist of HTTPS origins a provincial viewlet may be framed
     * from. There is no default: a viewlet address arrives in the ONE ID token response and is
     * loaded in the user's browser, so nothing is framed until an operator lists its origin.
     *
     * <p>Unlike in the two lists above, a mistake here does not make ONE ID unavailable: the
     * property is optional and serves one feature. An entry that is not an HTTPS origin leaves
     * the whole list empty, so no viewlet is framed until it is corrected, and one error names
     * the property.</p>
     */
    public static final String PROP_ALLOWED_VIEWLET_ORIGINS = "oneid.viewlet.allowedOrigins";

    /** Server-owned directory outside the web root holding private signing/decryption/mTLS keystores. */
    public static final String PROP_KEYSTORE_DIR = "oneid.keystore.dir";

    /** Optional server-owned external {@code {ONEID1}} AES-256 keyring file path outside the web root. */
    public static final String PROP_KEYRING_FILE = "oneid.keyring.file";

    /** Server-owned allowed base directory containing {@code oneid.keyring.file} when set. */
    public static final String PROP_KEYRING_DIR = "oneid.keyring.dir";

    /** Server-owned canonical public HTTPS origin/base URL of this CARLOS EMR deployment. */
    public static final String PROP_PUBLIC_BASE_URL = "oneid.public.baseUrl";

    /** Server-owned flag confirming CARLOS runs on a dedicated HTTPS origin (RFC 6265 §8.5). */
    public static final String PROP_DEDICATED_ORIGIN_CONFIRMED = "oneid.public.dedicatedOriginConfirmed";

    /** Default OIDC broker origins: PROD and PST only. */
    public static final Set<String> DEFAULT_OIDC_ORIGINS = Set.of(
            OneIdEnvironment.PROD.getOidcOrigin(),
            OneIdEnvironment.PST.getOidcOrigin()
    );

    /** Default ONE Access Provider Gateway origins: PROD and PST only, each under both of its names. */
    public static final Set<String> DEFAULT_GATEWAY_ORIGINS =
            Stream.of(OneIdEnvironment.PROD, OneIdEnvironment.PST)
                    .flatMap(environment -> environment.getGatewayOrigins().stream())
                    .collect(Collectors.toUnmodifiableSet());

    private final String deploymentId;
    private final Set<String> allowedOidcOrigins;
    private final Set<String> allowedGatewayOrigins;
    private final Set<String> allowedViewletOrigins;
    private final Path keystoreDir;
    private final Path keyringDir;
    private final String keyringFilePath;
    private final String canonicalPublicBaseUrl;
    private final boolean dedicatedOriginConfirmed;

    /**
     * Constructs immutable trust roots from explicitly supplied values.
     *
     * @param deploymentId             String stable deployment id
     * @param allowedOidcOrigins       Set&lt;String&gt; normalized HTTPS OIDC origins
     * @param allowedGatewayOrigins    Set&lt;String&gt; normalized HTTPS gateway origins
     * @param keystoreDir              Path optional server-owned keystore directory
     * @param keyringDir               Path optional server-owned keyring directory
     * @param keyringFilePath          String optional external keyring file path
     * @param canonicalPublicBaseUrl   String optional canonical HTTPS base URL of this CARLOS deployment
     * @param dedicatedOriginConfirmed boolean true if operator confirmed RFC 6265 §8.5 dedicated HTTPS origin
     */
    public OneIdDeploymentTrustRoots(
            String deploymentId,
            Set<String> allowedOidcOrigins,
            Set<String> allowedGatewayOrigins,
            Path keystoreDir,
            Path keyringDir,
            String keyringFilePath,
            String canonicalPublicBaseUrl,
            boolean dedicatedOriginConfirmed) {
        this(deploymentId, allowedOidcOrigins, allowedGatewayOrigins, Set.of(), keystoreDir, keyringDir,
                keyringFilePath, canonicalPublicBaseUrl, dedicatedOriginConfirmed);
    }

    /**
     * Constructs immutable trust roots, including the origins a provincial viewlet may be framed
     * from.
     *
     * @param deploymentId             String stable deployment id
     * @param allowedOidcOrigins       Set&lt;String&gt; normalized HTTPS OIDC origins
     * @param allowedGatewayOrigins    Set&lt;String&gt; normalized HTTPS gateway origins
     * @param allowedViewletOrigins    Set&lt;String&gt; normalized HTTPS viewlet origins; empty allows none
     * @param keystoreDir              Path optional server-owned keystore directory
     * @param keyringDir               Path optional server-owned keyring directory
     * @param keyringFilePath          String optional external keyring file path
     * @param canonicalPublicBaseUrl   String optional canonical HTTPS base URL of this CARLOS deployment
     * @param dedicatedOriginConfirmed boolean true if operator confirmed RFC 6265 §8.5 dedicated HTTPS origin
     */
    public OneIdDeploymentTrustRoots(
            String deploymentId,
            Set<String> allowedOidcOrigins,
            Set<String> allowedGatewayOrigins,
            Set<String> allowedViewletOrigins,
            Path keystoreDir,
            Path keyringDir,
            String keyringFilePath,
            String canonicalPublicBaseUrl,
            boolean dedicatedOriginConfirmed) {
        if (deploymentId == null || deploymentId.isBlank()) {
            throw new IllegalArgumentException("deploymentId must not be blank");
        }
        this.deploymentId = deploymentId.trim();
        this.allowedOidcOrigins = normalizeOriginSet(allowedOidcOrigins);
        this.allowedGatewayOrigins = normalizeOriginSet(allowedGatewayOrigins);
        this.allowedViewletOrigins = normalizeOriginSet(allowedViewletOrigins);
        this.keystoreDir = keystoreDir;
        this.keyringDir = keyringDir;
        this.keyringFilePath = blankToNull(keyringFilePath);
        this.canonicalPublicBaseUrl = blankToNull(canonicalPublicBaseUrl);
        this.dedicatedOriginConfirmed = dedicatedOriginConfirmed;
    }

    /**
     * Reads trust roots from {@link CarlosProperties}.
     *
     * @return OneIdDeploymentTrustRoots immutable server trust roots
     */
    public static OneIdDeploymentTrustRoots fromCarlosProperties() {
        return fromProperties(CarlosProperties.getInstance());
    }

    /**
     * Reads only which deployment this is, for work that ends access and contacts nobody: no origin
     * is trusted, and no key is known. It cannot fail on the other settings.
     *
     * @return OneIdDeploymentTrustRoots trust roots that hold nothing but the deployment id
     */
    public static OneIdDeploymentTrustRoots deploymentIdOnlyFromCarlosProperties() {
        return new OneIdDeploymentTrustRoots(deploymentId(CarlosProperties.getInstance()),
                Set.of(), Set.of(), null, null, null, null, false);
    }

    private static String deploymentId(Properties props) {
        String configured = blankToNull(props.getProperty(PROP_DEPLOYMENT_ID));
        return configured != null ? configured : "default";
    }

    /**
     * Reads trust roots from server-owned {@link Properties}.
     *
     * @param properties Properties loaded from {@code carlos.properties} or server configuration
     * @return OneIdDeploymentTrustRoots immutable server trust roots
     * @throws OneIdSettingException if a list of ONE ID or gateway origins holds a wrong entry
     */
    public static OneIdDeploymentTrustRoots fromProperties(Properties properties) {
        Properties props = properties != null ? properties : new Properties();
        Set<String> oidcOrigins = parsePinnedOrigins(props, PROP_ALLOWED_OIDC_ORIGINS, DEFAULT_OIDC_ORIGINS);
        Set<String> gatewayOrigins = parsePinnedOrigins(
                props, PROP_ALLOWED_GATEWAY_ORIGINS, DEFAULT_GATEWAY_ORIGINS);
        Set<String> viewletOrigins = parseViewletOrigins(props.getProperty(PROP_ALLOWED_VIEWLET_ORIGINS));

        String ksDirRaw = blankToNull(props.getProperty(PROP_KEYSTORE_DIR));
        Path ksDir = ksDirRaw != null ? Path.of(ksDirRaw) : null;

        String krDirRaw = blankToNull(props.getProperty(PROP_KEYRING_DIR));
        Path krDir = krDirRaw != null ? Path.of(krDirRaw) : ksDir;

        String krFile = blankToNull(props.getProperty(PROP_KEYRING_FILE));
        String publicBase = blankToNull(props.getProperty(PROP_PUBLIC_BASE_URL));
        boolean dedicated = Boolean.parseBoolean(props.getProperty(PROP_DEDICATED_ORIGIN_CONFIRMED, "false"));

        return new OneIdDeploymentTrustRoots(
                deploymentId(props), oidcOrigins, gatewayOrigins, viewletOrigins,
                ksDir, krDir, krFile, publicBase, dedicated);
    }

    /**
     * Normalizes an HTTPS URL to its canonical origin ({@code https://host[:non-default-port]}).
     * Rejects non-HTTPS schemes, credentials, missing hosts, or malformed URIs.
     *
     * @param url String candidate URL or origin
     * @return String canonical lowercase HTTPS origin
     * @throws IllegalArgumentException if the URL is not a valid HTTPS URL
     */
    public static String extractCanonicalHttpsOrigin(String url) {
        if (url == null || url.isBlank()) {
            throw new IllegalArgumentException("HTTPS URL must not be blank");
        }
        URI uri;
        try {
            uri = URI.create(url.trim());
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Malformed HTTPS URL", e);
        }
        String scheme = uri.getScheme();
        if (scheme == null || !"https".equals(scheme.toLowerCase(Locale.ROOT))) {
            throw new IllegalArgumentException("URL must use https scheme");
        }
        if (uri.getRawUserInfo() != null) {
            throw new IllegalArgumentException("URL must not contain userinfo credentials");
        }
        String host = uri.getHost();
        if (host == null || host.isBlank()) {
            throw new IllegalArgumentException("HTTPS URL must specify a host");
        }
        int port = uri.getPort();
        String lowerHost = host.toLowerCase(Locale.ROOT);
        if (port == -1 || port == 443) {
            return "https://" + lowerHost;
        }
        return "https://" + lowerHost + ":" + port;
    }

    /**
     * Tells whether a text is an HTTPS address that ends after its host and port. One closing slash is
     * allowed.
     *
     * @param url String address to look at, may be {@code null}
     * @return boolean {@code false} when it holds a path, query or fragment, or is no HTTPS address
     */
    public static boolean isHttpsOrigin(String url) {
        try {
            extractCanonicalHttpsOrigin(url);
        } catch (IllegalArgumentException e) {
            return false;
        }
        URI uri = URI.create(url.trim());
        String path = uri.getRawPath();
        return (path == null || path.isEmpty() || "/".equals(path))
                && uri.getRawQuery() == null && uri.getRawFragment() == null;
    }

    /**
     * Checks whether the supplied URL's canonical HTTPS origin is in {@link #getAllowedOidcOrigins()}.
     *
     * @param url String candidate ONE ID OIDC endpoint URL
     * @return boolean {@code true} if the URL is HTTPS and its origin is explicitly pinned
     */
    public boolean isAllowedOidcUrl(String url) {
        try {
            return allowedOidcOrigins.contains(extractCanonicalHttpsOrigin(url));
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    /**
     * Checks whether the supplied URL's canonical HTTPS origin is in {@link #getAllowedGatewayOrigins()}.
     *
     * @param url String candidate ONE Access Provider Gateway URL
     * @return boolean {@code true} if the URL is HTTPS and its origin is explicitly pinned
     */
    public boolean isAllowedGatewayUrl(String url) {
        try {
            return allowedGatewayOrigins.contains(extractCanonicalHttpsOrigin(url));
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    /**
     * Checks whether the supplied URL's canonical HTTPS origin is in {@link #getAllowedViewletOrigins()}.
     *
     * <p>The allowlist is empty unless an operator sets {@link #PROP_ALLOWED_VIEWLET_ORIGINS}, so
     * this answers {@code false} for every URL on a deployment that has not listed any.</p>
     *
     * @param url String candidate viewlet URL, as received in a ONE ID token response
     * @return boolean {@code true} if the URL is HTTPS and its origin is explicitly listed
     */
    public boolean isAllowedViewletUrl(String url) {
        try {
            return allowedViewletOrigins.contains(extractCanonicalHttpsOrigin(url));
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    /**
     * Validates a keystore file path inside {@link #getKeystoreDir()} using {@link PathValidationUtils}.
     *
     * @param keystoreFileNameOrPath String keystore path or filename within the server keystore directory
     * @return File validated existing keystore file
     * @throws SecurityException if keystore directory is unset or path escapes the allowed directory
     */
    public File resolveValidatedKeystoreFile(String keystoreFileNameOrPath) {
        if (keystoreDir == null) {
            throw new SecurityException("Server-owned oneid.keystore.dir is not configured");
        }
        if (keystoreFileNameOrPath == null || keystoreFileNameOrPath.isBlank()) {
            throw new SecurityException("Keystore path must not be blank");
        }
        Path candidate = Path.of(keystoreFileNameOrPath.trim());
        File target = candidate.isAbsolute()
                ? candidate.toFile()
                : keystoreDir.resolve(candidate).toFile();
        return PathValidationUtils.validateExistingPath(target, keystoreDir.toFile());
    }

    /**
     * Returns this deployment's byte-exact identifier.
     *
     * @return String deployment identifier
     */
    public String getDeploymentId() {
        return deploymentId;
    }

    /**
     * Returns the immutable allowlist of trusted ONE ID OIDC origins.
     *
     * @return Set&lt;String&gt; allowed HTTPS OIDC origins
     */
    public Set<String> getAllowedOidcOrigins() {
        return allowedOidcOrigins;
    }

    /**
     * Returns the immutable allowlist of trusted ONE Access Provider Gateway origins.
     *
     * @return Set&lt;String&gt; allowed HTTPS gateway origins
     */
    public Set<String> getAllowedGatewayOrigins() {
        return allowedGatewayOrigins;
    }

    /**
     * Returns the immutable allowlist of origins a provincial viewlet may be framed from.
     *
     * @return Set&lt;String&gt; allowed HTTPS viewlet origins; empty when none is configured
     */
    public Set<String> getAllowedViewletOrigins() {
        return allowedViewletOrigins;
    }

    /**
     * Returns the server-owned keystore directory outside the web root, if configured.
     *
     * @return Optional&lt;Path&gt; keystore directory
     */
    public Optional<Path> getKeystoreDir() {
        return Optional.ofNullable(keystoreDir);
    }

    /**
     * Returns the server-owned keyring directory outside the web root, if configured.
     *
     * @return Optional&lt;Path&gt; keyring directory
     */
    public Optional<Path> getKeyringDir() {
        return Optional.ofNullable(keyringDir);
    }

    /**
     * Returns the optional external {@code {ONEID1}} keyring file path.
     *
     * @return Optional&lt;String&gt; external keyring file path
     */
    public Optional<String> getKeyringFilePath() {
        return Optional.ofNullable(keyringFilePath);
    }

    /**
     * Returns the canonical public HTTPS base URL configured for this CARLOS EMR deployment.
     *
     * @return Optional&lt;String&gt; canonical public base URL
     */
    public Optional<String> getCanonicalPublicBaseUrl() {
        return Optional.ofNullable(canonicalPublicBaseUrl);
    }

    /**
     * Returns whether the operator confirmed a dedicated HTTPS origin per RFC 6265 §8.5.
     *
     * @return boolean dedicated origin confirmation flag
     */
    public boolean isDedicatedOriginConfirmed() {
        return dedicatedOriginConfirmed;
    }

    private static Set<String> parseOriginList(String raw, Set<String> defaultOrigins) {
        if (raw == null || raw.isBlank()) {
            return defaultOrigins;
        }
        Set<String> parsed = new LinkedHashSet<>();
        for (String token : raw.split(",")) {
            String trimmed = token.trim();
            if (!trimmed.isEmpty()) {
                parsed.add(extractCanonicalHttpsOrigin(trimmed));
            }
        }
        return Collections.unmodifiableSet(parsed);
    }

    /** A wrong entry is an error, never a reason to trust the default origins instead. */
    private static Set<String> parsePinnedOrigins(Properties props, String setting, Set<String> defaultOrigins) {
        try {
            return parseOriginList(props.getProperty(setting), defaultOrigins);
        } catch (IllegalArgumentException malformed) {
            throw new OneIdSettingException(setting, malformed);
        }
    }

    /**
     * Reads the viewlet allowlist so that a mistake in it does not make ONE ID unavailable.
     * The log line names the property and the kind of mistake, never the value.
     */
    private static Set<String> parseViewletOrigins(String raw) {
        try {
            return parseOriginList(raw, Set.of());
        } catch (IllegalArgumentException malformed) {
            logger.error("{} holds an entry that is not an HTTPS origin ({}). "
                    + "No viewlet origin is allowed until it is corrected.",
                    PROP_ALLOWED_VIEWLET_ORIGINS, malformed.getMessage());
            return Set.of();
        }
    }

    private static Set<String> normalizeOriginSet(Set<String> origins) {
        if (origins == null || origins.isEmpty()) {
            return Set.of();
        }
        Set<String> normalized = new LinkedHashSet<>();
        for (String origin : origins) {
            normalized.add(extractCanonicalHttpsOrigin(origin));
        }
        return Collections.unmodifiableSet(normalized);
    }

    private static String blankToNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }
}
