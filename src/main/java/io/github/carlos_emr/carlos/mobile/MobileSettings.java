/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.mobile;

import io.github.carlos_emr.CarlosProperties;
import org.apache.logging.log4j.LogManager;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.util.List;
import java.util.Locale;
import java.util.Properties;

/** Disabled by default. Reads explicit HTTPS clinic settings and validates startup activation. */
@Component
public class MobileSettings {
    static final String DEFAULT_CLIENT = "carlos-mobileapp";
    static final String CLIENT = DEFAULT_CLIENT;
    static final List<String> SCOPES = List.of("profile.read");
    private static final String DISABLED = "false";
    private final Properties properties;
    private volatile boolean initialized;

    /** Reads the clinic configuration. Activation also requires successful startup reconciliation. */
    @Autowired
    public MobileSettings() {
        this(CarlosProperties.getInstance());
    }

    MobileSettings(Properties properties) {
        this.properties = properties;
    }

    record Config(String clientId, String issuer, String redirect, boolean issuance) {
        Config(String issuer, String redirect, boolean issuance) {
            this(DEFAULT_CLIENT, issuer, redirect, issuance);
        }

        void requireContext(String contextPath) {
            if (!URI.create(issuer).getPath().equals(contextPath)) throw new MobileError(503, "issuer_context_mismatch");
        }

        String audience() {
            return issuer + "/mobile/v1";
        }

        /** Deterministic digest of the immutable registration contract for drift detection. */
        String configDigest() {
            return MobileProof.digest(clientId + "|" + issuer + "|" + redirect + "|" + audience()
                    + "|" + String.join(" ", SCOPES));
        }
    }

    String clientId() {
        String value = properties.getProperty("mobile.clientId", DEFAULT_CLIENT).strip();
        if (!value.matches("[A-Za-z0-9._-]{1,64}")) {
            LogManager.getLogger(MobileSettings.class).error("Invalid mobile.clientId setting");
            throw new MobileError(503, "configuration_unavailable");
        }
        return value;
    }

    boolean enabled() {
        return flag("enabled");
    }

    /** A malformed setting suspends the API. Account changes must still withdraw any live devices. */
    boolean withdrawalRequired() {
        return !DISABLED.equals(switchValue("enabled"));
    }

    void suspend() {
        initialized = false;
    }

    void initialized() {
        initialized = true;
    }

    boolean isInitialized() {
        return initialized;
    }

    Config read() {
        if (!enabled()) throw new MobileError(404, "not_found");
        if (!initialized) throw new MobileError(503, "activation_incomplete");
        return configuration();
    }

    Config configuration() {
        if (!enabled()) throw new MobileError(404, "not_found");
        try {
            String client = clientId();
            String issuer = https("issuer");
            String redirect = https("redirect");
            if (issuer.endsWith("/")) {
                throw new IllegalArgumentException();
            }
            return new Config(client, issuer, redirect, flag("issuance"));
        } catch (IllegalArgumentException e) {
            LogManager.getLogger(MobileSettings.class).error("Check mobile issuer, redirect and switches");
            throw new MobileError(503, "configuration_unavailable");
        }
    }

    private boolean flag(String name) {
        return switch (switchValue(name)) {
            case "true" -> true;
            case DISABLED -> false;
            default -> {
                LogManager.getLogger(MobileSettings.class).error("Invalid mobile.{} switch. Expected true or false", name);
                throw new MobileError(503, "configuration_unavailable");
            }
        };
    }

    private String switchValue(String name) {
        return properties.getProperty("mobile." + name, DISABLED).strip().toLowerCase(Locale.ROOT);
    }

    private String https(String name) {
        String value = properties.getProperty("mobile." + name, "");
        URI uri = URI.create(value);
        if (!"https".equals(uri.getScheme()) || uri.getHost() == null || uri.getRawUserInfo() != null
                || uri.getPort() > 65535 || uri.getPort() == 0 || !uri.normalize().equals(uri)
                || uri.getRawQuery() != null || uri.getRawFragment() != null
                || !uri.getRawPath().matches("[a-zA-Z0-9._~/-]*") || value.length() > 512) {
            throw new IllegalArgumentException();
        }
        return value;
    }
}
