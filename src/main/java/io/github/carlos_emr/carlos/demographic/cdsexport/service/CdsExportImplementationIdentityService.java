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
package io.github.carlos_emr.carlos.demographic.cdsexport.service;

import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsRulesetFingerprint;
import io.github.carlos_emr.carlos.utility.CdsImportKeys;
import java.io.*;
import java.net.URL;
import java.security.MessageDigest;
import java.util.*;
import java.util.function.Supplier;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.stereotype.Service;

/**
 * Direction-specific identity of the actual application, source contracts and shared semantic
 * runtime. No patient/configuration/key bytes are hashed. Every resource is hashed as a stream,
 * so no count of CARLOS's classes, migrations or contracts and no size of a resource or of a
 * BouncyCastle jar is refused: growth of CARLOS never makes every export fail. What is checked is
 * where each byte came from (one origin, the anchor class, no shadowing resource, one digest per
 * name) and the build version's form.
 */
@Service
public class CdsExportImplementationIdentityService {
    private static final String BASE = "io/github/carlos_emr/carlos/";
    private static final String ANCHOR = BASE + "demographic/cdsexport/CdsExport.class";
    private final ClassLoader loader;
    private final Supplier<String> shared;
    private volatile String cached, sharedIdentity;

    @org.springframework.beans.factory.annotation.Autowired
    public CdsExportImplementationIdentityService() {
        this(
                CdsExportImplementationIdentityService.class.getClassLoader(),
                () -> CdsRulesetFingerprint.current().sha256());
    }

    CdsExportImplementationIdentityService(ClassLoader loader, Supplier<String> shared) {
        this.loader = Objects.requireNonNull(loader);
        this.shared = Objects.requireNonNull(shared);
    }

    public String current() {
        String runtime = shared.get();
        if (runtime == null || !runtime.matches("[0-9a-f]{64}")) unavailable();
        synchronized (this) {
            if (cached != null) {
                if (!runtime.equals(sharedIdentity)) unavailable();
                return cached;
            }
            String result = calculate(runtime);
            sharedIdentity = runtime;
            cached = result;
            return result;
        }
    }

    // FindSecBugs UNSAFE_HASH_EQUALS: The flagged comparison is a class-path resource name against the literal carlos-build.properties; no digest or secret is compared.
    @edu.umd.cs.findbugs.annotations.SuppressFBWarnings(value = "UNSAFE_HASH_EQUALS", justification = "the flagged comparison is a class-path resource name against the literal carlos-build.properties; no digest or secret is compared")
    private String calculate(String runtime) {
        try {
            URL anchor = loader.getResource(ANCHOR);
            if (anchor == null) unavailable();
            String address = anchor.toExternalForm();
            int offset = address.lastIndexOf(ANCHOR);
            if (offset < 0
                    || !(address.startsWith("file:")
                            || address.startsWith("jar:file:")
                            || address.startsWith("war:file:")
                            || address.startsWith("jar:war:file:"))) unavailable();
            String origin = address.substring(0, offset);
            var resolver = new PathMatchingResourcePatternResolver(loader);
            var entries = new TreeMap<String, String>();
            byte[] buffer = new byte[64 * 1024];
            for (String pattern :
                    List.of(BASE + "**/*.class", "cds-export/**/*.json", "db/migration/**/*.sql")) {
                var resources = resolver.getResources("classpath*:" + pattern);
                int included = 0;
                for (var resource : resources) {
                    var url = resource.getURL();
                    String text = url.toExternalForm();
                    if (!text.startsWith(origin)) continue;
                    String name = text.substring(origin.length());
                    URL selected = loader.getResource(name);
                    if (selected == null || !selected.toExternalForm().equals(text)) unavailable();
                    add(entries, name, url, buffer);
                    included++;
                }
                if (included == 0) unavailable();
            }
            if (!entries.containsKey(ANCHOR)) unavailable();
            for (String name :
                    List.of(
                            "cds-import/schema/EMR_Data_Migration_Schema.xsd",
                            "cds-import/schema/EMR_Data_Migration_Schema_DT.xsd",
                            "spoken_languages_codes.properties",
                            "oscar/prevention/PreventionItems.xml",
                            BASE + "lab/ca/all/parsers/message_config.xml",
                            "carlos-build.properties")) {
                URL resource = loader.getResource(name);
                if (resource == null || !resource.toExternalForm().equals(origin + name))
                    unavailable();
                if (name.equals("carlos-build.properties")) buildVersion(entries, name, resource);
                else add(entries, name, resource, buffer);
            }
            for (Class<?> dependency :
                    List.of(
                            net.lingala.zip4j.io.outputstream.ZipOutputStream.class,
                            org.bouncycastle.cms.CMSAuthEnvelopedDataParser.class,
                            org.bouncycastle.jce.provider.BouncyCastleProvider.class,
                            org.bouncycastle.asn1.cms.CMSObjectIdentifiers.class)) {
                var source = dependency.getProtectionDomain().getCodeSource();
                if (source == null) unavailable();
                var url = source.getLocation();
                if (!"file".equals(url.getProtocol())) unavailable();
                var file = java.nio.file.Path.of(url.toURI());
                if (!java.nio.file.Files.isRegularFile(
                        file, java.nio.file.LinkOption.NOFOLLOW_LINKS)) unavailable();
                add(entries, "dependency/" + dependency.getName(), url, buffer);
            }
            MessageDigest digest = CdsImportKeys.digest();
            CdsImportKeys.add(digest, "CARLOS_CDS_EXPORT_IMPLEMENTATION_1");
            CdsImportKeys.add(digest, runtime);
            for (var entry : entries.entrySet()) {
                CdsImportKeys.add(digest, entry.getKey());
                CdsImportKeys.add(digest, entry.getValue());
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (IOException | java.net.URISyntaxException failed) {
            throw new IllegalStateException("CDS_EXPORT_IMPLEMENTATION_IDENTITY_UNAVAILABLE");
        }
    }

    /**
     * Build identity contributes its version only. build.date, build.job and build.number
     * change on every build of the same source, and binding them made a rebuild of identical
     * code look like a different exporter, ending every pending job as RUNTIME_CHANGED.
     */
    // FindSecBugs URLCONNECTION_SSRF_FD: The URL is the class loader's own carlos-build.properties, required to resolve under the file:, jar:file: or war:file: origin of the CARLOS anchor class; never operator or request input.
    @edu.umd.cs.findbugs.annotations.SuppressFBWarnings(value = "URLCONNECTION_SSRF_FD", justification = "the URL is the class loader's own carlos-build.properties, required to resolve under the file:, jar:file: or war:file: origin of the CARLOS anchor class; never operator or request input")
    private static void buildVersion(Map<String, String> entries, String name, URL resource)
            throws IOException {
        var properties = new java.util.Properties();
        try (var input = resource.openStream()) {
            properties.load(new java.io.InputStreamReader(input, java.nio.charset.StandardCharsets.UTF_8));
        }
        String version = properties.getProperty("build.version");
        if (version == null || version.isBlank() || version.length() > 128) unavailable();
        var digest = CdsImportKeys.digest();
        CdsImportKeys.add(digest, "build.version=" + version);
        var previous = entries.putIfAbsent(name, HexFormat.of().formatHex(digest.digest()));
        if (previous != null) unavailable();
    }

    // FindSecBugs URLCONNECTION_SSRF_FD: Every URL is a class-path resource that resolves under the file:, jar:file: or war:file: origin of the CARLOS anchor class, or the file: code source of a named BouncyCastle class; never operator or request input.
    @edu.umd.cs.findbugs.annotations.SuppressFBWarnings(value = "URLCONNECTION_SSRF_FD", justification = "every URL is a class-path resource that resolves under the file:, jar:file: or war:file: origin of the CARLOS anchor class, or the file: code source of a named BouncyCastle class; never operator or request input")
    private static void add(Map<String, String> entries, String name, URL resource, byte[] buffer)
            throws IOException {
        var digest = CdsImportKeys.digest();
        try (var input = resource.openStream()) {
            for (int n; (n = input.read(buffer)) != -1; ) {
                // A stream that returns nothing would never end: a broken stream, not a size.
                if (n == 0) throw new IOException("CDS_EXPORT_IDENTITY_READ_STALLED");
                digest.update(buffer, 0, n);
            }
        }
        String sha = HexFormat.of().formatHex(digest.digest());
        var previous = entries.putIfAbsent(name, sha);
        if (previous != null && !previous.equals(sha)) unavailable();
    }

    private static void unavailable() {
        throw new IllegalStateException("CDS_EXPORT_IMPLEMENTATION_IDENTITY_UNAVAILABLE");
    }
}
