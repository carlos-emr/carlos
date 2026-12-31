/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.demographic;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.InputStream;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Component;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import io.github.carlos_emr.carlos.utility.SafeEncode;

/** Finds the template of a label and the printer that the user has chosen for it. */
@Component
public class PatientLabelLoader {

    private static final Logger LOGGER = MiscUtils.getLogger();
    private static final String BUNDLED = "/oscar/oscarDemographic/";

    private final UserPropertyDAO preferences;

    public PatientLabelLoader(UserPropertyDAO preferences) {
        this.preferences = preferences;
    }

    /** The template that the clinic has put into the home directory of the server, otherwise the one of CARLOS. */
    InputStream template(PatientLabel label) {
        return template(label, homeFile(label));
    }

    /**
     * The template of the patient label that the settings of the clinic name.
     *
     * @param forAppointment whether the label is for an appointment, which can have a template of its own
     */
    InputStream configuredTemplate(boolean forAppointment) {
        CarlosProperties settings = CarlosProperties.getInstance();
        return template(PatientLabel.PATIENT, forAppointment ? settings.getProperty("pdfLabelApptProvider")
                : settings.getProperty("pdfLabelMRP", homeFile(PatientLabel.PATIENT)));
    }

    /** Whether the clinic has a template of its own for the label of an appointment. */
    boolean hasAppointmentTemplate() {
        return !CarlosProperties.getInstance().getProperty("pdfLabelApptProvider", "").isEmpty();
    }

    // FindSecBugs PATH_TRAVERSAL_IN: the path is a setting of the server or a fixed file name in its home directory, never a value of the request.
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN", justification = "path from the settings of the server or a fixed file name in its home directory, not user-controllable input")
    private static InputStream template(PatientLabel label, String own) {
        try {
            return new FileInputStream(PathValidationUtils.resolveTrustedPath(new File(own)));
        } catch (FileNotFoundException | SecurityException unavailable) {
            // Most clinics have no file in the home directory. A setting that names a file which is not there is a mistake.
            LOGGER.log(own.equals(homeFile(label)) ? Level.DEBUG : Level.WARN,
                    "No template of the clinic for the label {}, taking the one of CARLOS: {}", label, LogSafe.exceptionTrace(unavailable));
            return PatientLabelLoader.class.getResourceAsStream(BUNDLED + label.template());
        }
    }

    private static String homeFile(PatientLabel label) {
        return System.getProperty("user.home") + File.separator + label.template();
    }

    /**
     * The script that sends the PDF to the printer when it opens.
     *
     * @return null if the user has chosen no printer
     */
    // FindSecBugs IMPROPER_UNICODE: case-insensitive reading of the stored preference "yes"; not a security or authorization decision.
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive reading of the stored preference 'yes'; not a security or authorization decision")
    String printScript(PatientLabel label, String provider) {
        String printer = preference(provider, label.printer());
        if (printer == null || printer.isEmpty()) {
            return null;
        }
        boolean silent = "yes".equalsIgnoreCase(preference(provider, label.silentPrint()));
        return "var params = this.getPrintParams();"
                + "params.pageHandling=params.constants.handling.none;"
                + "params.printerName='" + SafeEncode.forJavaScript(printer) + "';"
                + (silent ? "params.interactive=params.constants.interactionLevel.silent;" : "")
                + "this.print(params);";
    }

    private String preference(String provider, String name) {
        UserProperty stored = preferences.getProp(provider, name);
        return stored == null ? null : stored.getValue();
    }
}
