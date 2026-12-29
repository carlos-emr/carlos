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
import java.util.Map;

import jakarta.servlet.http.HttpServletResponse;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.dao.DiagnosticCodeDao;
import io.github.carlos_emr.carlos.commn.dao.Icd10Dao;
import io.github.carlos_emr.carlos.commn.dao.Icd9Dao;
import io.github.carlos_emr.carlos.managers.CodingSystemManager;
import io.github.carlos_emr.carlos.utility.JsonResponseWriter;
import io.github.carlos_emr.carlos.utility.JsonUtil;

/** Looks diagnosis codes up for the scripts of other pages. Every answer is JSON. */
@Controller
// Disease registry, prescription, billing and report pages share these searches: a right that opens one of them will do.
@RequiresPrivilege({"_dxresearch", "_rx", "_billing", "_report", "_admin.reporting"})
public class DxCodeSearchJsonController {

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

    @GetOrPostMapping("/dxCodeSearchICD9JSON")
    public void searchICD9(@RequestParam(required = false) String keyword, HttpServletResponse response) throws IOException {
        writeCodes(icd9Dao.getIcd9(StringUtils.trimToEmpty(keyword)), response);
    }

    @GetOrPostMapping("/dxCodeSearchICD10JSON")
    public void searchICD10(@RequestParam(required = false) String keyword, HttpServletResponse response) throws IOException {
        writeCodes(icd10Dao.searchCode(StringUtils.trimToEmpty(keyword)), response);
    }

    @GetOrPostMapping("/dxCodeSearchMSPJSON")
    public void searchMSP(@RequestParam(required = false) String keyword, HttpServletResponse response) throws IOException {
        writeCodes(diagnosticCodeDao.search(StringUtils.trimToEmpty(keyword)), response);
    }

    /** Says whether a code system knows a code. */
    @GetOrPostMapping("/dxCodeValidateJSON")
    public void validateCode(@RequestParam(required = false) String keyword, @RequestParam(required = false) String codeSystem,
                             HttpServletResponse response) throws IOException {
        boolean dxvalid = codingSystemManager.isCodeAvailable(codeSystem, StringUtils.trimToEmpty(keyword));
        JsonResponseWriter.write(response, Map.of("dxvalid", dxvalid));
    }

    /** The codes that were found as a list; the scripts take an empty object for "nothing found". */
    private static void writeCodes(List<?> codes, HttpServletResponse response) throws IOException {
        JsonResponseWriter.write(response, codes.isEmpty() ? "{}"
                : JsonUtil.pojoCollectionToJson(codes, new String[]{"handler", "hibernateLazyInitializer"}));
    }
}
