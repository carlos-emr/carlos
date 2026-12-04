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

import io.github.carlos_emr.carlos.utility.BuildInfo;
import jakarta.servlet.ServletContext;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/**
 * The version token ChartSpace appends to its own scripts and stylesheet ({@code ?v=...}, #4349),
 * so a browser fetches them again after a deploy instead of running the previous release's code
 * against the new page. Without it a provider could keep stale JavaScript until a forced reload.
 *
 * <p>The token is a short hash of the build stamp ({@link BuildInfo}: a new deploy is a new build)
 * and of the newest change time of the ChartSpace files where the WAR is unpacked, which also
 * covers files replaced without a rebuild (the devcontainer's hot reload). The hash keeps the build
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
        String seed = build.getBuildTag() + '|' + build.getBuildDate() + '|' + newestChange(context);
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(seed.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash).substring(0, TOKEN_LENGTH);
        } catch (NoSuchAlgorithmException e) {
            // Every Java platform must provide SHA-256.
            throw new IllegalStateException("SHA-256 is not available", e);
        }
    }

    /** @return the newest change time of the ChartSpace files, or 0 when they are not on disk (a packed WAR) */
    static long newestChange(ServletContext context) {
        if (context == null) {
            return 0L;
        }
        long newest = 0L;
        String stylesheet = context.getRealPath(STYLESHEET);
        if (stylesheet != null) {
            newest = Math.max(newest, new File(stylesheet).lastModified());
        }
        String scripts = context.getRealPath(SCRIPT_DIR);
        File[] files = scripts == null ? null : new File(scripts).listFiles((dir, name) -> name.endsWith(".js"));
        if (files != null) {
            for (File file : files) {
                newest = Math.max(newest, file.lastModified());
            }
        }
        return newest;
    }
}
