/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */


package io.github.carlos_emr.carlos.documentManager;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;

/**
 * The pictures of document pages that the viewer keeps: the folder they are in, their file names, and the
 * resolutions they exist in. {@code ManageDocumentController} draws and shows them; a change of a page removes them.
 *
 * @since 2026-12-29
 */
public final class DocumentPageCache {

    private static final String DOCUMENT_DIR = CarlosProperties.getInstance().getDocumentDirectory();
    private static final String DOCUMENT_CACHE_DIR = CarlosProperties.getInstance().getDocumentCacheDirectory();

    /** Historic render resolution. Cache entries at this DPI keep their original names. */
    public static final int DEFAULT_RENDER_DPI = 96;

    /**
     * Resolutions the annotation viewer may request. An allowlist rather than a range:
     * the rendered pixel count grows with the square of DPI, so an unbounded parameter is
     * a denial-of-service lever on a shared server.
     */
    public static final java.util.Set<Integer> ALLOWED_RENDER_DPI = java.util.Set.of(96, 144, 192);

    private DocumentPageCache() {
    }

    /**
     * Returns the absolute path of the document cache directory. Uses the explicitly
     * configured cache directory if available, otherwise derives one from the main
     * document directory.
     *
     * @return String the absolute path to the document cache directory
     */
    public static String getDocumentCacheDir() {
        if (DOCUMENT_CACHE_DIR != null && !DOCUMENT_CACHE_DIR.isEmpty()) {
            return DOCUMENT_CACHE_DIR;
        }
        return getDocumentCacheDir(DOCUMENT_DIR).getAbsolutePath();
    }

    /**
     * Derives a cache directory from the given document directory by appending
     * {@code _cache} to the directory name. Creates the directory if it does not exist.
     *
     * @param docdownload String the document directory path used as the basis
     * @return File the cache directory
     */
    public static File getDocumentCacheDir(String docdownload) {
        File docDir = PathValidationUtils.resolveConfiguredDirectory(docdownload, "DOCUMENT_DIR");
        String documentDirName = docDir.getName();
        File parentDir = docDir.getParentFile();

        File cacheDir = PathValidationUtils.validateUserFilePath(documentDirName + "_cache", parentDir);

        if (!cacheDir.exists()) {
            cacheDir.mkdir();
        }
        return cacheDir;
    }

    /**
     * Deletes the cached PNG images for a specific page of a document.
     *
     * <p>Every DPI variant is removed, not just the default one. Since the annotation viewer
     * can request 144 and 192 DPI, deleting only the legacy 96-DPI filename would leave a
     * rotated or deleted page still being served from the higher-resolution cache — the
     * clinician would see the pre-edit image and, worse, could annotate it.
     *
     * <p>Page mutations must surface failed cache invalidation instead of showing stale clinical pages.
     *
     * @param d Document the document whose cache entries should be deleted
     * @param pageNum int the 1-based page number of the cache entries to delete
     */
    public static void deleteCacheVersionChecked(Document d, int pageNum) throws IOException {
        File cacheDir = PathValidationUtils.resolveConfiguredDirectory(getDocumentCacheDir(), "DOCUMENT_CACHE_DIR");
        IOException failure = null;
        for (int dpi : ALLOWED_RENDER_DPI) {
            Path cached = PathValidationUtils.validateGeneratedChildPath(
                    PathValidationUtils.validateGeneratedFileName(cacheName(d, pageNum, dpi)), cacheDir).toPath();
            if (!Files.exists(cached)) {
                continue;
            }
            try {
                Files.delete(cached);
            } catch (IOException e) {
                if (failure == null) failure = e;
                else failure.addSuppressed(e);
            }
        }
        if (failure != null) throw failure;
    }

    /**
     * Cache file name for a page at a resolution. The default DPI keeps the historic
     * {@code <file>_<page>.png} name so existing cached pages stay valid after this change.
     */
    public static String cacheName(Document d, Integer pageNum, int dpi) {
        return dpi == DEFAULT_RENDER_DPI
                ? d.getDocfilename() + "_" + pageNum + ".png"
                : d.getDocfilename() + "_" + pageNum + "_" + dpi + "dpi.png";
    }
}
