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
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.eform.util;

import java.util.Set;

/**
 * Minimal external static facade for eForm PDF signature URL canonicalization and APCache key
 * scanning consumed by {@code AddEFormController} and {@code EFormRendererRequestAuthorization}.
 *
 * @since 2026-12-19
 */
public final class EFormRenderPdfHtmlComposer {

    private EFormRenderPdfHtmlComposer() {
    }

    /**
     * Canonicalizes a stored digital signature URL onto the loopback PDF signature servlet
     * anchored on the normalized effective context path.
     *
     * @param rawUrl      raw signature URL value
     * @param contextPath servlet context path (or {@code ""} for ROOT, {@code null} for fallback)
     * @return canonical signature URL, or {@code null} when rejected
     */
    public static String normalizePdfSignatureUrl(String rawUrl, String contextPath) {
        return EFormPdfSignatureSplicer.normalizePdfSignatureUrl(rawUrl, contextPath);
    }

    /**
     * Scans HTML or JavaScript source in linear time for referenced APCache keys.
     *
     * @param html HTML or JavaScript source text
     * @return set of validated APCache key names
     */
    static Set<String> referencedApCacheKeys(String html) {
        return EFormPdfRenderGrantScanner.referencedApCacheKeys(html);
    }
}
