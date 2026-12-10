/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
package io.github.carlos_emr.carlos.chartspace;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.utility.BuildInfo;
import jakarta.servlet.ServletContext;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Map;
import java.util.TreeMap;

/**
 * The version token ChartSpace appends to its own scripts and stylesheet ({@code ?v=...}, #4349),
 * so a browser fetches them again after a deploy instead of running the previous release's code
 * against the new page. Without it a provider could keep stale JavaScript until a forced reload.
 *
 * <p>The token is a short hash of the build stamp ({@link BuildInfo}: a new deploy is a new build)
 * and of the change time of every ChartSpace file where the WAR is unpacked, which also covers
 * files replaced without a rebuild (the devcontainer's hot reload). Every file counts, not only the
 * newest: a replaced script whose new time is still older than the stylesheet's must change the
 * token too. The hash keeps the build
 * version itself out of URLs. The paths read are fixed constants, never request data.</p>
 *
 * @since 2026-12-04
 */
public final class ChartSpaceAssetVersion {

    static final String SCRIPT_DIR = "/js/chartspace";
    static final String STYLESHEET = "/css/chartspace.css";
    // Ten hex characters: plenty to tell releases apart, short enough to keep URLs readable.
    private static final int TOKEN_LENGTH = 10;

    private ChartSpaceAssetVersion() {
    }

    /**
     * @param context the web application, or {@code null} (then only the build stamp counts)
     * @param build   the build stamp
     * @return the token: ten lower-case hex characters, safe in a URL as-is
     */
    public static String of(ServletContext context, BuildInfo build) {
        String seed = build.getBuildTag() + '|' + build.getBuildDate() + '|' + changes(context);
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(seed.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash).substring(0, TOKEN_LENGTH);
        } catch (NoSuchAlgorithmException e) {
            // Every Java platform must provide SHA-256.
            throw new IllegalStateException("SHA-256 is not available", e);
        }
    }

    /**
     * @return each ChartSpace file's name and change time, in name order, or {@code ""} when they are
     *         not on disk (a packed WAR)
     */
    // FindSecBugs PATH_TRAVERSAL_IN: both paths are the servlet container's real paths of this class's own
    // constants (STYLESHEET, SCRIPT_DIR); nothing from a request reaches them.
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN", justification = "paths are ServletContext.getRealPath of fixed application constants, not user-controllable input")
    static String changes(ServletContext context) {
        if (context == null) {
            return "";
        }
        Map<String, Long> times = new TreeMap<>();
        String stylesheet = context.getRealPath(STYLESHEET);
        if (stylesheet != null) {
            File file = new File(stylesheet);
            if (file.isFile()) {
                times.put(STYLESHEET, file.lastModified());
            }
        }
        String scripts = context.getRealPath(SCRIPT_DIR);
        File[] files = scripts == null ? null : new File(scripts).listFiles((dir, name) -> name.endsWith(".js"));
        if (files != null) {
            for (File file : files) {
                times.put(SCRIPT_DIR + '/' + file.getName(), file.lastModified());
            }
        }
        StringBuilder changes = new StringBuilder();
        times.forEach((name, time) -> changes.append(name).append('=').append(time).append(';'));
        return changes.toString();
    }
}
