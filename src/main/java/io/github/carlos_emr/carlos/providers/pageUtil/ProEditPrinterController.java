/**
 * Copyright (c) 2012- Centre de Medecine Integree
 * <p>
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
 * This software was written for
 * Centre de Medecine Integree, Saint-Laurent, Quebec, Canada to be provided
 * as part of the OSCAR McMaster EMR System
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.providers.pageUtil;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * Opens or saves the session provider's printer preferences with _pref write access.
 * Opening on GET is read-only; only POST persists the bound printer and silent-print fields.
 *
 * @since 2026-09-17
 */
@PageController
public class ProEditPrinterController extends PageSupport {
    private final SecurityInfoManager securityInfoManager;

    private final UserPropertyDAO propertyDao;

    public ProEditPrinterController(SecurityInfoManager securityInfoManager, UserPropertyDAO propertyDao) {
        this.securityInfoManager = securityInfoManager;
        this.propertyDao = propertyDao;
    }

    /**
     * Displays preferences on GET or saves them on POST after checking permission.
     *
     * @return {@link #SUCCESS} for display/save, or {@link #NONE} after HTTP 405
     * @throws SecurityException if the session provider lacks _pref write access
     * @throws Exception if persistence or writing the HTTP error fails
     */
    @RequestMapping(path = "/EditPrinter", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/provider/providerPrinter.jsp")
    public String execute(HttpServletRequest request, HttpServletResponse response, @ModelAttribute ProEditPrinterForm form) throws Exception {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_pref", "w", null)) {
            throw new SecurityException("missing required sec object (_pref)");
        }

        // Opening preferences must not overwrite the provider's saved printers.
        if ("GET".equals(request.getMethod())) {
            return SUCCESS;
        }
        if (!"POST".equals(request.getMethod())) {
            response.sendError(405, "POST required");
            return NONE;
        }
        String providerNo = loggedInInfo.getLoggedInProviderNo();

        createOrUpdateProperty(providerNo, UserProperty.DEFAULT_PRINTER_APPOINTMENT_RECEIPT, form.getDefaultPrinterNameAppointmentReceipt());
        createOrUpdateProperty(providerNo, UserProperty.DEFAULT_PRINTER_PDF_ENVELOPE, form.getDefaultPrinterNamePDFEnvelope());
        createOrUpdateProperty(providerNo, UserProperty.DEFAULT_PRINTER_PDF_LABEL, form.getDefaultPrinterNamePDFLabel());
        createOrUpdateProperty(providerNo, UserProperty.DEFAULT_PRINTER_PDF_ADDRESS_LABEL, form.getDefaultPrinterNamePDFAddressLabel());
        createOrUpdateProperty(providerNo, UserProperty.DEFAULT_PRINTER_PDF_CHART_LABEL, form.getDefaultPrinterNamePDFChartLabel());
        createOrUpdateProperty(providerNo, UserProperty.DEFAULT_PRINTER_CLIENT_LAB_LABEL, form.getDefaultPrinterNameClientLabLabel());
        createOrUpdateProperty(providerNo, UserProperty.DEFAULT_PRINTER_APPOINTMENT_RECEIPT_SILENT_PRINT, form.isSilentPrintAppointmentReceipt() ? "yes" : "no");
        createOrUpdateProperty(providerNo, UserProperty.DEFAULT_PRINTER_PDF_ENVELOPE_SILENT_PRINT, form.isSilentPrintPDFEnvelope() ? "yes" : "no");
        createOrUpdateProperty(providerNo, UserProperty.DEFAULT_PRINTER_PDF_LABEL_SILENT_PRINT, form.isSilentPrintPDFLabel() ? "yes" : "no");
        createOrUpdateProperty(providerNo, UserProperty.DEFAULT_PRINTER_PDF_ADDRESS_LABEL_SILENT_PRINT, form.isSilentPrintPDFAddressLabel() ? "yes" : "no");
        createOrUpdateProperty(providerNo, UserProperty.DEFAULT_PRINTER_PDF_CHART_LABEL_SILENT_PRINT, form.isSilentPrintPDFChartLabel() ? "yes" : "no");
        createOrUpdateProperty(providerNo, UserProperty.DEFAULT_PRINTER_CLIENT_LAB_LABEL_SILENT_PRINT, form.isSilentPrintClientLabLabel() ? "yes" : "no");

        request.setAttribute("status", new String("complete"));
        return SUCCESS;
    }

    private void createOrUpdateProperty(String providerNo, String key, String value) {
        UserProperty prop = propertyDao.getProp(providerNo, key);
        if (prop != null) {
            prop.setValue(value);
        } else {
            prop = new UserProperty();
            prop.setName(key);
            prop.setProviderNo(providerNo);
            prop.setValue(value);
        }
        propertyDao.saveProp(prop);
    }
}
