/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.utility.tld;

import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.net.URLConnection;
import java.util.Base64;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.regex.Pattern;

import jakarta.servlet.ServletContext;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.jsp.PageContext;

import org.apache.commons.codec.digest.DigestUtils;

import io.github.carlos_emr.carlos.utility.BuildInfo;

/**
 * The scripts and style sheets of the application, as a page links them: the address, and the integrity value of the
 * very bytes that this application serves there. A browser refuses a file with other bytes, such as an old copy of a
 * cache.
 *
 * <p>The value is calculated from the file when a page first names it, and again when the file has changed. So a page
 * holds no value that somebody has to write anew after each change of a script.</p>
 *
 * @since 2026-12-31
 */
public final class StaticFiles {

    private static final Pattern NAME = Pattern.compile("(?:/\\w[\\w.-]*+)++(?<=\\.(?:js|css))");
    private static final Pattern VERSION = Pattern.compile("\\d\\.\\d");

    private record Digest(long lastModified, String integrity) {
    }

    private final ServletContext application;
    private final ConcurrentMap<String, Digest> digests = new ConcurrentHashMap<>();

    private StaticFiles(ServletContext application) {
        this.application = application;
    }

    static StaticFiles of(ServletContext application) {
        String name = StaticFiles.class.getName();
        if (application.getAttribute(name) instanceof StaticFiles files) {
            return files;
        }
        // Two pages at the same moment may both make one. Each is right, and one of them stays.
        StaticFiles files = new StaticFiles(application);
        application.setAttribute(name, files);
        return files;
    }

    /**
     * {@code ${carlos:fileAddress(pageContext, '/js/x.js')}}: the address for the browser. It changes with every build,
     * except for a library that has its version in its path. Without either, a browser with an old copy would refuse it,
     * because its integrity value is another one.
     */
    public static String address(PageContext page, String file) {
        check(file);
        String address = ((HttpServletRequest) page.getRequest()).getContextPath() + file;
        boolean hasItsVersion = file.startsWith("/library/") && VERSION.matcher(file).find();
        return hasItsVersion ? address : address + "?v=" + BuildInfo.assetVersion();
    }

    /** {@code ${carlos:fileIntegrity(pageContext, '/js/x.js')}}: the integrity value, {@code sha384-…}. */
    public static String integrity(PageContext page, String file) throws IOException {
        check(file);
        return of(page.getServletContext()).integrity(file);
    }

    private static void check(String file) {
        if (file == null || !NAME.matcher(file).matches() || file.startsWith("/WEB-INF/")) {
            throw new IllegalArgumentException("Not the path of a script or style sheet of this application: " + file);
        }
    }

    String integrity(String file) throws IOException {
        URL place = application.getResource(file);
        if (place == null) {
            throw new IllegalArgumentException("The application has no file " + file);
        }
        URLConnection connection = place.openConnection();
        // Asking for the date opens the file, so it is closed whether it is read or not.
        try (InputStream content = connection.getInputStream()) {
            long lastModified = connection.getLastModified();
            Digest known = digests.get(file);
            if (known == null || known.lastModified() != lastModified) {
                known = new Digest(lastModified,
                        "sha384-" + Base64.getEncoder().encodeToString(DigestUtils.sha384(content)));
                digests.put(file, known);
            }
            return known.integrity();
        }
    }
}
