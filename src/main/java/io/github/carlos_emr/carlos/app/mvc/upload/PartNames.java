/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc.upload;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.apache.commons.fileupload2.core.AbstractFileUpload;
import org.apache.commons.fileupload2.core.FileItemHeaders;
import org.apache.commons.fileupload2.core.ParameterParser;
import org.apache.commons.lang3.Strings;

import io.github.carlos_emr.carlos.app.mvc.upload.MultipartParts.RefusedBodyException;

/**
 * The names a part of a posted form gives itself in its {@code Content-Disposition} header.
 *
 * <p>A firewall in front of the application decides by these names which rules a text has to pass. A
 * header with two of them is therefore refused, as is a field name in code or with a control character.
 * Any other field name is taken as it was sent, with the blanks at its edges, as the firewall and a form
 * without files have it; only a field whose name is nothing but blanks is passed over. Browsers write both
 * names as they are, in quotes.</p>
 *
 * <p>One difference is left. The firewall takes a backslash away that stands before a quote or another
 * backslash. Here it stays, because browsers send it as a part of the name. For the firewall such a name
 * still has a quote or a backslash, and none of its rules for forms names a field with one.</p>
 *
 * @param field the name of the form field; {@code null} if the part has none
 * @param file  the name of the file; {@code null} for a text, and empty for a file input left empty
 * @since 2026-12-31
 */
record PartNames(String field, String file) {

    private static final PartNames NONE = new PartNames(null, null);

    /** One parameter with the semicolon in front of it. A quote may follow a backslash inside the quotes. */
    private static final Pattern PARAMETER = Pattern.compile("[ \\t]*+;[ \\t]*+(" + MultipartBoundary.UNQUOTED_WORD
            + ")[ \\t]*+=[ \\t]*+(?:\"((?:[^\"\\\\]|\\\\.)*+)\"|([^ \\t;\"]*+))", Pattern.DOTALL);

    private static final Pattern CONTROL_CHARACTER = Pattern.compile("\\p{Cntrl}");

    private static final String FIELD = "name";
    private static final String FILE = "filename";
    /** The same in code (RFC 5987). Some programs send it alone, others behind the plain one. */
    private static final String CODED_FILE = FILE + "*";

    /** @throws RefusedBodyException if the header is out of order */
    static PartNames of(FileItemHeaders headers) {
        Iterator<String> dispositions = headers.getHeaders(AbstractFileUpload.CONTENT_DISPOSITION);
        if (!dispositions.hasNext()) {
            return NONE;
        }
        String disposition = dispositions.next();
        if (dispositions.hasNext()) {
            throw refused();
        }
        if (!Strings.CI.startsWith(disposition, AbstractFileUpload.FORM_DATA)) {
            return NONE;
        }
        Map<String, String> sent = parameters(disposition);
        String field = sent.get(FIELD);
        if (field != null
                && (CONTROL_CHARACTER.matcher(field).find() || !field.trim().equals(decoded(FIELD, field)))) {
            throw refused();
        }
        // Where both are sent, the firewall looks at the plain one alone.
        return new PartNames(field, sent.containsKey(FILE)
                ? decoded(FILE, sent.get(FILE)) : decoded(CODED_FILE, sent.get(CODED_FILE)));
    }

    /** The parameters by their names in lower case, with their values as they were sent, but without the quotes. */
    private static Map<String, String> parameters(String disposition) {
        Map<String, String> sent = new HashMap<>();
        Matcher parameter = PARAMETER.matcher(disposition);
        int end = Strings.CS.removeEnd(disposition, ";").length();
        for (int next = AbstractFileUpload.FORM_DATA.length(); next < end; next = parameter.end()) {
            if (!parameter.region(next, end).lookingAt()) {
                throw refused();
            }
            String name = parameter.group(1).toLowerCase(Locale.ROOT);
            // "name*" for one in code, or "name*0" and "filename*0" for the first piece of one.
            boolean another = name.startsWith(FIELD + "*") || name.startsWith(CODED_FILE) && !name.equals(CODED_FILE);
            String value = parameter.group(2) == null ? parameter.group(3) : parameter.group(2);
            if (another || sent.put(name, value) != null) {
                throw refused();
            }
        }
        return sent;
    }

    /**
     * A name as the library reads a file's, from the text between the quotes. A NUL character is looked for
     * before the blanks around the name are taken off, because it would go with them: some programs end
     * a text there and others drop it, so they would see different names.
     */
    private static String decoded(String parameter, String text) {
        if (text == null) {
            return null;
        }
        String name = new ParameterParser().parse(parameter + "=\"" + text + "\"", ';')
                .get(Strings.CS.removeEnd(parameter, "*"));
        if (name == null) {
            return "";
        }
        if (name.indexOf('\0') >= 0) {
            throw refused();
        }
        return name.trim();
    }

    private static RefusedBodyException refused() {
        return new RefusedBodyException(null, UploadRefusal.UNREADABLE);
    }
}
