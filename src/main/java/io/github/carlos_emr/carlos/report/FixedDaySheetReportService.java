/* Copyright (c) 2026 CARLOS Contributors. GPL-3.0-or-later. */
package io.github.carlos_emr.carlos.report;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import jakarta.servlet.http.HttpServletResponse;
import net.sf.jasperreports.engine.JRException;
import net.sf.jasperreports.engine.JasperCompileManager;
import net.sf.jasperreports.engine.JasperExportManager;
import net.sf.jasperreports.engine.JasperFillManager;
import net.sf.jasperreports.engine.JasperPrint;
import io.github.carlos_emr.carlos.commn.dao.FixedJasperReportDao;
import io.github.carlos_emr.carlos.demographic.PatientReadAccess;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.report.data.ReportCohortAccessResolver;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The controller authorizes first; this service loads detached rows, applies patient lockout
 * and site/team access privacy filtering (source #6628), and renders the fixed template.
 */
@Service
@Transactional(propagation = Propagation.NOT_SUPPORTED)
public class FixedDaySheetReportService {
    private final FixedJasperReportDao reports;
    private final SecurityInfoManager securityInfoManager;
    private final ReportCohortAccessResolver cohortAccessResolver;

    @Autowired
    public FixedDaySheetReportService(FixedJasperReportDao reports, SecurityInfoManager securityInfoManager) {
        this(reports, securityInfoManager, null);
    }

    FixedDaySheetReportService(FixedJasperReportDao reports, SecurityInfoManager securityInfoManager,
                               ReportCohortAccessResolver cohortAccessResolver) {
        this.reports = reports;
        this.securityInfoManager = securityInfoManager;
        this.cohortAccessResolver = cohortAccessResolver;
    }

    /** The single allowlist for bundled template names and their trusted resource paths. */
    public enum Style {
        LAB("labDaySheet.xml", "/oscar/oscarReport/pageUtil/labDaySheet.xml"),
        BILLING("billDaySheet.xml", "/oscar/oscarReport/pageUtil/billDaySheet.xml");

        private final String filename;
        private final String path;
        Style(String filename, String path) { this.filename = filename; this.path = path; }

        /**
         * @param filename String requested template basename
         * @return Style matching the exact allowlisted name, or null if rejected
         */
        public static Style find(String filename) {
            for (Style style : values()) {
                if (style.filename.equals(filename)) return style;
            }
            return null;
        }
    }

    /**
     * Uses the configured Addresslabel.xml override when present; otherwise loads
     * detached rows for an allowlisted bundled template. Empty prints return HTTP 204.
     * An unusable override fails explicitly, without falling back to a different report.
     *
     * @param response HttpServletResponse receiving the validated PDF or no-content status
     * @param date String strict ISO appointment date for bundled reports; overrides retain null compatibility
     * @param style Style trusted bundled template selection
     * @throws InvalidDateException if a bundled-report date is blank or malformed
     * @throws IOException if template access, export, response I/O, or cleanup fails
     * @throws JRException if Jasper compilation or filling fails
     * @throws SQLException if the configured override query fails
     * @throws SecurityException if the configured override is not a permitted regular file
     */
    public void writePdf(HttpServletResponse response, String date, Style style) throws IOException, JRException, SQLException {
        writePdf(null, response, date, style);
    }

    /**
     * Renders a day-sheet PDF filtered by the caller's patient lockout and site/team
     * access privacy scope.
     *
     * @param loggedInInfo LoggedInInfo authenticated caller context (may be {@code null} for legacy callers)
     * @param response HttpServletResponse receiving the validated PDF or no-content status
     * @param date String strict ISO appointment date for bundled reports; overrides retain null compatibility
     * @param style Style trusted bundled template selection
     * @throws InvalidDateException if a bundled-report date is blank or malformed
     * @throws IOException if template access, export, response I/O, or cleanup fails
     * @throws JRException if Jasper compilation or filling fails
     * @throws SQLException if the configured override query fails
     * @throws SecurityException if the configured override is not permitted for the caller
     */
    public void writePdf(LoggedInInfo loggedInInfo, HttpServletResponse response, String date, Style style)
            throws IOException, JRException, SQLException {
        // Keep the historical configured override and its SQL on the managed JDBC boundary.
        File override = PathValidationUtils.resolveConfiguredFile(
                new File(System.getProperty("user.home"), "Addresslabel.xml").getPath(), "day sheet override");
        JasperPrint print;
        if (override.isFile()) {
            if (loggedInInfo != null && isCallerRestricted(loggedInInfo)) {
                throw new SecurityException("Custom day sheet override is not permitted under patient or site access restrictions");
            }
            var parameters = new java.util.HashMap<String, Object>();
            parameters.put("input_date", date);
            try (InputStream input = Files.newInputStream(override.toPath())) {
                print = ConfiguredJasperTemplateRenderer.fill(JasperCompileManager.compileReport(input),
                        parameters);
            }
        } else {
            if (date == null || date.isBlank()) throw new InvalidDateException();
            LocalDate selected;
            try { selected = LocalDate.parse(date); }
            catch (java.time.DateTimeException | IllegalArgumentException _) { throw new InvalidDateException(); }
            var rows = reports.daySheet(selected);
            if (loggedInInfo != null) {
                rows = filterDaySheetRows(loggedInInfo, rows);
            }
            try (InputStream input = getClass().getResourceAsStream(style.path)) {
                if (input == null) throw new IOException("Missing day sheet template");
                print = JasperFillManager.fillReport(JasperCompileManager.compileReport(input),
                        new java.util.HashMap<>(Map.<String, Object>of("input_date", date)), FixedJasperDataSources.daySheet(rows));
            }
        }
        // NoPages is an intentional template contract; distinguish it from a failed PDF export.
        if (print.getPages().isEmpty()) {
            response.setStatus(HttpServletResponse.SC_NO_CONTENT);
            return;
        }
        ReportPdfResponse.write(response, "inline; filename=label_.pdf", output -> {
            try { JasperExportManager.exportReportToPdfStream(print, output); }
            catch (JRException ex) { throw new IOException("Could not export day sheet", ex); }
        });
    }

    private ReportCohortAccessResolver resolver() {
        return cohortAccessResolver != null ? cohortAccessResolver : ReportCohortAccessResolver.fromSpring();
    }

    private boolean isCallerRestricted(LoggedInInfo loggedInInfo) {
        ReportCohortAccessResolver accessResolver = resolver();
        if (accessResolver.resolveAllowedProviderNos(loggedInInfo).isPresent()) {
            return true;
        }
        return !securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", SecurityInfoManager.READ, null)
                || !PatientReadAccess.deniedPatients(securityInfoManager, loggedInInfo, "_demographic", SecurityInfoManager.READ).isEmpty();
    }

    private List<FixedJasperReportDao.DaySheetRow> filterDaySheetRows(
            LoggedInInfo loggedInInfo, List<FixedJasperReportDao.DaySheetRow> rows) {
        if (rows.isEmpty()) {
            return rows;
        }
        ReportCohortAccessResolver accessResolver = resolver();
        Optional<Set<String>> allowedProviders = accessResolver.resolveAllowedProviderNos(loggedInInfo);
        Optional<Set<String>> allowedSites = accessResolver.resolveAllowedSiteNames(loggedInInfo);

        List<Integer> demographicIds = new ArrayList<>();
        List<Integer> sitelessDemographicIds = new ArrayList<>();
        for (FixedJasperReportDao.DaySheetRow row : rows) {
            if (namesPatient(row)) {
                demographicIds.add(row.demographicNo());
                if (!namesSite(row)) {
                    sitelessDemographicIds.add(row.demographicNo());
                }
            }
        }
        // The rows are appointments, kept to the caller's providers and sites below by their own
        // provider and location, so each patient is checked for lockout and read access only: a
        // patient booked at the caller's site stays on the day sheet whoever their MRP is.
        Set<Integer> allowedDemographics = demographicIds.isEmpty()
                ? Set.of()
                : accessResolver.filterReadableDemographics(loggedInInfo, demographicIds);
        // An appointment with no recorded site cannot be placed at one of a site-scoped caller's
        // sites, so its patient is held to the most-responsible-provider scope instead.
        Set<Integer> sitelessInScope = allowedSites.isPresent() && !sitelessDemographicIds.isEmpty()
                ? accessResolver.filterAllowedDemographics(loggedInInfo, sitelessDemographicIds)
                : Set.of();

        List<FixedJasperReportDao.DaySheetRow> permitted = new ArrayList<>(rows.size());
        for (FixedJasperReportDao.DaySheetRow row : rows) {
            if (namesPatient(row) && !allowedDemographics.contains(row.demographicNo())) {
                continue;
            }
            if (allowedProviders.isPresent()
                    && (row.providerNo() == null || !allowedProviders.get().contains(row.providerNo()))) {
                continue;
            }
            if (allowedSites.isPresent() && (namesSite(row)
                    ? !allowedSites.get().contains(row.location())
                    : namesPatient(row) && !sitelessInScope.contains(row.demographicNo()))) {
                continue;
            }
            permitted.add(row);
        }
        return permitted;
    }

    private static boolean namesPatient(FixedJasperReportDao.DaySheetRow row) {
        return row.demographicNo() != null && row.demographicNo() > 0;
    }

    private static boolean namesSite(FixedJasperReportDao.DaySheetRow row) {
        return row.location() != null && !row.location().isBlank();
    }

    /** A blank or malformed bundled-report date; the controller maps this to HTTP 400. */
    public static final class InvalidDateException extends IllegalArgumentException {
        private static final long serialVersionUID = 1L;
        private InvalidDateException() { super("Invalid day sheet date"); }
    }
}
