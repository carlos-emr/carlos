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
 */

package io.github.carlos_emr.carlos.demographic;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.utility.LogSafe;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.logging.log4j.Logger;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;


import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

/**
 * Struts2 action for generating and printing PDF address labels for patient demographics.
 *
 * <p>This action generates address labels using JasperReports with customizable templates.
 * It supports both interactive and silent printing to configured printers, with user-specific
 * printer preferences stored in UserProperty settings.</p>
 *
 * <p>The action loads an address label template (Addresslabel.xml) from either the user's
 * home directory for customization or from the default classpath resource. The generated
 * PDF is streamed directly to the HTTP response with optional JavaScript to trigger
 * automatic printing in the client's browser.</p>
 *
 * <p><b>Security:</b> Requires "_demographic" read privilege to access patient information.</p>
 *
 * <p><b>Healthcare Context:</b> Address labels are commonly used for patient correspondence,
 * lab specimen labels, and medical record filing in Canadian healthcare settings.</p>
 *
 * @see UserProperty
 * @see DemographicLabelPdf
 * @see UserPropertyDAO
 * @since 2026-01-24
 */
@PageController
public class PrintDemoAddressLabelController extends PageSupport {
    HttpServletRequest request = CurrentRequest.getRequest();
    HttpServletResponse response = CurrentRequest.getResponse();

    private static Logger logger = MiscUtils.getLogger();
    private final SecurityInfoManager securityInfoManager = SpringUtils.getBean(SecurityInfoManager.class);

    /**
     * Constructs a new PrintDemoAddressLabelController instance.
     *
     * <p>This constructor initializes the action with default settings. Request and response
     * objects are automatically injected by Struts2 via ServletActionContext.</p>
     */
    public PrintDemoAddressLabelController() {
    }

    /**
     * Executes the address label generation and printing workflow.
     *
     * <p>This method performs the following operations:</p>
     * <ol>
     *   <li>Validates security privileges for demographic access</li>
     *   <li>Retrieves user-specific printer preferences (printer name and silent print mode)</li>
     *   <li>Loads the address label template (Addresslabel.xml) from user home directory or classpath</li>
     *   <li>Configures JasperReports parameters with demographic number</li>
     *   <li>Generates PDF output and streams to HTTP response</li>
     *   <li>Optionally injects JavaScript for automatic printing to configured printer</li>
     * </ol>
     *
     * <p><b>Request Parameters:</b></p>
     * <ul>
     *   <li>demographic_no - String the unique identifier of the patient demographic record</li>
     * </ul>
     *
     * <p><b>User Properties Used:</b></p>
     * <ul>
     *   <li>DEFAULT_PRINTER_PDF_ADDRESS_LABEL - String the printer name for address labels</li>
     *   <li>DEFAULT_PRINTER_PDF_ADDRESS_LABEL_SILENT_PRINT - String "yes" to enable silent printing</li>
     * </ul>
     *
     * <p><b>Security:</b> Requires "_demographic" read privilege. Throws SecurityException if not authorized.</p>
     *
     * <p><b>Template Resolution:</b> First attempts to load custom template from
     * ${user.home}/Addresslabel.xml, falls back to classpath resource
     * /oscar/oscarDemographic/Addresslabel.xml if custom template not found.</p>
     *
     * @return String NONE constant after streaming the direct PDF response
     * @throws SecurityException if the user lacks "_demographic" read privilege
     */
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    // FindSecBugs PATH_TRAVERSAL_IN: path derived from trusted configuration/constant/DB value, not user-controllable input
    @RequestMapping(path = "/demographic/printDemoAddressLabelAction", method = {RequestMethod.GET, RequestMethod.POST})
    @SuppressFBWarnings(value = {"IMPROPER_UNICODE", "PATH_TRAVERSAL_IN"}, justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision; path derived from trusted configuration/constant/DB value, not user-controllable input")
    public String execute() throws IOException {

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        String demographicNo = DemographicLabelAccess.authorizeRead(loggedInInfo,
                request.getParameter("demographic_no"), response, securityInfoManager);
        if (demographicNo == null) {
            return NONE;
        }

        String curUser_no = loggedInInfo.getLoggedInProviderNo();
        UserPropertyDAO propertyDao = (UserPropertyDAO) SpringUtils.getBean(UserPropertyDAO.class);
        UserProperty prop;
        String defaultPrinterName = "";
        prop = propertyDao.getProp(curUser_no, UserProperty.DEFAULT_PRINTER_PDF_ADDRESS_LABEL);
        if (prop != null) {
            defaultPrinterName = prop.getValue();
        }
        prop = propertyDao.getProp(curUser_no, UserProperty.DEFAULT_PRINTER_PDF_ADDRESS_LABEL_SILENT_PRINT);
        boolean silentPrint = prop != null && "yes".equalsIgnoreCase(prop.getValue());
        String exportPdfJavascript = null;

        if (defaultPrinterName != null && !defaultPrinterName.isEmpty()) {
            exportPdfJavascript = "var params = this.getPrintParams();"
                    + "params.pageHandling=params.constants.handling.none;"
                    + "params.printerName='" + io.github.carlos_emr.carlos.utility.SafeEncode.forJavaScript(defaultPrinterName) + "';";
            if (silentPrint) {
                exportPdfJavascript += "params.interactive=params.constants.interactionLevel.silent;";
            }
            exportPdfJavascript += "this.print(params);";
        }
        HashMap<String, Object> parameters = new HashMap<>();
        parameters.put("demo", demographicNo);


        InputStream ins = null;

        logger.debug("user home: " + System.getProperty("user.home"));

        try {
            ins = new FileInputStream(PathValidationUtils.resolveTrustedPath(new File(System.getProperty("user.home") + "/Addresslabel.xml")));
        } catch (FileNotFoundException | SecurityException ex1) {
            logger.debug("Addresslabel.xml not found in user's home directory. Using default instead: {}", LogSafe.exceptionTrace(ex1));
        }

        if (ins == null) {
            try {

                ins = getClass().getResourceAsStream("/oscar/oscarDemographic/Addresslabel.xml");
                logger.debug("loading from : /oscar/oscarDemographic/Addresslabel.xml " + ins);
            } catch (Exception ex1) {
                MiscUtils.getLogger().error("Error", ex1);
            }
        }

        DemographicLabelPdf.write(request, response, parameters, ins, exportPdfJavascript);
        // The response is complete; do not append a Struts result page.
        return NONE;
    }

}
