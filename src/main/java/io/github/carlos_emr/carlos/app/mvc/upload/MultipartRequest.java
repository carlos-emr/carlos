/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc.upload;

import java.io.File;
import java.nio.file.Path;
import java.util.Collections;
import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import jakarta.servlet.ServletContext;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;

import org.springframework.web.util.WebUtils;

/**
 * A posted form with files, with its text fields as request parameters.
 *
 * <p>A field of the form replaces a parameter of the same name in the address; it is not added to
 * it. Every other name is asked from the request underneath each time, because a forward can add
 * parameters later.</p>
 *
 * @since 2026-12-28
 */
public final class MultipartRequest extends HttpServletRequestWrapper implements AutoCloseable {

    private static final String FORM_WITH_FILES = "multipart/form-data";

    private final MultipartReader form;

    private MultipartRequest(HttpServletRequest request, MultipartReader form) {
        super(request);
        this.form = form;
    }

    /** Whether the request is a posted form with files that nobody has read yet. */
    public static boolean isNeededFor(HttpServletRequest request) {
        return "POST".equals(request.getMethod()) && isFormWithFiles(request.getContentType())
                && of(request) == null;
    }

    /**
     * Reads the body of a posted form with files.
     *
     * @return the request to go on with; it must be closed to delete the files
     */
    public static MultipartRequest read(HttpServletRequest request) {
        // Controllers check that an upload lies in the container's directory for this application.
        File directory = (File) request.getServletContext().getAttribute(ServletContext.TEMPDIR);
        return read(request, directory.toPath());
    }

    static MultipartRequest read(HttpServletRequest request, Path directory) {
        MultipartReader form = new MultipartReader(directory);
        form.read(request);
        return new MultipartRequest(request, form);
    }

    /** The form a request carries, also below other wrappers, or {@code null}. */
    public static MultipartRequest of(HttpServletRequest request) {
        return WebUtils.getNativeRequest(request, MultipartRequest.class);
    }

    private static boolean isFormWithFiles(String contentType) {
        if (contentType == null) {
            return false;
        }
        int end = contentType.indexOf(';');
        String type = end < 0 ? contentType : contentType.substring(0, end);
        return FORM_WITH_FILES.equals(type.trim().toLowerCase(Locale.ROOT));
    }

    /** The accepted files in the order they were sent. */
    public List<UploadedFile> files() {
        return Collections.unmodifiableList(form.files());
    }

    /** What was refused; empty when everything arrived. */
    public List<UploadRefusal> refusals() {
        return Collections.unmodifiableList(form.refusals());
    }

    /** Deletes the temporary files. */
    @Override
    public void close() {
        form.deleteFiles();
    }

    @Override
    public String getParameter(String name) {
        List<String> texts = form.texts().get(name);
        return texts == null ? super.getParameter(name) : texts.get(0);
    }

    @Override
    public String[] getParameterValues(String name) {
        List<String> texts = form.texts().get(name);
        return texts == null ? super.getParameterValues(name) : texts.toArray(String[]::new);
    }

    @Override
    public Enumeration<String> getParameterNames() {
        return Collections.enumeration(names());
    }

    @Override
    public Map<String, String[]> getParameterMap() {
        Map<String, String[]> parameters = new LinkedHashMap<>();
        for (String name : names()) {
            parameters.put(name, getParameterValues(name));
        }
        return Collections.unmodifiableMap(parameters);
    }

    private Set<String> names() {
        Set<String> names = new LinkedHashSet<>(form.texts().keySet());
        names.addAll(Collections.list(super.getParameterNames()));
        return names;
    }
}
