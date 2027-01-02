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
package io.github.carlos_emr.carlos.drools;

import io.github.carlos_emr.carlos.utility.LogSafe;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import org.apache.commons.io.IOUtils;
import org.apache.logging.log4j.Logger;
import org.kie.api.KieBase;
import org.kie.api.KieServices;
import org.kie.api.builder.KieBuilder;
import org.kie.api.builder.KieFileSystem;
import org.kie.api.builder.Message;
import org.kie.api.builder.ReleaseId;
import org.kie.api.builder.Results;
import org.kie.api.runtime.KieContainer;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.utility.ContentDigests;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;

/**
 * Bridge utility for loading Drools rules and creating KieBase instances.
 *
 * <p>This class replaces the legacy {@code org.drools.io.RuleBaseLoader} from Drools 2.0
 * with equivalent functionality using the standard KIE API (Drools 10.0.0). It provides
 * static methods to load DRL (Drools Rule Language) rules from various sources and
 * compile them into executable {@link KieBase} instances.</p>
 *
 * <h3>Architecture Overview</h3>
 * <p>The KIE compilation pipeline uses the standard {@link KieServices} API:</p>
 * <ol>
 *   <li>DRL content is written to a virtual {@link KieFileSystem}</li>
 *   <li>{@link KieBuilder} compiles the DRL using the standard KIE build path</li>
 *   <li>Compilation results are verified for errors</li>
 *   <li>A {@link KieContainer} is created to obtain the {@link KieBase}</li>
 * </ol>
 *
 * <h3>Thread Safety</h3>
 * <p>Each compilation uses a unique {@link ReleaseId} (UUID-based) to isolate
 * concurrent compilations in the global KIE repository, preventing collisions
 * when multiple threads compile DRL simultaneously.</p>
 *
 * <h3>Usage in CARLOS EMR</h3>
 * <p>This helper is used by:</p>
 * <ul>
 *   <li>{@code PreventionDSImpl} - for loading immunization schedule rules (via compiled KieBase)</li>
 *   <li>{@code MeasurementFlowSheet} - for clinical measurement decision support</li>
 *   <li>{@code WorkFlowDSFactory} - for workflow automation rules</li>
 *   <li>{@code DroolsNumerator} variants - for clinical reporting rules</li>
 * </ul>
 *
 * @since 2026-02-17
 * @see RuleBaseFactory
 * @see org.kie.api.KieBase
 */
public final class DroolsHelper {

    // Scoped to the web application. Command-line and standalone callers use KIE's defaults.
    private static final AtomicReference<ClassLoader> BUILD_LOADER = new AtomicReference<>();

    static void setBuildLoader(ClassLoader loader) {
        BUILD_LOADER.set(loader);
    }

    private static final Logger log = MiscUtils.getLogger();

    /** Utility class - prevent instantiation. */
    private DroolsHelper() {
    }

    /**
     * Loads DRL rules from an InputStream and returns a compiled KieBase.
     *
     * <p>Reads the entire stream content as UTF-8 text and delegates to
     * {@link #createKieBaseFromDrl(String)} for compilation.</p>
     *
     * <p><strong>Important</strong>: This method does NOT close the InputStream.
     * The caller is responsible for closing it, typically via try-with-resources.</p>
     *
     * <p>Used by {@code PreventionDSImpl} to load prevention rules from the filesystem
     * and by {@code DroolsNumerator} variants to load measurement decision support rules.</p>
     *
     * @param inputStream InputStream containing DRL rule text (UTF-8 encoded)
     * @return KieBase compiled rule base ready for creating KieSessions
     * @throws DroolsCompilationException if the stream cannot be read or rule compilation fails
     */
    public static KieBase loadFromInputStream(InputStream inputStream) throws DroolsCompilationException {
        try {
            String drl = IOUtils.toString(inputStream, StandardCharsets.UTF_8);
            return createKieBaseFromDrl(drl);
        } catch (IOException e) {
            throw new DroolsCompilationException("Failed to read DRL from InputStream", e);
        }
    }

    /**
     * Loads DRL rules from a URL and returns a compiled KieBase.
     *
     * <p>Opens a stream to the URL, reads the content as UTF-8 text, and compiles
     * the DRL. The stream is automatically closed via try-with-resources. Only
     * local classpath/filesystem URLs are accepted: {@code file:} and
     * {@code jar:file:}. Network-backed URL schemes are rejected before opening
     * the stream.</p>
     *
     * <p>Typically used to load DRL files from the classpath, e.g.:
     * {@code DroolsHelper.loadFromUrl(getClass().getResource("/oscar/prevention/prevention.drl"))}</p>
     *
     * @param url URL pointing to a DRL rule file (classpath or filesystem)
     * @return KieBase compiled rule base ready for creating KieSessions
     * @throws DroolsCompilationException if the URL cannot be read or rule compilation fails
     */
    public static KieBase loadFromUrl(URL url) throws DroolsCompilationException {
        return createKieBaseFromDrl(readDrl(url));
    }

    /**
     * Reads DRL text from a local classpath or filesystem URL without compiling it.
     *
     * <p>Applies the same local-URL validation as {@link #loadFromUrl(URL)}. Callers that cache
     * compiled rules by content (for example {@code MeasurementFlowSheet}) read the text first so
     * a cache hit skips compilation entirely.</p>
     *
     * @param url URL pointing to a DRL rule file (classpath or filesystem)
     * @return String the DRL text, decoded as UTF-8
     * @throws DroolsCompilationException if the URL is not a local file or jar resource, or
     *                                    cannot be read
     */
    // FindSecBugs URLCONNECTION_SSRF_FD: validateLocalDrlUrl rejects network-backed URL schemes before openStream.
    @SuppressFBWarnings(value = "URLCONNECTION_SSRF_FD", justification = "validateLocalDrlUrl only allows file: and jar:file: DRL resources before opening the stream")
    public static String readDrl(URL url) throws DroolsCompilationException {
        validateLocalDrlUrl(url);
        try (InputStream is = url.openStream()) {
            return IOUtils.toString(is, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new DroolsCompilationException("Failed to read DRL from URL", e);
        }
    }

    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of parsed ASCII URL schemes in fail-closed local DRL validation")
    private static void validateLocalDrlUrl(URL url) throws DroolsCompilationException {
        if (url == null) {
            throw new DroolsCompilationException("DRL URL must not be null");
        }

        String protocol = url.getProtocol();
        if ("file".equalsIgnoreCase(protocol)) {
            validateLocalFileUrl(url.toString());
            return;
        }

        if ("jar".equalsIgnoreCase(protocol)) {
            validateLocalJarUrl(url);
            return;
        }

        throw new DroolsCompilationException("Unsupported DRL URL protocol: " + protocol);
    }

    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-folding parsed ASCII jar URL scheme before local file validation")
    private static void validateLocalJarUrl(URL url) throws DroolsCompilationException {
        String spec = url.getFile();
        int separator = spec.indexOf("!/");
        if (separator < 0) {
            throw new DroolsCompilationException("Invalid DRL jar URL: missing resource separator");
        }

        String jarFileUrl = spec.substring(0, separator);
        if (!jarFileUrl.toLowerCase(Locale.ROOT).startsWith("file:")) {
            throw new DroolsCompilationException("Unsupported DRL jar URL protocol");
        }
        validateLocalFileUrl(jarFileUrl);
    }

    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of parsed ASCII file URL scheme/localhost in fail-closed local file validation")
    private static void validateLocalFileUrl(String rawUrl) throws DroolsCompilationException {
        try {
            URI uri = new URI(rawUrl);
            if (!"file".equalsIgnoreCase(uri.getScheme())) {
                throw new DroolsCompilationException("Unsupported DRL file URL protocol: " + uri.getScheme());
            }

            String host = uri.getHost();
            String path = uri.getPath();
            if ((host != null && !host.isEmpty() && !"localhost".equalsIgnoreCase(host))
                    || (host == null && path != null && path.startsWith("//"))) {
                throw new DroolsCompilationException("DRL file URL must not target a remote host");
            }
        } catch (URISyntaxException e) {
            throw new DroolsCompilationException("Invalid DRL URL", e);
        }
    }

    /**
     * Creates a KieBase from a single DRL string.
     *
     * <p>This is the core compilation method. It uses the standard KIE API pipeline
     * ({@link KieServices} / {@link KieFileSystem} / {@link KieBuilder}) to compile DRL
     * rules into an executable {@link KieBase}.</p>
     *
     * <p>Compilation steps:</p>
     * <ol>
     *   <li>Obtains the singleton {@link KieServices} instance</li>
     *   <li>Creates a {@link KieFileSystem} and writes the DRL content to a virtual path</li>
     *   <li>Builds via {@link KieBuilder}</li>
     *   <li>Verifies compilation results for errors</li>
     *   <li>Returns the {@link KieBase} from a new {@link KieContainer}</li>
     * </ol>
     *
     * <p>Each invocation uses a unique {@link ReleaseId} to prevent collisions in the
     * global KIE repository when multiple threads compile DRL concurrently.</p>
     *
     * @param drl String containing complete DRL rules (typically includes package declaration,
     *            imports, and rule definitions; DRL without a package declaration defaults
     *            to the Drools "defaultpkg" package)
     * @return KieBase compiled rule base containing all successfully compiled rules
     * @throws DroolsCompilationException if the DRL contains syntax errors or compilation fails;
     *                                    the exception message includes the specific compilation errors
     */
    public static KieBase createKieBaseFromDrl(String drl) throws DroolsCompilationException {
        if (drl == null || drl.trim().isEmpty()) {
            throw new DroolsCompilationException("DRL content must not be null or empty");
        }

        KieServices ks = KieServices.Factory.get();

        // Use a unique ReleaseId per compilation to avoid collisions in the global
        // KIE repository when multiple threads compile DRL concurrently.
        ReleaseId releaseId = ks.newReleaseId("io.github.carlos_emr",
                "drl-" + UUID.randomUUID(), "1.0.0");

        KieContainer kContainer = null;
        try {
            KieFileSystem kfs = ks.newKieFileSystem();
            kfs.generateAndWritePomXML(releaseId);
            kfs.write("src/main/resources/rules/generated.drl", drl);

            ClassLoader loader = BUILD_LOADER.get();
            KieBuilder kb = loader == null ? ks.newKieBuilder(kfs) : ks.newKieBuilder(kfs, loader);
            kb.buildAll();

            // Check for compilation errors (warnings are acceptable)
            Results results = kb.getResults();
            if (results.hasMessages(Message.Level.ERROR)) {
                List<Message> errorMessages = results.getMessages(Message.Level.ERROR);
                log.error("DRL compilation errors: {}", errorMessages);
                throw new DroolsCompilationException("DRL compilation failed with "
                        + errorMessages.size() + " error(s): " + errorMessages);
            }

            kContainer = loader == null ? ks.newKieContainer(releaseId) : ks.newKieContainer(releaseId, loader);
            return kContainer.getKieBase();
        } catch (DroolsCompilationException e) {
            throw e;
        } catch (RuntimeException e) {
            throw new DroolsCompilationException("DRL compilation failed unexpectedly", e);
        } finally {
            // Always clean up the KieModule from the global repository to prevent
            // unbounded metadata growth in long-running server processes.
            // The KieBase remains usable after disposal as it is a self-contained
            // compiled representation independent of the container.
            if (kContainer != null) {
                try {
                    kContainer.dispose();
                } catch (RuntimeException e) {
                    log.warn("Failed to dispose KieContainer for releaseId {} {}", releaseId, LogSafe.exceptionTrace(e));
                }
            }
            try {
                ks.getRepository().removeKieModule(releaseId);
            } catch (RuntimeException e) {
                log.warn("Failed to remove KieModule for releaseId {} {}", releaseId, LogSafe.exceptionTrace(e));
            }
        }
    }

    /**
     * Loads a measurement decision support DRL file using the standard two-tier loading strategy.
     *
     * <p>This method centralizes the measurement rule loading logic previously duplicated
     * across {@code DroolsNumerator} (1-5) and {@code MeasurementFlowSheet}. It uses a
     * two-tier priority strategy:</p>
     * <ol>
     *   <li><strong>Filesystem</strong> -- If the {@code MEASUREMENT_DS_DIRECTORY} property is
     *       set in {@link CarlosProperties}, attempts to load the DRL file from that directory.
     *       The path is validated via {@link PathValidationUtils#validatePath(String, File)}.</li>
     *   <li><strong>Classpath fallback</strong> -- If no external file is found, loads from the
     *       classpath at {@code /oscar/encounter/oscarMeasurements/flowsheets/decisionSupport/}.</li>
     * </ol>
     *
     * @param drlFilename the DRL filename to load (e.g. "bp_check.drl")
     * @param classpathAnchor the class used to resolve classpath resources (determines the classloader)
     * @return KieBase the compiled rule base, or {@code null} if loading fails
     */
    // FindSecBugs PATH_TRAVERSAL_IN: path derived from trusted configuration/constant/DB value, not user-controllable input
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN", justification = "path derived from trusted configuration/constant/DB value, not user-controllable input")
    public static KieBase loadMeasurementRuleBase(String drlFilename, Class<?> classpathAnchor) {
        KieBase measurementRuleBase = null;
        try {
            String drl = null;

            // Priority 1: Try loading from the external MEASUREMENT_DS_DIRECTORY
            if (drlFilename != null && drlFilename.startsWith("decisionSupport/")) {
                drlFilename = drlFilename.substring("decisionSupport/".length());
            }
            PathValidationUtils.validatePathComponent(drlFilename, "measurement resource");
            String measurementDirPath = CarlosProperties.getInstance().getProperty("MEASUREMENT_DS_DIRECTORY");

            if (measurementDirPath != null) {
                File allowedDir = new File(measurementDirPath);
                File file = PathValidationUtils.validatePath(drlFilename, allowedDir);
                if (file.isFile() && file.canRead()) {
                    log.debug("Loading configured measurement rules");
                    try (FileInputStream fis = new FileInputStream(file)) {
                        drl = IOUtils.toString(fis, StandardCharsets.UTF_8);
                    }
                }
            }

            // Priority 2: Fall back to classpath-bundled DRL resource
            if (drl == null) {
                String resourcePath = "/oscar/encounter/oscarMeasurements/flowsheets/decisionSupport/" + drlFilename;
                URL url = classpathAnchor.getResource(resourcePath);
                if (url == null) {
                    log.warn("Measurement DRL resource not found on classpath");
                    return null;
                }
                log.debug("Loading measurement DRL from classpath");
                drl = readDrl(url);
            }

            String cacheKey = "measurement-drl:" + ContentDigests.sha256Hex(drl);
            KieBase cached = RuleBaseFactory.getRuleBase(cacheKey);
            if (cached != null) {
                return cached;
            }
            measurementRuleBase = createKieBaseFromDrl(drl);
            RuleBaseFactory.putRuleBase(cacheKey, measurementRuleBase);
        } catch (SecurityException e) {
            log.error("Security violation loading measurement DRL: path traversal rejected: {}", LogSafe.exceptionTrace(e));
            throw e;
        } catch (IOException | DroolsCompilationException e) {
            log.error("Failed to load measurement rule base for DRL file: {}", LogSafe.exceptionTrace(e));
        }
        return measurementRuleBase;
    }

}
