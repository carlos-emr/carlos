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


package io.github.carlos_emr.carlos.eform.actions;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Locale;
import java.util.Optional;

import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.eform.EFormContentSecurityPolicy;
import io.github.carlos_emr.carlos.eform.util.EFormAssetContentType;
import io.github.carlos_emr.carlos.eform.util.EFormAssetResolver;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.commons.io.FilenameUtils;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.HtmlResponse;
import io.github.carlos_emr.carlos.eform.util.EFormRendererRequestAuthorization;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import io.github.carlos_emr.carlos.utility.RequestNegotiation;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

/**
 * Struts2 action that streams eform image and asset files (images, CSS, JavaScript, JSON)
 * directly to the HTTP response with the correct MIME content type.
 *
 * <p>Files are resolved relative to the configured eform image directory
 * ({@code CarlosProperties.getEformImageDirectory()}). Path traversal attempts are
 * rejected before any file I/O is performed. A name may have folders before it
 * ({@code clinic/visit.png}); see {@link EFormAssetResolver}.</p>
 *
 * <p>Supported file types include common raster image formats (PNG, JPEG, BMP, GIF, TIFF,
 * ICO, etc.), SVG, CSS, JavaScript, JSON, and HTML. An unsupported extension causes the
 * action to throw an exception rather than serving content with an ambiguous MIME type.</p>
 *
 * <p>This action is also used to serve admin-uploaded JSON catalogues (e.g.
 * {@code vaccine-brands.json}) for client-side autocomplete features.</p>
 *
 * @since 2026-03-06
 */
@PageController
public class DisplayImageController extends PageSupport {
    private static final org.apache.logging.log4j.Logger logger = MiscUtils.getLogger();
    static final String VACCINE_BRANDS_FILE = "vaccine-brands.json";
    /** Immutable WAR path holding the bundled Rich Text Letter editor assets (mirrors EFormAssetDeployer). */
    private static final String BUNDLED_EDITOR_ASSETS_PATH = "/WEB-INF/eform-assets/";
    /**
     * WAR-shipped RTL editor assets CARLOS owns outright. Mirrors {@code EFormAssetDeployer}'s
     * {@code MANAGED_ASSETS}: the deployer replaces these on startup whenever the on-disk bytes differ,
     * so the WAR copy is authoritative and serving it from the immutable path can never lose a local
     * change that was going to survive anyway. Membership is an exact-string match, so no path
     * traversal is possible.
     */
    static final java.util.Set<String> BUNDLED_EDITOR_ASSETS = java.util.Set.of("editControl2.js");

    /**
     * RTL editor assets the deployer <em>seeds</em> — written once if absent, then never touched again,
     * because a clinic is expected to customize them ({@code blank.rtl} is the default letter template
     * and typically carries clinic letterhead). These are served from the eForm image directory so that
     * customization is honoured, falling back to the WAR copy only when the file is absent.
     *
     * <p>The on-disk copies are clinic-writable and served with a no-script policy. The
     * letter editor retains same-origin access to its frame for editing, saving, and printing.</p>
     */
    static final java.util.Set<String> SEEDED_EDITOR_ASSETS = java.util.Set.of(
            "blank.rtl", "editor_help.html");

    /**
     * Identifies clinic letter templates, which the editor loads in a same-origin frame.
     */
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    static boolean isLetterTemplate(String fileName) {
        // A plain suffix test rather than FilenameUtils.getExtension (WEAK_FILENAMEUTILS): this only
        // classifies the name; path containment is enforced by getValidatedImageFile before anything
        // is read. ROOT keeps the comparison locale-independent.
        return fileName != null && fileName.toLowerCase(Locale.ROOT).endsWith(".rtl");
    }
    private final SecurityInfoManager securityInfoManager;
    private record StreamData(InputStream stream, String contentType) {}

    public DisplayImageController(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }

    // Installed eForms and saved eForm data contain the .do address. Add another such address only for
    // a form that needs it.
    @RequestMapping(path = {"/eform/displayImage", "/eform/displayImage.do"},
            method = {RequestMethod.GET, RequestMethod.POST})
    public String execute(HttpServletRequest request, HttpServletResponse response) throws Exception {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (loggedInInfo == null) {
            logger.warn("DisplayImageController rejected: no authenticated session");
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            return NONE;
        }

        String fileName = request.getParameter("imagefile");
        if (fileName == null || fileName.isBlank()) {
            // Guard before BUNDLED_EDITOR_ASSETS.contains() below: that set is a null-hostile Set.of,
            // so a missing imagefile parameter would NPE into the Struts error page instead of a
            // controlled 400. Fail closed with a bad-request response.
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Missing imagefile parameter");
            return NONE;
        }
        boolean hasEformRead = securityInfoManager.hasPrivilege(loggedInInfo, "_eform", "r", null);
        if (VACCINE_BRANDS_FILE.equals(fileName)) {
            if (!hasEformRead
                    && !securityInfoManager.hasPrivilege(loggedInInfo, "_prevention", "r", null)) {
                throw new SecurityException("missing required sec object (_eform or _prevention)");
            }
        } else if (!hasEformRead) {
            throw new SecurityException("missing required sec object (_eform)");
        }

        if (EFormAssetResolver.isInSubfolder(fileName)) {
            return serveFromSubfolder(response, fileName);
        }

        // editControl2.js is MANAGED (EFormAssetDeployer replaces it on every startup when the on-disk
        // bytes differ), so the WAR copy is authoritative by definition and serving it from the
        // immutable path costs nothing. It stays exempt from the sandbox CSP so the editor can run.
        if (BUNDLED_EDITOR_ASSETS.contains(fileName)) {
            return serveBundledEditorAsset(request, response, fileName);
        }

        // blank.rtl and editor_help.html are SEEDED, not managed: EFormAssetDeployer writes them once
        // if absent and then never touches them again, precisely because a clinic is expected to
        // customize them (blank.rtl is the default letter template and carries clinic letterhead).
        // Serving the WAR copy unconditionally therefore discarded that customization silently —
        // every new Rich Text Letter opened blank, with nothing logged. Prefer the on-disk copy and
        // fall back to the WAR only when the file is absent, which is the state of a fresh install
        // before the deployer has run.
        // Other letter templates are available from disk only and use the same no-script policy.
        if (SEEDED_EDITOR_ASSETS.contains(fileName) || isLetterTemplate(fileName)) {
            File seeded = getValidatedImageFile(fileName);
            if (!seeded.exists() || !seeded.isFile()) {
                if (SEEDED_EDITOR_ASSETS.contains(fileName)) {
                    return serveBundledEditorAsset(request, response, fileName);
                }
                logger.debug("Rich Text Letter template not found");
                response.sendError(HttpServletResponse.SC_NOT_FOUND);
                return NONE;
            }
            return serveSeededEditorDocument(request, response, seeded);
        }

        File validatedFile = getValidatedImageFile(fileName);
        if (!validatedFile.exists() || !validatedFile.isFile()) {
            if (VACCINE_BRANDS_FILE.equals(fileName) && !validatedFile.exists()) {
                return serveBundledVaccineCatalogue(request, response);
            }
            logger.debug("eForm asset not found");
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return NONE;
        }
        final StreamData data;
        try {
            data = process(response, validatedFile, fileName);
        } catch (FileNotFoundException e) {
            logger.debug("eForm asset disappeared before streaming");
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return NONE;
        } catch (IllegalArgumentException e) {
            logger.debug("eForm asset request rejected (unsupported type)");
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, e.getMessage());
            return NONE;
        }
        String contentType = data.contentType();
        try (InputStream stream = data.stream()) {
            if (RequestNegotiation.isHtmlContentType(contentType)) {
                // HtmlResponse owns the content type and charset for writer-backed HTML so the
                // logout listener remains injectable and charset handling stays centralized.
                // LogoutBroadcastFilter can only append the cross-window logout listener to writer-backed HTML.
                HtmlResponse.writeStoredHtml(response, contentType, stream);
                return NONE;
            }
            response.setContentType(contentType);
            OutputStream outputStream = response.getOutputStream();
            stream.transferTo(outputStream);
            return NONE;
        } catch (IOException | IllegalStateException e) {
            logger.error("Error streaming eform image to response: {}", LogSafe.exceptionTrace(e));
            if (!response.isCommitted()) {
                response.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            }
            return NONE;
        }
    }

    /** Streams exactly the file that the name gives. A file with that name in another folder is no substitute. */
    private String serveFromSubfolder(HttpServletResponse response, String relativeName) throws IOException {
        EFormAssetResolver.validateName(relativeName);
        Optional<String> contentType = EFormAssetResolver.contentTypeInSubfolder(relativeName);
        if (contentType.isEmpty()) {
            logger.debug("eForm asset request rejected (unsupported type in a subfolder)");
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Unsupported eform asset type");
            return NONE;
        }
        Optional<EFormAssetResolver.OpenAsset> found = EFormAssetResolver.openInSubfolder(relativeName);
        if (found.isEmpty()) {
            logger.debug("eForm asset not found");
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return NONE;
        }
        try (EFormAssetResolver.OpenAsset asset = found.get()) {
            setAssetHeaders(response, contentType.get(), EFormAssetResolver.fileNameOf(relativeName));
            asset.content().transferTo(response.getOutputStream());
        } catch (IOException | IllegalStateException e) {
            logger.error("Error streaming eform image to response: {}", LogSafe.exceptionTrace(e));
            if (!response.isCommitted()) {
                response.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            }
        }
        return NONE;
    }

    /**
     * A clinic override is optional. Serve the shipped catalogue when absent so
     * every fresh-install prevention view does not generate a browser 404 before
     * its client-side fallback. Authorization and path validation ran above;
     * an existing custom file still wins, and other missing assets remain 404.
     */
    private String serveBundledVaccineCatalogue(HttpServletRequest request, HttpServletResponse response)
            throws IOException {
        try (InputStream stream = request.getServletContext()
                .getResourceAsStream("/prevention/vaccine-brands.json")) {
            if (stream == null) {
                response.sendError(HttpServletResponse.SC_NOT_FOUND);
                return NONE;
            }
            response.setHeader("X-Content-Type-Options", "nosniff");
            response.setContentType("application/json");
            stream.transferTo(response.getOutputStream());
        }
        return NONE;
    }

    /**
     * Streams a clinic-customizable seeded editor asset ({@link #SEEDED_EDITOR_ASSETS}) from the eForm
     * image directory, honouring any local customization the deployer deliberately preserved.
     *
     * <p>Stream the bytes to keep CSRF script injection out of the document and set the request
     * attribute to suppress logout script injection. The parent editor keeps both features.</p>
     *
     * @param file the validated on-disk HTML document, already confirmed to exist by the caller
     */
    private String serveSeededEditorDocument(HttpServletRequest request, HttpServletResponse response,
            File file) throws IOException {
        response.setHeader("X-Content-Type-Options", "nosniff");
        response.setHeader("Content-Security-Policy", EFormContentSecurityPolicy.STORED_EDITOR_DOCUMENT);
        request.setAttribute(EFormRendererRequestAuthorization.SKIP_HTML_INJECTION_ATTRIBUTE, Boolean.TRUE);
        response.setContentType(HtmlResponse.DEFAULT_HTML_CONTENT_TYPE_WITH_CHARSET);
        try (InputStream stream = new FileInputStream(file)) {
            stream.transferTo(response.getOutputStream());
        }
        return NONE;
    }

    /**
     * Streams a bundled RTL editor asset ({@link #BUNDLED_EDITOR_ASSETS}) from the immutable WAR path,
     * and serves as the fallback for a {@link #SEEDED_EDITOR_ASSETS} file that is not yet on disk.
     * {@code fileName} is already an exact match against a fixed set, so the resource path cannot be
     * traversed. These immutable resources are served with {@code nosniff}.
     */
    private String serveBundledEditorAsset(HttpServletRequest request, HttpServletResponse response,
            String fileName) throws IOException {
        String contentType = EFormAssetContentType.forFilename(fileName)
                .orElseThrow(() -> new IllegalArgumentException("Unsupported eform asset type"));
        response.setHeader("X-Content-Type-Options", "nosniff");
        try (InputStream stream = request.getServletContext().getResourceAsStream(BUNDLED_EDITOR_ASSETS_PATH + fileName)) {
            if (stream == null) {
                logger.debug("Bundled eForm editor asset missing from WAR");
                response.sendError(HttpServletResponse.SC_NOT_FOUND);
                return NONE;
            }
            if (RequestNegotiation.isHtmlContentType(contentType)) {
                HtmlResponse.writeStoredHtml(response, contentType, stream);
            } else {
                response.setContentType(contentType);
                stream.transferTo(response.getOutputStream());
            }
        }
        return NONE;
    }

    // FindSecBugs PATH_TRAVERSAL_IN: path validated for directory containment via PathValidationUtils before use
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN", justification = "path validated for directory containment via PathValidationUtils before use")
    private File getValidatedImageFile(String fileName) throws Exception {
        if (fileName == null || fileName.isEmpty()) {
            throw new IllegalArgumentException("imagefile parameter is required");
        }

        validateRequestedFileName(fileName);

        String home_dir = CarlosProperties.getInstance().getEformImageDirectory();
        File directory = new File(home_dir);
        if (!directory.exists()) {
            throw new Exception("Directory: " + home_dir + " does not exist");
        }

        return PathValidationUtils.validatePath(fileName, directory);
    }

    private void validateRequestedFileName(String fileName) {
        if (!fileName.equals(FilenameUtils.getName(fileName))) {
            logger.warn("Path traversal attempt in imagefile parameter"); // NOSONAR javasecurity:S5145 — sanitized with LogSafe
            throw new SecurityException("Path traversal detected in imagefile parameter");
        }
    }

    StreamData process(HttpServletResponse response, File file, String fileName) throws IOException {
        String contentType = resolveContentType(file);
        setAssetHeaders(response, contentType, fileName);

        InputStream fileStream = new FileInputStream(file);
        return new StreamData(fileStream, contentType);
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    private void setAssetHeaders(HttpServletResponse response, String contentType, String fileName) {
        // nosniff: the declared allowlist type is the contract; a browser second-guessing bytes
        // into a scriptable type is never wanted on an asset route.
        response.setHeader("X-Content-Type-Options", "nosniff");
        if (RequestNegotiation.isHtmlContentType(contentType) || "image/svg+xml".equalsIgnoreCase(contentType)) {
            // The sandbox disables active behavior in stored HTML and SVG assets.
            // Editor documents use the same-origin, no-script policy before reaching this path.
            response.setHeader("Content-Security-Policy", "sandbox");
        }
        response.setContentType(contentType);
        response.setHeader("Content-disposition", "inline; filename=\"" + sanitizeHeaderValue(fileName) + "\"");
    }

    private String resolveContentType(File file) {
        // Shared with EFormRenderAssetServlet: EFormAssetContentType owns the
        // allowlist AND the extension parsing/lowercasing, so the paths cannot drift on either.
        return EFormAssetContentType.forFilename(file.getName())
                .orElseThrow(() -> new IllegalArgumentException("Unsupported eform asset type"));
    }

    /**
     * Sanitizes a header value to prevent HTTP response splitting attacks.
     * Removes all control characters including CR (\r) and LF (\n) that could
     * be used to inject additional headers or split the HTTP response.
     * 
     * @param value The header value to sanitize
     * @return The sanitized header value safe for use in HTTP headers
     */
    private String sanitizeHeaderValue(String value) {
        if (value == null) {
            return "";
        }
        
        // Remove all control characters including CR (\r) and LF (\n)
        // This prevents HTTP response splitting attacks
        // Also remove other control characters that could cause issues
        String sanitized = value
            .replaceAll("[\r\n\u0000-\u001F\u007F-\u009F]", "")  // Control chars
            .replaceAll("[\"';]", "");  // Quotes and semicolons

        // Ensure the filename is not empty after sanitization
        if (sanitized.trim().isEmpty()) {
            return "image";
        }
        
        return sanitized;
    }

    // FindSecBugs PATH_TRAVERSAL_IN: path validated for directory containment via PathValidationUtils before use
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN", justification = "path validated for directory containment via PathValidationUtils before use")
    public static File getImageFile(String imageFileName) throws Exception {
        String home_dir = CarlosProperties.getInstance().getEformImageDirectory();
        File directory = new File(home_dir);
        if (!directory.exists()) {
            throw new Exception("Directory: " + home_dir + " does not exist");
        }
        return PathValidationUtils.validatePath(imageFileName, directory);
    }

    /**
     * Process only files under dir
     * This method used to list images for eform generator
     */
    // FindSecBugs PATH_TRAVERSAL_IN: path derived from trusted configuration/constant/DB value, not user-controllable input
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN", justification = "path derived from trusted configuration/constant/DB value, not user-controllable input")
    public String[] visitAllFiles(File dir) {
        String[] children = null;
        if (dir.isDirectory()) {
            children = dir.list();
            for (int i = 0; i < children.length; i++) {
                visitAllFiles(new File(dir, children[i]));
            }
        }
        return children;
    }

    public static String[] getRichTextLetterTemplates(File dir) {
        ArrayList<String> results = getFiles(dir, ".*(rtl)$", null);
        return results.toArray(new String[0]);
    }

    public static ArrayList<String> getFiles(File dir, String ext, ArrayList<String> files) {
        if (files == null) {
            files = new ArrayList<String>();
        }
        if (dir.isDirectory()) {
            for (String fileName : dir.list()) {
                if (fileName.toLowerCase().matches(ext)) {
                    files.add(fileName);
                }
            }
        }
        return files;
    }
}
