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
 * Modifications by CARLOS Contributors, 2026: rewritten from PrintReferralLabel2Action.java.
 */
package io.github.carlos_emr.carlos.commn.service;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.db.ReportSession;
import io.github.carlos_emr.carlos.util.ConcatPDF;
import io.github.carlos_emr.carlos.utility.ReportRun;
import net.sf.jasperreports.engine.JRException;
import net.sf.jasperreports.engine.JasperCompileManager;
import net.sf.jasperreports.engine.JasperExportManager;
import net.sf.jasperreports.engine.JasperFillManager;
import net.sf.jasperreports.engine.JasperPrint;
import net.sf.jasperreports.engine.JasperReport;
import net.sf.jasperreports.engine.query.JRJdbcQueryExecuterFactory;

/** Makes the labels of referral doctors as one PDF. If one of them cannot be made, there is none. */
@Service
public class ReferralLabelPdfService {

    private static final String QUERY_TIMEOUT = JRJdbcQueryExecuterFactory.PROPERTY_JDBC_QUERY_TIMEOUT;
    private static final int DEFAULT_QUERY_TIMEOUT_SECONDS = 30;

    /** A doctor of whom a label was wanted is gone from the directory. */
    public static final class UnknownDoctorException extends RuntimeException {
        private static final long serialVersionUID = 1L;
    }

    /** @throws UnknownDoctorException if the directory has no such doctor */
    public byte[] labels(List<Integer> doctors) throws IOException, JRException, SQLException {
        JasperReport template = template();
        List<Object> labels = new ArrayList<>();
        // One database session for all labels.
        ReportRun.<Void, JRException>call(() -> {
            for (int doctor : doctors) {
                labels.add(new ByteArrayInputStream(label(template, doctor)));
            }
            return null;
        });
        ByteArrayOutputStream pdf = new ByteArrayOutputStream();
        ConcatPDF.concatRequired(labels, pdf);
        return pdf.toByteArray();
    }

    /** A clinic can have a template of its own. One that cannot be read is an error, or its labels would change unnoticed. */
    JasperReport template() throws IOException, JRException {
        Path ownTemplate = Path.of(System.getProperty("user.home"), "reflabel.xml");
        try (InputStream template = Files.notExists(ownTemplate)
                ? getClass().getResourceAsStream("/org/oscarehr/common/web/reflabel.xml")
                : new FileInputStream(ownTemplate.toFile())) {
            if (template == null) {
                throw new IOException("Referral label template is unavailable");
            }
            return JasperCompileManager.compileReport(template);
        }
    }

    byte[] label(JasperReport template, int doctor) throws JRException {
        if (template.getProperty(QUERY_TIMEOUT) == null) {
            template.setProperty(QUERY_TIMEOUT, String.valueOf(DEFAULT_QUERY_TIMEOUT_SECONDS));
        }
        JasperPrint print;
        try (var session = ReportSession.open(template.getProperty(QUERY_TIMEOUT), DEFAULT_QUERY_TIMEOUT_SECONDS)) {
            print = JasperFillManager.fillReport(template,
                    new HashMap<>(Map.of("billingreferral_no", String.valueOf(doctor))), session.connection());
        } catch (SQLException failure) {
            throw new JRException(failure);
        }
        if (print.getPages().isEmpty()) {
            throw new UnknownDoctorException();
        }
        return JasperExportManager.exportReportToPdf(print);
    }
}
