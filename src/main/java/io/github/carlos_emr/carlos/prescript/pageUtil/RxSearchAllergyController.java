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


package io.github.carlos_emr.carlos.prescript.pageUtil;


import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.Vector;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.form.FormField;
import io.github.carlos_emr.carlos.commn.model.Allergy;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.form.pharmaForms.formBPMH.util.JsonUtil;
import io.github.carlos_emr.carlos.prescript.util.RxDrugRef;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

@PageController
public final class RxSearchAllergyController extends PageSupport {
    private final SecurityInfoManager securityInfoManager;

    public RxSearchAllergyController(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }


    @RequestMapping(path = {"/carlosrx/searchAllergy", "/carlosrx/searchAllergy2"},
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/carlosrx/ChooseAllergy2.jsp")
    public String searchAllergy(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        return execute(request, response);
    }

    @RequestMapping(path = {"/rx/searchAllergy", "/rx/searchAllergy2"},
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/rx/ChooseAllergy2.jsp")
    public String rxSearchAllergy(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        return execute(request, response);
    }

    public String execute(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {

        if (!securityInfoManager.hasPrivilege(LoggedInInfo.getLoggedInInfoFromSession(request), "_allergy", "r", null)) {
            throw new SecurityException("missing required sec object (_allergy)");
        }


        // Setup variables

        // execute search

        // JSON overrides the form.
        String jsondata = request.getParameter("jsonData");
        if (jsondata != null) {
            RxSearchAllergy2Form frm = (RxSearchAllergy2Form) JsonUtil.jsonToPojo(jsondata, RxSearchAllergy2Form.class);

            this.setType1(frm.getType1());
            this.setType2(frm.getType2());
            this.setType3(frm.getType3());
            this.setType4(frm.getType4());
            this.setType5(frm.getType5());
            this.setSearchString(frm.getSearchString());
        }


        ///Search a drug like another one
        RxDrugRef drugRef = new RxDrugRef();

        Vector<String> catVec = new Vector<>();

        /**
         * <input type="checkbox" name="type4" /> Drug Classes   9 |  4 | ther_class
         * <input type="checkbox" name="type3" /> Ingredients   13 |  6 | ingredient
         * <input type="checkbox" name="type2" /> Generic Names  6 |  1 | generic
         * <input type="checkbox" name="type1" /> Brand Names    8 |  3 | brandname
         *
         *|  8 | anatomical class
         *|  9 | chemical class
         *| 10 | therapeutic class
         *| 11 | generic
         *| 12 | composite generic
         *| 13 | branded product
         *| 14 | ingredient
         *
         *
         **/
        if (this.isType1()) {
            catVec.add("13");
        }

        if (this.isType2()) {
            catVec.add("11");
            catVec.add("12");
        }

        if (this.isType3()) {
            catVec.add("14");
        }

        if (this.isType4()) {
            catVec.add("8");
            catVec.add("10");

        }

        boolean rightOnly = Boolean.parseBoolean(CarlosProperties.getInstance()
                .getProperty("allergies.search_right_wildcard_only", "false"));
        Vector<?> rows = drugRef.list_search_element_select_categories(getSearchString(), catVec, rightOnly);
        if (rows == null) {
            return searchUnavailable(request, response);
        }
        if (rows.isEmpty()) {
            return SUCCESS;
        }

        Allergy[] matches = new Allergy[rows.size()];
        Map<String, Allergy> flat = new TreeMap<>();
        Map<String, List<Allergy>> byCategory = new HashMap<>();
        for (String category : List.of("8", "10", "11", "12", "13", "14")) {
            byCategory.put(category, new ArrayList<>());
        }
        Vector<String> brandIds = new Vector<>();
        for (int i = 0; i < rows.size(); i++) {
            if (!(rows.get(i) instanceof Map<?, ?> fields) || !(fields.get("name") instanceof String name)
                    || name.isBlank()) {
                return searchUnavailable(request, response);
            }
            String id = Objects.toString(fields.get("id"), "");
            if (rows.size() == 1 && "0".equals(id) && "None found".equals(name)) {
                return SUCCESS;
            }
            String category = Objects.toString(fields.get("category"), "");
            if (!byCategory.containsKey(category) || id.isBlank() || "0".equals(id)) {
                return searchUnavailable(request, response);
            }
            Allergy match = new Allergy();
            match.setTypeCode(Integer.parseInt(category));
            match.setDrugrefId(id);
            match.setDescription(name);
            matches[i] = match;
            byCategory.get(category).add(match);
            flat.putIfAbsent(name, match);
            if (match.getTypeCode() == RxDrugRef.CAT_BRAND) {
                brandIds.add(id);
            }
        }

        boolean includeClasses = Boolean.parseBoolean(CarlosProperties.getInstance()
                .getProperty("allergies.include_ahfs_class_in_results", "true"));
        request.setAttribute("allergyResults", byCategory);
        request.setAttribute("allergies", matches);
        request.setAttribute("flatMap", flat);
        request.setAttribute("drugClasses", includeClasses && !brandIds.isEmpty()
                ? loadClasses(request, drugRef, brandIds) : Map.of());
        return SUCCESS;
    }

    private String searchUnavailable(HttpServletRequest request, HttpServletResponse response) {
        // AJAX uses the status. Standalone forms render the localized chooser page.
        response.setStatus(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
        request.setAttribute("allergySearchUnavailable", Boolean.TRUE);
        return SUCCESS;
    }

    private Map<String, List<String[]>> loadClasses(HttpServletRequest request,
            RxDrugRef drugRef, Vector<String> brandIds) {
        Map<String, List<String[]>> classes = new HashMap<>();
        Vector<?> rows = drugRef.list_drug_class(brandIds);
        if (rows == null) {
            request.setAttribute("allergyClassesUnavailable", Boolean.TRUE);
            return classes;
        }
        // On a failed query DrugRef can send a pharmaceutical-form placeholder.
        // A successful query with no classes returns an empty vector.
        for (Object row : rows) {
            if (!(row instanceof Map<?, ?> fields) || !(fields.get("name") instanceof String name)
                    || name.isBlank()) {
                request.setAttribute("allergyClassesUnavailable", Boolean.TRUE);
                continue;
            }
            String id = Objects.toString(fields.get("id_drug"), "");
            String classId = Objects.toString(fields.get("id_class"), "");
            if (id.isBlank() || classId.isBlank()) {
                request.setAttribute("allergyClassesUnavailable", Boolean.TRUE);
                continue;
            }
            classes.computeIfAbsent(id, key -> new ArrayList<>()).add(new String[]{classId, name});
        }
        return classes;
    }

    @FormField
    private String searchString = null;
    @FormField
    private boolean type5 = false;
    @FormField
    private boolean type4 = false;
    @FormField
    private boolean type3 = false;
    @FormField
    private boolean type2 = false;
    @FormField
    private boolean type1 = false;

    public String getSearchString() {
        return searchString;
    }

    public void setSearchString(String searchString) {
        this.searchString = searchString;
    }

    public boolean isType5() {
        return type5;
    }

    public void setType5(boolean type5) {
        this.type5 = type5;
    }

    public boolean isType4() {
        return type4;
    }

    public void setType4(boolean type4) {
        this.type4 = type4;
    }

    public boolean isType3() {
        return type3;
    }

    public void setType3(boolean type3) {
        this.type3 = type3;
    }

    public boolean isType2() {
        return type2;
    }

    public void setType2(boolean type2) {
        this.type2 = type2;
    }

    public boolean isType1() {
        return type1;
    }

    public void setType1(boolean type1) {
        this.type1 = type1;
    }
}
