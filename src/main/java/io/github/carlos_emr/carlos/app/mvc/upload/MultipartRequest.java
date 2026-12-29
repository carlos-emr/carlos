/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc.upload;

import java.io.File;
import java.nio.file.Path;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import jakarta.servlet.ServletContext;
import jakarta.servlet.http.HttpServletRequest;

import org.springframework.http.HttpHeaders;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.multipart.support.AbstractMultipartHttpServletRequest;
import org.springframework.web.util.WebUtils;

import io.github.carlos_emr.carlos.app.MultiReadHttpServletRequest;

/**
 * A posted form with files, on its way to a controller.
 *
 * <p>Its text fields are request parameters like any other, as {@link MultiReadHttpServletRequest}
 * has read them for the filters. Its files are stored when somebody first asks for them. That is
 * after the address was found and the right of the user checked, and not at all when the handler takes
 * no file.</p>
 *
 * @since 2026-12-28
 */
public final class MultipartRequest extends AbstractMultipartHttpServletRequest implements AutoCloseable {

    private static final Set<String> FORM_WITH_FILES = Set.of("multipart/form-data");

    private final MultiReadHttpServletRequest body;
    private StoredFiles files;
    private boolean offered = true;

    private MultipartRequest(HttpServletRequest request, MultiReadHttpServletRequest body) {
        super(request);
        this.body = body;
    }

    /** Whether the request is a posted form with files that has no {@code MultipartRequest} yet. */
    public static boolean isNeededFor(HttpServletRequest request) {
        return "POST".equals(request.getMethod()) && ContentType.isOneOf(request.getContentType(), FORM_WITH_FILES)
                && of(request) == null;
    }

    /**
     * Wraps a posted form with files. Nothing is read yet.
     *
     * @return the request to go on with; it must be closed to delete the files
     */
    public static MultipartRequest around(HttpServletRequest request) {
        MultiReadHttpServletRequest body = WebUtils.getNativeRequest(request, MultiReadHttpServletRequest.class);
        if (body == null) {
            // The filter that checks the token leaves requests alone that need none.
            body = new MultiReadHttpServletRequest(request);
            return new MultipartRequest(body, body);
        }
        return new MultipartRequest(request, body);
    }

    /** The form a request carries, also below other wrappers, or {@code null}. */
    public static MultipartRequest of(HttpServletRequest request) {
        return WebUtils.getNativeRequest(request, MultipartRequest.class);
    }

    /** Why nothing of the form may be used; empty if it arrived complete. Does not look at the files. */
    public Optional<UploadRefusal> refusal() {
        return body.texts().refusal();
    }

    /** What was refused, the whole form or single files; empty if everything can be used. */
    public List<UploadRefusal> refusals() {
        return refusal().map(List::of).orElseGet(() -> stored().refusals());
    }

    /** The accepted files in the order they were sent. */
    public List<UploadedFile> files() {
        return refusal().isPresent() ? List.of() : Collections.unmodifiableList(stored().accepted());
    }

    private StoredFiles stored() {
        if (files == null) {
            // Controllers check that an upload lies in the container's directory for this application.
            Path directory = ((File) getServletContext().getAttribute(ServletContext.TEMPDIR)).toPath();
            files = StoredFiles.of(body, directory);
        }
        return files;
    }

    /**
     * Says whether the handler that comes next takes files. Spring looks among the files for every
     * argument, also for a text, and would have them stored, or fail on an empty one, for a handler
     * that has never heard of them.
     */
    public void offerFiles(boolean wanted) {
        offered = wanted;
    }

    @Override
    protected MultiValueMap<String, MultipartFile> getMultipartFiles() {
        return offered ? super.getMultipartFiles() : new LinkedMultiValueMap<>();
    }

    /**
     * Called by Spring when a handler needs a file. A file that was refused is reported here, where
     * the handler is known, so that its controller can answer.
     */
    @Override
    protected void initializeMultipart() {
        List<UploadRefusal> refusals = refusals();
        if (!refusals.isEmpty()) {
            throw new UploadRefusedException(refusals);
        }
        MultiValueMap<String, MultipartFile> byField = new LinkedMultiValueMap<>();
        stored().accepted().forEach(file -> byField.add(file.getName(), file));
        setMultipartFiles(byField);
    }

    @Override
    public String getMultipartContentType(String field) {
        MultipartFile file = getFile(field);
        return file == null ? null : file.getContentType();
    }

    @Override
    public HttpHeaders getMultipartHeaders(String field) {
        String contentType = getMultipartContentType(field);
        if (contentType == null) {
            return null;
        }
        HttpHeaders headers = new HttpHeaders();
        headers.set(HttpHeaders.CONTENT_TYPE, contentType);
        return headers;
    }

    /** Deletes the temporary files. */
    @Override
    public void close() {
        if (files != null) {
            files.delete();
        }
    }
}
