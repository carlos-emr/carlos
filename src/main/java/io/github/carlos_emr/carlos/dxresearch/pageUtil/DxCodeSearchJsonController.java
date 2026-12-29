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
package io.github.carlos_emr.carlos.dxresearch.pageUtil;

import java.io.IOException;
import java.util.List;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.dao.DiagnosticCodeDao;
import io.github.carlos_emr.carlos.commn.dao.Icd10Dao;
import io.github.carlos_emr.carlos.commn.dao.Icd9Dao;
import io.github.carlos_emr.carlos.commn.model.DiagnosticCode;
import io.github.carlos_emr.carlos.commn.model.Icd10;
import io.github.carlos_emr.carlos.commn.model.Icd9;
import io.github.carlos_emr.carlos.managers.CodingSystemManager;
import io.github.carlos_emr.carlos.utility.JsonUtil;
import io.github.carlos_emr.carlos.utility.JsonResponseWriter;
import io.github.carlos_emr.carlos.utility.MiscUtils;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.ObjectMapper;


@PageController
public class DxCodeSearchJsonController extends PageSupport {
    private static final ObjectMapper objectMapper = new ObjectMapper();
    private static Logger logger = MiscUtils.getLogger();
    private final Icd9Dao icd9Dao;
    private final Icd10Dao icd10Dao;
    private final DiagnosticCodeDao diagnosticCodeDao;
    private final CodingSystemManager codingSystemManager;

    public DxCodeSearchJsonController(Icd9Dao icd9Dao, Icd10Dao icd10Dao,
            DiagnosticCodeDao diagnosticCodeDao, CodingSystemManager codingSystemManager) {
        this.icd9Dao = icd9Dao;
        this.icd10Dao = icd10Dao;
        this.diagnosticCodeDao = diagnosticCodeDao;
        this.codingSystemManager = codingSystemManager;
    }

    @GetOrPostMapping("/dxCodeSearchJSON")
    // Disease registry, prescription, billing and report pages share this search: a right that opens one of them will do.
    @RequiresPrivilege({"_dxresearch", "_rx", "_billing", "_report", "_admin.reporting"})
    public String execute(HttpServletRequest request, HttpServletResponse response) {
        String method = request.getParameter("method");
        if ("searchICD9".equals(method)) {
            return searchICD9(request, response);
        } else if ("searchICD10".equals(method)) {
            return searchICD10(request, response);
        } else if ("searchMSP".equals(method)) {
            return searchMSP(request, response);
        } else if ("validateCode".equals(method)) {
            return validateCode(request, response);
        } else if ("getDescription".equals(method)) {
            return getDescription(request, response);
        } 
        return getDescription(request, response);
        
    }

    @SuppressWarnings("unused")
    public String searchICD9(HttpServletRequest request, HttpServletResponse response) {

        String keyword = request.getParameter("keyword");
        keyword = StringUtils.trimToEmpty(keyword);
        List<Icd9> icd9List = icd9Dao.getIcd9(keyword);

        try {
            jsonify(icd9List, response, new String[]{
                    "handler",
                    "hibernateLazyInitializer"});
        } catch (IOException e) {
            logger.error("JSON Error", e);
        }

        return null;
    }

    @SuppressWarnings("unused")
    public String searchICD10(HttpServletRequest request, HttpServletResponse response) {

        String keyword = request.getParameter("keyword");
        keyword = StringUtils.trimToEmpty(keyword);
        List<Icd10> icd10List = icd10Dao.searchCode(keyword);

        try {
            jsonify(icd10List, response, new String[]{
                    "handler",
                    "hibernateLazyInitializer"});
        } catch (IOException e) {
            logger.error("JSON Error", e);
        }

        return null;
    }

    /**
     * This method searches the table by text description only. NOT by code.
     * This is intentional for smooth operation in BC Billing.
     *
     * @return JSON result string
     */
    @SuppressWarnings("unused")
    public String searchMSP(HttpServletRequest request, HttpServletResponse response) {

        String keyword = request.getParameter("keyword");
        keyword = StringUtils.trimToEmpty(keyword);
        List<DiagnosticCode> mspCodeList = diagnosticCodeDao.search(keyword);

        try {
            jsonify(mspCodeList, response, new String[]{
                    "handler",
                    "hibernateLazyInitializer"});
        } catch (IOException e) {
            logger.error("JSON Error", e);
        }

        return null;
    }

    @SuppressWarnings("unused")
    public String validateCode(HttpServletRequest request, HttpServletResponse response) {

        String code = request.getParameter("keyword");
        code = StringUtils.trimToEmpty(code);
        String codeSystem = request.getParameter("codeSystem");
        boolean dxvalid = codingSystemManager.isCodeAvailable(codeSystem, code);

        ObjectNode jsonResponse = objectMapper.createObjectNode();
        jsonResponse.put("dxvalid", dxvalid);

        try {
            JsonResponseWriter.write(response, jsonResponse);
        } catch (IOException e) {
            logger.error("JSON Error", e);
        }

        return null;
    }

    @SuppressWarnings("unused")
    public String getDescription(HttpServletRequest request, HttpServletResponse response) {

        String code = request.getParameter("keyword");
        code = StringUtils.trimToEmpty(code);
        String codeSystem = request.getParameter("codeSystem");

        String description = codingSystemManager.getCodeDescription(codeSystem, code);
        boolean dxvalid = (description != null);

        ObjectNode jsonResponse = objectMapper.createObjectNode();
        jsonResponse.put("dxvalid", dxvalid);
        jsonResponse.put("description", description);
        jsonResponse.put("code", code);

        try {
            JsonResponseWriter.write(response, jsonResponse);
        } catch (IOException e) {
            logger.error("JSON Error", e);
        }

        return null;
    }

    private static void jsonify(final List<?> classList,
                                final HttpServletResponse response, String[] ignoreMethods) throws IOException {

        String jsonString = "{}";

        if (classList != null && !classList.isEmpty()) {
            jsonString = JsonUtil.pojoCollectionToJson(classList, ignoreMethods);
        }

        JsonResponseWriter.write(response, jsonString);
    }


}
