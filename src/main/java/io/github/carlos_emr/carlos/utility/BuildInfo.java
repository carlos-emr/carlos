/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.utility;

import java.io.IOException;
import java.io.InputStream;
import java.util.Properties;

import org.apache.commons.codec.digest.DigestUtils;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Build identity of the deployed CARLOS artifact: Maven project version, build date and the
 * optional CI job / build number stamp.
 *
 * <p>The values come from {@code carlos-build.properties} on the classpath, which Maven writes at
 * build time (resource filtering for the version, the antrun step for the date and stamp). They are
 * a property of the WAR, not of the deployment, and are therefore deliberately <em>not</em> read
 * through {@link io.github.carlos_emr.CarlosProperties}: that file is re-loaded from an operator
 * override copy ({@code /etc/carlos-emr/carlos.properties}, the devcontainer volume, ...) on top of
 * the in-WAR copy, so a build stamp carried there was frozen at first install and shadowed every
 * later WAR upgrade. Nothing in this class can be overridden by configuration.</p>
 *
 * <p>Values that still contain an unsubstituted {@code ${...}} placeholder are treated as absent so
 * a build made outside the normal toolchain can never render raw placeholder text on the surfaces
 * that show the tag (the authenticated About page, REST response headers and the HL7 SFT segment).</p>
 *
 * @since 2026-09-01
 */
public final class BuildInfo {

    /** Classpath location of the build stamp written by the Maven build. */
    public static final String RESOURCE = "/carlos-build.properties";

    static final String VERSION_KEY = "build.version";
    static final String DATE_KEY = "build.date";
    static final String JOB_KEY = "build.job";
    static final String NUMBER_KEY = "build.number";

    /** Rendered when no version could be determined at all. */
    static final String UNKNOWN = "unknown";

    /** Ten hex characters: plenty to tell builds apart, short enough to keep URLs readable. */
    static final int ASSET_TOKEN_LENGTH = 10;

    private static final Logger LOGGER = LogManager.getLogger(BuildInfo.class);
    private static final BuildInfo INSTANCE = fromClasspath();

    private final String version;
    private final String buildDate;
    private final String jobName;
    private final String buildNumber;
    private final String assetVersion;

    BuildInfo(Properties properties) {
        this.version = clean(properties.getProperty(VERSION_KEY));
        this.buildDate = clean(properties.getProperty(DATE_KEY));
        this.jobName = clean(properties.getProperty(JOB_KEY));
        this.buildNumber = clean(properties.getProperty(NUMBER_KEY));
        this.assetVersion = DigestUtils.sha256Hex(getBuildTag() + '|' + this.buildDate)
                .substring(0, ASSET_TOKEN_LENGTH);
    }

    /**
     * @return the build identity of the running artifact; never {@code null}
     */
    public static BuildInfo getInstance() {
        return INSTANCE;
    }

    static BuildInfo fromClasspath() {
        Properties properties = new Properties();
        try (InputStream in = BuildInfo.class.getResourceAsStream(RESOURCE)) {
            if (in == null) {
                LOGGER.warn("Build stamp {} not found on the classpath; build identity is unknown", RESOURCE);
            } else {
                properties.load(in);
            }
        } catch (IOException e) {
            LOGGER.warn("Unable to read build stamp {}; build identity is unknown", RESOURCE, e);
        }
        return new BuildInfo(properties);
    }

    /** @return the Maven project version the artifact was built from, or empty */
    public String getVersion() {
        return version;
    }

    /** @return the build date as formatted by the build, or empty */
    public String getBuildDate() {
        return buildDate;
    }

    /** @return the CI job name ({@code JOB_NAME}) the artifact was built under, or empty */
    public String getJobName() {
        return jobName;
    }

    /** @return the CI build number or image stamp ({@code BUILD_NUMBER}), or empty */
    public String getBuildNumber() {
        return buildNumber;
    }

    /**
     * Ten lowercase hex characters derived from this artifact's build tag and build date, used as a
     * query-string cache buster ({@code ?v=...}) for static JS and CSS so every build gets a fresh
     * URL while allowing browsers to reuse immutable assets across loads.
     *
     * @return ten lowercase hex characters; never {@code null}
     */
    public String getAssetVersion() {
        return assetVersion;
    }

    /**
     * Running artifact's static-asset cache-busting token for JSP EL ({@code ${carlos:assetVersion()}}).
     *
     * @return ten lowercase hex characters; never {@code null}
     */
    public static String assetVersion() {
        return INSTANCE.getAssetVersion();
    }

    /**
     * Whether a request asks for one of this artifact's own static files by the address this artifact
     * gives them ({@code ?v=} and {@link #getAssetVersion()}, and nothing else). Only then may a
     * browser keep the answer for good: during an upgrade a page of the one build can ask the other
     * build for a script, and the bytes it gets are not the ones its address names.
     *
     * <p>A build without a date never says so. Its token is the same for every build of its version,
     * so its addresses do not tell one build's files from another's.</p>
     *
     * @param queryString the request's raw query string, or {@code null}
     * @return whether the address names this build
     */
    public boolean isAssetQuery(String queryString) {
        return !buildDate.isEmpty() && ("v=" + assetVersion).equals(queryString);
    }

    /**
     * Human-readable build tag shown to authenticated users on the About page and carried in REST
     * response headers and the HL7 SFT segment: the project version, followed by the CI job / build
     * number in parentheses when the build carried one. It is deliberately NOT shown on the
     * unauthenticated login page (CWE-200). Examples: {@code 2026.08.0-alpha11},
     * {@code 2026.08.0-alpha11-SNAPSHOT (carlos-emr-deb 2026.08.0~alpha11)}.
     *
     * @return the build tag; {@value #UNKNOWN} when nothing is known
     */
    public String getBuildTag() {
        String stamp = (jobName + " " + buildNumber).trim();
        if (version.isEmpty()) {
            return stamp.isEmpty() ? UNKNOWN : stamp;
        }
        return stamp.isEmpty() ? version : version + " (" + stamp + ")";
    }

    /**
     * Normalizes a raw stamp value: {@code null}, blank and unsubstituted {@code ${...}}
     * placeholders all become the empty string.
     */
    static String clean(String value) {
        if (value == null) {
            return "";
        }
        String trimmed = value.trim();
        return trimmed.contains("${") ? "" : trimmed;
    }
}
