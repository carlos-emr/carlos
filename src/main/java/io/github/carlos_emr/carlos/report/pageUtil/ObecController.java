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


package io.github.carlos_emr.carlos.report.pageUtil;

import java.io.IOException;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Properties;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.form.FormField;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.BoundedSessionAttributes;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.EctValidation;
import io.github.carlos_emr.carlos.report.data.ObecData;
import io.github.carlos_emr.carlos.util.DateUtils;
import io.github.carlos_emr.carlos.utility.MiscUtils;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * Struts2 action that generates the Overnight Batch Eligibility Checking (OBEC) report.
 * Accepts a start date (YYYY-MM-DD format) and number of days, validates the input,
 * and delegates report generation to {@link ObecData}.
 *
 * @since 2003-07-22
 */
@PageController
public class ObecController extends PageSupport {
    /** Maximum number of days allowed for an OBEC batch eligibility report window. */
    public static final int MAX_NUM_DAYS = 90;
    public static final String DOWNLOAD_CATEGORY = "obecDownloads";
    public static final String DOWNLOAD_PREFIX = "obec.generatedDownload.";
    HttpServletRequest request = CurrentRequest.getRequest();
    HttpServletResponse response = CurrentRequest.getResponse();

	
	private final SecurityInfoManager securityInfoManager;

    public ObecController(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }
   
   @RequestMapping(path = "/oscarReport/obec", method = {RequestMethod.GET, RequestMethod.POST})
   @Outcome(view = "/WEB-INF/jsp/oscarReport/obec.jsp")
   @Outcome(name = "input", view = "/WEB-INF/jsp/oscarReport/obec.jsp")
   public String execute()
   throws ServletException, IOException {
	   
	   if (!securityInfoManager.hasPrivilege(LoggedInInfo.getLoggedInInfoFromSession(request), "_report", "r", null)) {
	  		  throw new SecurityException("missing required sec object (_report)");
	  	  	}
      if (!CarlosProperties.getInstance().isOntarioBillingRegion()) {
         response.sendError(HttpServletResponse.SC_NOT_FOUND,
                 "Overnight Batch Eligibility Checking is only available under the Ontario billing profile");
         return NONE;
      }

      // Create Report writes an OBEC file (and stages a copy in the EDT outbox when one is set), so a request
      // carrying a Begin Date comes only as the form's POST; the page itself, with no date, stays open to GET.
      String begin = this.getXml_vdate();
      if (begin != null && !begin.isEmpty() && !"POST".equals(request.getMethod())) {
         response.setHeader("Allow", "POST");
         response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
         return NONE;
      }
	   
      Properties proppies = CarlosProperties.getInstance();
      
      ObecData obecData1 = new ObecData();
      DateUtils dateUtils = new DateUtils();
      EctValidation validation = new EctValidation();

      String startDate = this.getXml_vdate();
      if (startDate == null || startDate.isEmpty()) {
         return SUCCESS;
      }
      if (!validation.isDate(startDate)) {
         MiscUtils.getLogger().debug("Invalid date format submitted to OBEC report: {}", startDate);
         addActionError("Invalid date format. Please use YYYY-MM-DD format.");
         return INPUT;
      }

      int numDays = this.getNumDays();
      if (numDays < 1 || numDays > MAX_NUM_DAYS) {
         response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
         addActionError("Number of days must be between 1 and " + MAX_NUM_DAYS + ".");
         return INPUT;
      }
      int startYear;
      int startMonth;
      int startDay;

      try {
         LocalDate parsed = LocalDate.parse(startDate);
         startYear = parsed.getYear();
         startMonth = parsed.getMonthValue();
         startDay = parsed.getDayOfMonth();
      } catch (DateTimeParseException e) {
         MiscUtils.getLogger().debug("Failed to parse date for OBEC report: {}", startDate);
         addActionError("Invalid date format. Please use YYYY-MM-DD format.");
         return INPUT;
      }
      
      
      
      String endDate = dateUtils.NextDay(startDay, startMonth, startYear, numDays);
      
      String obectxt = obecData1.generateOBEC(startDate, endDate, proppies);
      if (obectxt != null && !obectxt.isBlank() && !"0".equals(obectxt)) {
         request.getSession().setAttribute("obecdownload", ObecData.resolveObecDirectory(proppies).getCanonicalPath());
         BoundedSessionAttributes.put(request.getSession(), DOWNLOAD_CATEGORY,
                 DOWNLOAD_PREFIX + obectxt, Boolean.TRUE);
      }
      request.setAttribute("obectxt", obectxt);
      
      return SUCCESS;
   }

   @FormField
   private String xml_vdate;
   @FormField
   private int numDays;

   public String getXml_vdate() {
      return xml_vdate;
   }

   public void setXml_vdate(String id) {
      this.xml_vdate = id;
   }

   public int getNumDays() {
      return numDays;
   }

   public void setNumDays(int numDays) {
      this.numDays = numDays;
   }
}
