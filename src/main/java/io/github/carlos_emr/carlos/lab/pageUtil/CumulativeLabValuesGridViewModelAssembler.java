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
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.lab.pageUtil;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.Hashtable;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import jakarta.servlet.ServletContext;

import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.demographic.data.DemographicNameAgeString;
import io.github.carlos_emr.carlos.lab.ca.all.util.CumulativeLabValuesComparator;
import io.github.carlos_emr.carlos.lab.ca.on.CommonLabTestValues;
import io.github.carlos_emr.carlos.util.StringUtils;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.XmlUtils;
import io.github.carlos_emr.carlos.utility.xml.tree.XmlDocument;
import io.github.carlos_emr.carlos.utility.xml.tree.XmlElement;
import io.github.carlos_emr.carlos.utility.xml.tree.XmlTreeParser;

/**
 * Assembles {@link CumulativeLabValuesGridViewModel} for {@code lab/CumulativeLabValues3.jsp}.
 *
 * @since 2027-01-01
 */
@Service
public class CumulativeLabValuesGridViewModelAssembler {

    /**
     * Assembles the LOINC-keyed cumulative lab values grid.
     *
     * @param user LoggedInInfo signed-in provider
     * @param demographicNo String validated positive demographic number
     * @param servletContext ServletContext used to read {@code /WEB-INF/measurements.xml}
     * @param contextPath String servlet context path
     * @return CumulativeLabValuesGridViewModel immutable page model
     */
    public CumulativeLabValuesGridViewModel assemble(
            LoggedInInfo user, String demographicNo, ServletContext servletContext, String contextPath) {
        int patientId = Integer.parseInt(demographicNo);
        String patientNameAge = Objects.toString(
                DemographicNameAgeString.getInstance().getNameAgeString(user, patientId), "");
        String providerNo = user == null ? "" : Objects.toString(user.getLoggedInProviderNo(), "");

        LinkedHashMap<String, String> nameMap = new LinkedHashMap<>();
        List<String> idList = new ArrayList<>();
        Map<String, LinkedHashMap<String, Hashtable<String, String>>> measIdMap = new HashMap<>();
        List<Hashtable<String, String>> dateList = new ArrayList<>();

        try {
            XmlDocument doc;
            try (InputStream is = servletContext.getResource("/WEB-INF/measurements.xml").openStream()) {
                XmlTreeParser saxParser = XmlUtils.createSecureXmlTreeParser();
                doc = saxParser.parse(is);
            }
            XmlElement root = doc.getRootElement();
            List<?> items = root.getChildren();

            for (int i = 0; i < items.size(); i++) {
                XmlElement elem = (XmlElement) items.get(i);
                String loincCode = elem.getAttributeValue("loinc_code");
                String name = elem.getAttributeValue("name");

                if (!"NULL".equalsIgnoreCase(loincCode)) {
                    LinkedHashMap<String, Hashtable<String, String>> idMap = new LinkedHashMap<>();
                    @SuppressWarnings("unchecked")
                    ArrayList<Hashtable<String, String>> labList =
                            (ArrayList<Hashtable<String, String>>) (ArrayList<?>) CommonLabTestValues.findValuesByLoinc(
                                    demographicNo, loincCode);
                    for (Hashtable<String, String> entry : labList) {
                        String date = entry.get("date");
                        String id = entry.get("lab_no");
                        String key = id + "|" + date;
                        idMap.putIfAbsent(key, entry);
                        if (!idList.contains(key)) {
                            idList.add(key);
                            Hashtable<String, String> dateIdHash = new Hashtable<>();
                            dateIdHash.put("date", date);
                            dateIdHash.put("id", id);
                            dateIdHash.put("key", key);
                            dateList.add(dateIdHash);
                        }
                    }
                    if (!labList.isEmpty()) {
                        measIdMap.put(loincCode, idMap);
                        nameMap.put(loincCode, name);
                    }
                } else if (nameMap.isEmpty() && !"NULL".equalsIgnoreCase(name)) {
                    nameMap.put("NULL" + i, name);
                } else if (!nameMap.isEmpty()) {
                    String[] nameMapKeys = nameMap.keySet().toArray(new String[0]);
                    String lastKey = nameMapKeys[nameMapKeys.length - 1];
                    if (lastKey.startsWith("NULL")
                            && ("NULL".equalsIgnoreCase(name) || !"NULL".equalsIgnoreCase(nameMap.get(lastKey)))) {
                        nameMap.remove(lastKey);
                        if (nameMapKeys.length > 1) {
                            lastKey = nameMapKeys[nameMapKeys.length - 2];
                            if ("NULL".equalsIgnoreCase(nameMap.get(lastKey)) && "NULL".equalsIgnoreCase(name)) {
                                nameMap.remove(lastKey);
                            }
                        }
                    }
                    nameMap.put("NULL" + i, name);
                }
            }

            if (!nameMap.isEmpty()) {
                String[] nameMapKeys = nameMap.keySet().toArray(new String[0]);
                if (nameMapKeys[nameMapKeys.length - 1].startsWith("NULL")) {
                    nameMap.remove(nameMapKeys[nameMapKeys.length - 1]);
                }
            }
        } catch (Exception ex) {
            MiscUtils.getLogger().error("Error loading cumulative lab values{}", LogSafe.exceptionTrace(ex));
        }

        Collections.sort(dateList, new CumulativeLabValuesComparator());

        String ctx = contextPath == null ? "" : contextPath;
        List<CumulativeLabValuesGridViewModel.DateHeader> dateHeaders = new ArrayList<>(dateList.size());
        for (Hashtable<String, String> dateEntry : dateList) {
            String rawDate = dateEntry.get("date");
            String id = dateEntry.get("id");
            Date labDate = UtilDateUtilities.StringToDate(rawDate, "yyyy-MM-dd HH:mm:ss");
            String formatted = labDate != null ? UtilDateUtilities.DateToString(labDate, "dd MMM yy") : rawDate;
            String reportUrl = LocalAddress.of(ctx + "/lab/CA/ALL/ViewLabDisplay")
                    .with("segmentID", id)
                    .with("providerNo", providerNo)
                    .toString();
            dateHeaders.add(new CumulativeLabValuesGridViewModel.DateHeader(id, rawDate, formatted, reportUrl));
        }

        List<CumulativeLabValuesGridViewModel.Row> rows = new ArrayList<>(nameMap.size());
        for (Map.Entry<String, String> entry : nameMap.entrySet()) {
            String loincCode = entry.getKey();
            String testName = entry.getValue();
            if (loincCode.startsWith("NULL")) {
                rows.add(new CumulativeLabValuesGridViewModel.Row(
                        true, "NULL".equals(testName), testName, "", "", "", false, List.of()));
                continue;
            }
            LinkedHashMap<String, Hashtable<String, String>> idMap = measIdMap.get(loincCode);
            String latestVal = "";
            String latestDate = "";
            String latestAbn = "N";
            if (idMap != null && !idMap.isEmpty()) {
                Hashtable<String, String> ht = idMap.get(idMap.keySet().iterator().next());
                latestVal = StringUtils.noNull(ht.get("result"));
                latestDate = StringUtils.noNull(ht.get("date"));
                latestAbn = StringUtils.noNull(ht.get("abn"));
                if (latestDate.length() >= 10) {
                    latestDate = latestDate.substring(0, 10);
                }
            }
            List<CumulativeLabValuesGridViewModel.Cell> cells = new ArrayList<>(dateList.size());
            for (Hashtable<String, String> dateEntry : dateList) {
                String collection = dateEntry.get("key");
                String cellVal = "";
                String cellAbn = "N";
                if (idMap != null) {
                    Hashtable<String, String> ht = idMap.get(collection);
                    if (ht != null) {
                        cellVal = StringUtils.noNull(ht.get("result"));
                        cellAbn = StringUtils.noNull(ht.get("abn"));
                    }
                }
                cells.add(new CumulativeLabValuesGridViewModel.Cell(
                        StringUtils.maxLenString(cellVal, 9, 8, "..."),
                        cellAbn,
                        "U".equals(cellAbn)));
            }
            rows.add(new CumulativeLabValuesGridViewModel.Row(
                    false,
                    false,
                    testName,
                    StringUtils.maxLenString(latestVal, 9, 8, "..."),
                    latestDate,
                    latestAbn,
                    "U".equals(latestAbn),
                    cells));
        }

        return new CumulativeLabValuesGridViewModel(patientNameAge, 3 + dateHeaders.size(), dateHeaders, rows);
    }
}
