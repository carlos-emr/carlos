/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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


package io.github.carlos_emr.carlos.report.data;

import java.util.ArrayList;
import java.util.Date;
import java.util.Hashtable;

import io.github.carlos_emr.carlos.commn.dao.LogLettersDao;
import io.github.carlos_emr.carlos.commn.dao.ReportLettersDao;
import io.github.carlos_emr.carlos.commn.model.LogLetters;
import io.github.carlos_emr.carlos.commn.model.ReportLetters;
import io.github.carlos_emr.carlos.report.letter.PatientLetterTemplateParser;
import io.github.carlos_emr.carlos.report.letter.PatientLetterTokenLoader;
import io.github.carlos_emr.carlos.utility.SpringUtils;

/**
 * Manages stored patient letter template records and generation logs.
 *
 * @since 2006-11-06
 */
public class ManageLetters {

    private ReportLettersDao reportLettersDao = SpringUtils.getBean(ReportLettersDao.class);
    private LogLettersDao logLettersDao = SpringUtils.getBean(LogLettersDao.class);

    public ManageLetters() {
    }

    //method to save a new report
    public void saveReport(String providerNo, String reportName, String fileName, byte[] in) {
        ReportLetters r = new ReportLetters();
        r.setProviderNo(providerNo);
        r.setReportName(reportName);
        r.setFileName(fileName);
        r.setReportFile(in);
        r.setDateTime(new Date());
        r.setArchive("0");
        reportLettersDao.persist(r);
    }

    /**
     * Archives a letter template: Manage Letters and Generate Letters stop listing it, and the row
     * and its file are kept.
     *
     * @param id the report_letters id
     * @return true when the template exists and was archived (again, if it already was); false
     *         when no template has that id
     */
    public boolean archiveReport(int id) {
        ReportLetters r = reportLettersDao.find(id);
        if (r == null) {
            return false;
        }
        r.setArchive("1");
        reportLettersDao.merge(r);
        return true;
    }

    //method to list active reports
    public ArrayList<Hashtable<String, Object>> getActiveReportList() {

        ArrayList<Hashtable<String, Object>> list = new ArrayList<Hashtable<String, Object>>();
        PatientLetterTemplateParser parser = new PatientLetterTemplateParser(
                SpringUtils.getBean(PatientLetterTokenLoader.class).knownTokens());

        for (ReportLetters l : reportLettersDao.findCurrent()) {
            Hashtable<String, Object> h = new Hashtable<String, Object>();
            h.put("ID", l.getId().toString());
            h.put("provider_no", l.getProviderNo());
            h.put("report_name", l.getReportName());
            h.put("file_name", l.getFileName());
            h.put("date_time", l.getDateTime());
            h.put("usable", Boolean.valueOf(parser.accepts(l.getReportFile())));
            list.add(h);
        }
        return list;
    }

    public void logLetterCreated(String providerNo, String reportId, String[] demos) {
        LogLetters l = new LogLetters();
        l.setProviderNo(providerNo);
        l.setReportId(Integer.parseInt(reportId));
        l.setLog(serializeDemographic(demos));
        l.setDateTime(new Date());
        logLettersDao.persist(l);
    }

    private String serializeDemographic(String[] demos) {
        StringBuilder serialString = new StringBuilder();
        if (demos != null) {
            for (int i = 0; i < demos.length; i++) {
                serialString.append(demos[i]);
                if (i < (demos.length - 1)) {
                    serialString.append(",");
                }
            }
        }
        return serialString.toString();
    }

}
