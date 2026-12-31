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
package io.github.carlos_emr.carlos.form.service;

import io.github.carlos_emr.carlos.eform.service.EFormArchiveService;
import io.github.carlos_emr.carlos.util.JDBCUtil;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import org.apache.commons.io.FileUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.util.List;
import java.util.regex.Pattern;
import java.util.zip.ZipException;
import java.util.zip.ZipFile;

/**
 * Imports an archive that an administrator sends. Exported eForms go into the library of eForms; any other archive holds
 * records of the forms of patients, one in each file, which go into the tables of these forms.
 */
@Service
public class FormArchiveImportService {

    /** The archive cannot be read, or one of its records cannot be stored. */
    public static final String UNREADABLE = "form.xmlUpload.legacyFailure";

    private static final Logger LOG = MiscUtils.getLogger();
    /** The file that describes an exported eForm. Other programs than CARLOS write archives with other separators. */
    private static final Pattern EFORM_DESCRIPTION =
            Pattern.compile("(?:.*[/\\\\])?eform\\.properties", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    private final FormXmlImportService records;
    private final EFormArchiveService eForms;

    public FormArchiveImportService(FormXmlImportService records, EFormArchiveService eForms) {
        this.records = records;
        this.eForms = eForms;
    }

    /**
     * Something that the administrator has to know.
     *
     * @param key  the text, or null if {@code text} is the whole message
     * @param text what is named in the text, or the message
     */
    public record Problem(String key, String text) {
    }

    /** @return what was not imported and why; empty if everything was */
    public List<Problem> importArchive(InputStream content) throws IOException {
        File archive = PathValidationUtils.createSecureTempFile("tmp", ".zip");
        try {
            FileUtils.copyToFile(content, archive);
            return importFile(archive);
        } finally {
            delete(archive);
        }
    }

    private List<Problem> importFile(File archive) throws IOException {
        ZipFile opened;
        try {
            opened = new ZipFile(archive);
        } catch (ZipException _) {
            return List.of(new Problem(UNREADABLE, null));
        }
        try (ZipFile zip = opened) {
            boolean eForms = zip.stream().anyMatch(entry -> EFORM_DESCRIPTION.matcher(entry.getName()).matches());
            return eForms ? importEForms(archive) : importRecords(zip);
        }
    }

    private List<Problem> importEForms(File archive) {
        try (InputStream content = Files.newInputStream(archive.toPath())) {
            return eForms.importForms(content).stream().map(text -> new Problem(null, text)).toList();
        } catch (SecurityException refused) {
            throw refused;
        } catch (Exception failure) {
            LOG.error("An archive of eForms could not be imported: {}", LogSafe.exceptionTrace(failure));
            return List.of(new Problem("form.xmlUpload.failure", null));
        }
    }

    private List<Problem> importRecords(ZipFile archive) throws IOException {
        try {
            return records.importArchive(archive) == 0 ? List.of(new Problem("form.xmlUpload.legacyEmpty", null)) : List.of();
        } catch (FormXmlImportService.NotImportable refused) {
            LOG.warn("An archive was refused: it has records of an installed form");
            return List.of(new Problem("form.xmlUpload.notImportable", refused.table()));
        } catch (JDBCUtil.XmlImportException | RuntimeException failure) {
            LOG.error("An archive of form records could not be imported, none was stored: {}",
                    LogSafe.exceptionTrace(failure));
            return List.of(new Problem(UNREADABLE, null));
        }
    }

    private static void delete(File archive) {
        try {
            Files.deleteIfExists(archive.toPath());
        } catch (IOException failure) {
            archive.deleteOnExit();
            LOG.warn("The cleanup of an imported archive failed, the file goes at the JVM exit: {}",
                    LogSafe.exceptionTrace(failure));
        }
    }
}
