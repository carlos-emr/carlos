/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.patientportal.scan;

import io.github.carlos_emr.carlos.integration.patientportal.PatientPortalConfigurationException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.SocketAddress;
import java.net.UnixDomainSocketAddress;
import java.net.UnknownHostException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.function.Function;

/**
 * Chooses the virus scanner for myCarlos send from CARLOS's settings (issue #282).
 *
 * <ul>
 *   <li>{@value #SCANNER_KEY}: empty or {@code none} for no scanner (every file waits in
 *       quarantine, {@link UnconfiguredVirusScanner}); {@code clamd} for ClamAV's daemon.
 *   <li>{@value #CLAMD_SOCKET_KEY}: the absolute path of clamd's Unix socket (its
 *       {@code LocalSocket}), or
 *   <li>{@value #CLAMD_TCP_KEY}: {@code 127.0.0.1:3310} or another loopback address and port (its
 *       {@code TCPSocket} bound to loopback). Exactly one of the two.
 *   <li>{@value #CLAMD_TIMEOUT_KEY}: the most one scan may take, 1 to 3600 seconds; default
 *       {@value #DEFAULT_TIMEOUT_SECONDS}.
 * </ul>
 *
 * <p>A setting that is present but wrong is a {@link PatientPortalConfigurationException}, not a
 * silent fallback: an administrator who set up a scanner is told it is not in use. Either way no
 * file is filed unscanned.
 *
 * @since 2026-12-15
 */
public final class VirusScannerSettings {
    public static final String SCANNER_KEY = "patient_portal.mycarlos.send.scanner";
    public static final String CLAMD_SOCKET_KEY = "patient_portal.mycarlos.send.clamd.socket";
    public static final String CLAMD_TCP_KEY = "patient_portal.mycarlos.send.clamd.tcp";
    public static final String CLAMD_TIMEOUT_KEY = "patient_portal.mycarlos.send.clamd.timeout_seconds";
    static final long DEFAULT_TIMEOUT_SECONDS = 120;
    private static final long MAX_TIMEOUT_SECONDS = 3600;

    private VirusScannerSettings() {}

    /**
     * The configured scanner.
     *
     * @param lookup the settings, key to value (null when unset)
     * @return {@link UnconfiguredVirusScanner#INSTANCE} when none is configured
     * @throws PatientPortalConfigurationException when a scanner setting is present but invalid
     */
    public static VirusScanner scanner(Function<String, String> lookup) {
        String kind = trimmed(lookup.apply(SCANNER_KEY));
        if (kind.isEmpty() || "none".equals(kind)) {
            return UnconfiguredVirusScanner.INSTANCE;
        }
        if (!"clamd".equals(kind)) {
            throw new PatientPortalConfigurationException(SCANNER_KEY + " must be none or clamd");
        }
        return new ClamdScanClient(clamdAddress(lookup), timeout(lookup));
    }

    private static SocketAddress clamdAddress(Function<String, String> lookup) {
        String socket = trimmed(lookup.apply(CLAMD_SOCKET_KEY));
        String tcp = trimmed(lookup.apply(CLAMD_TCP_KEY));
        if (socket.isEmpty() == tcp.isEmpty()) {
            throw new PatientPortalConfigurationException(
                    "set exactly one of " + CLAMD_SOCKET_KEY + " and " + CLAMD_TCP_KEY);
        }
        if (!socket.isEmpty()) {
            if (socket.indexOf('\0') >= 0 || !Path.of(socket).isAbsolute()) {
                throw new PatientPortalConfigurationException(CLAMD_SOCKET_KEY + " must be an absolute path");
            }
            return UnixDomainSocketAddress.of(socket);
        }
        int colon = tcp.lastIndexOf(':');
        if (colon <= 0 || colon == tcp.length() - 1) {
            throw new PatientPortalConfigurationException(CLAMD_TCP_KEY + " must be host:port");
        }
        String host = tcp.substring(0, colon);
        if (host.startsWith("[") && host.endsWith("]")) {
            host = host.substring(1, host.length() - 1);
        }
        int port;
        try {
            port = Integer.parseInt(tcp.substring(colon + 1));
        } catch (NumberFormatException e) {
            throw new PatientPortalConfigurationException(CLAMD_TCP_KEY + " must be host:port");
        }
        if (port < 1 || port > 65535) {
            throw new PatientPortalConfigurationException(CLAMD_TCP_KEY + " port out of range");
        }
        InetAddress address;
        try {
            // Literal addresses only: a name could resolve elsewhere later.
            if (!host.matches("[0-9.]+|[0-9A-Fa-f:]+")) {
                throw new UnknownHostException();
            }
            address = InetAddress.getByName(host);
        } catch (UnknownHostException e) {
            throw new PatientPortalConfigurationException(CLAMD_TCP_KEY + " must name a loopback address");
        }
        if (!address.isLoopbackAddress()) {
            throw new PatientPortalConfigurationException(CLAMD_TCP_KEY + " must name a loopback address");
        }
        return new InetSocketAddress(address, port);
    }

    private static Duration timeout(Function<String, String> lookup) {
        String value = trimmed(lookup.apply(CLAMD_TIMEOUT_KEY));
        if (value.isEmpty()) {
            return Duration.ofSeconds(DEFAULT_TIMEOUT_SECONDS);
        }
        long seconds;
        try {
            seconds = Long.parseLong(value);
        } catch (NumberFormatException e) {
            throw new PatientPortalConfigurationException(CLAMD_TIMEOUT_KEY + " must be a whole number of seconds");
        }
        if (seconds < 1 || seconds > MAX_TIMEOUT_SECONDS) {
            throw new PatientPortalConfigurationException(CLAMD_TIMEOUT_KEY + " must be 1 to 3600");
        }
        return Duration.ofSeconds(seconds);
    }

    private static String trimmed(String value) {
        return value == null ? "" : value.strip();
    }
}
