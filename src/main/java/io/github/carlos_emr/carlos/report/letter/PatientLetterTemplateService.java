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

package io.github.carlos_emr.carlos.report.letter;

import java.util.Date;
import java.util.List;
import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.commn.dao.LogLettersDao;
import io.github.carlos_emr.carlos.commn.dao.ReportLettersDao;
import io.github.carlos_emr.carlos.commn.model.LogLetters;
import io.github.carlos_emr.carlos.commn.model.ReportLetters;

import static java.nio.charset.StandardCharsets.UTF_8;

/**
 * The stored letter templates, and the log of the letters that were made from them.
 *
 * <p>A stored file is never trusted: whoever wants to print from it reads it through {@link #read(byte[])} again.</p>
 *
 * @since 2006-11-06
 */
@Service
public class PatientLetterTemplateService {

    private static final String IN_USE = "0";
    private static final String ARCHIVED = "1";

    private final ReportLettersDao templates;
    private final LogLettersDao letters;
    private final PatientLetterTokenLoader placeholders;

    public PatientLetterTemplateService(ReportLettersDao templates, LogLettersDao letters,
            PatientLetterTokenLoader placeholders) {
        this.templates = templates;
        this.letters = letters;
        this.placeholders = placeholders;
    }

    /**
     * A template as the lists show it.
     *
     * @param stored when it was uploaded
     * @param usable whether letters can be printed from it; an older file has to be replaced first
     */
    public record ListedTemplate(int id, String providerNo, String name, String fileName, Date stored, boolean usable) {
    }

    /** The templates that were not archived, the oldest first. */
    @Transactional(readOnly = true)
    public List<ListedTemplate> list() {
        PatientLetterTemplateParser parser = parser();
        return templates.findCurrent().stream()
                .map(template -> new ListedTemplate(template.getId(), template.getProviderNo(), template.getReportName(),
                        template.getFileName(), template.getDateTime(), parser.accepts(template.getReportFile())))
                .toList();
    }

    /** The templates from which letters can be printed. */
    @Transactional(readOnly = true)
    public List<ListedTemplate> listUsable() {
        return list().stream().filter(ListedTemplate::usable).toList();
    }

    /** The names that a template may use between <code>${</code> and <code>}</code>, in the order of the alphabet. */
    public List<String> placeholders() {
        return placeholders.knownTokens().stream().sorted().toList();
    }

    /** @return the template with its file; empty if there is none with this number, or if it is archived */
    @Transactional(readOnly = true)
    public Optional<ReportLetters> find(int id) {
        return Optional.ofNullable(templates.find(id))
                .filter(template -> !ARCHIVED.equals(template.getArchive()) && template.getReportFile() != null);
    }

    /**
     * Reads a file that was uploaded, or that is stored.
     *
     * @throws PatientLetterTemplateException if it holds something that a letter may not contain
     */
    public PatientLetterTemplateDto read(byte[] file) throws PatientLetterTemplateException {
        return parser().parse(file);
    }

    /** @param template what {@link #read(byte[])} accepted; the bytes that were uploaded are never stored */
    @Transactional
    public void add(String providerNo, String name, String fileName, PatientLetterTemplateDto template) {
        ReportLetters row = new ReportLetters();
        row.setProviderNo(providerNo);
        row.setReportName(name);
        row.setFileName(fileName);
        row.setReportFile(template.canonicalHtml().getBytes(UTF_8));
        row.setDateTime(new Date());
        row.setArchive(IN_USE);
        templates.persist(row);
    }

    /**
     * Takes a template off the lists. The row and its file are kept.
     *
     * @return whether there is a template with this number; one that is archived already stays archived
     */
    @Transactional
    public boolean archive(int id) {
        ReportLetters template = templates.find(id);
        if (template == null) {
            return false;
        }
        template.setArchive(ARCHIVED);
        templates.merge(template);
        return true;
    }

    /** Records that letters were made. It joins the transaction that files the letters. */
    @Transactional
    public void recordLetters(String providerNo, int id, List<String> patients) {
        LogLetters entry = new LogLetters();
        entry.setProviderNo(providerNo);
        entry.setReportId(id);
        entry.setLog(String.join(",", patients));
        entry.setDateTime(new Date());
        letters.persist(entry);
    }

    private PatientLetterTemplateParser parser() {
        return new PatientLetterTemplateParser(placeholders.knownTokens());
    }
}
