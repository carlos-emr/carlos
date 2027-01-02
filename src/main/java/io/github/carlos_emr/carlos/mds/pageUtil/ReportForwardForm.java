/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 *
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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.mds.pageUtil;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import io.github.carlos_emr.carlos.documentManager.IncomingDocumentCapacityResponse;
import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;

/**
 * Which reports go to whom. The pages send each list as JSON: {@code {"files": ["42:HL7"]}}, {@code {"providers":
 * ["101"]}} and {@code {"favorites": ["101"]}}.
 */
public record ReportForwardForm(String flaggedLabs, String selectedProviders, String selectedFavorites, String ajax,
        String searchProviderNo, String status) {

    /** A field that was sent twice arrives as two texts in one, and nobody knows which of them is meant. */
    private static final ObjectMapper JSON = new ObjectMapper().enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
    private static final Set<String> TYPES = Set.of(LabResultData.HL7TEXT, LabResultData.MDS, LabResultData.CML,
            LabResultData.EXCELLERIS, LabResultData.DOCUMENT, LabResultData.HRM);
    private static final Pattern PROVIDER = Pattern.compile("[a-zA-Z0-9]{1,6}");

    List<String> files() {
        return required(entries(flaggedLabs, "files"));
    }

    /** The number and the type of each report. */
    List<String[]> reports() {
        List<String[]> reports = new ArrayList<>();
        for (String file : files()) {
            String[] report = file.split(":", -1);
            if (report.length != 2 || !IncomingDocumentCapacityResponse.positiveId(report[0])
                    || !TYPES.contains(report[1])) {
                throw new IllegalArgumentException("Not a report");
            }
            reports.add(report);
        }
        return reports;
    }

    List<String> recipients() {
        return required(providers(selectedProviders, "providers"));
    }

    /**
     * Whom the user wants to be offered first from now on, perhaps nobody; {@code null} from a page that does not ask.
     */
    List<String> favorites() {
        return selectedFavorites == null ? null : providers(selectedFavorites, "favorites");
    }

    private static List<String> providers(String json, String name) {
        List<String> providers = entries(json, name);
        if (!providers.stream().allMatch(provider -> PROVIDER.matcher(provider).matches())) {
            throw new IllegalArgumentException("Not a provider number");
        }
        return providers;
    }

    private static List<String> required(List<String> entries) {
        if (entries.isEmpty()) {
            throw new IllegalArgumentException("Nothing is selected");
        }
        return entries;
    }

    private static List<String> entries(String json, String name) {
        try {
            JsonNode list = JSON.readTree(json == null ? "" : json).path(name);
            if (list.isArray() && list.valueStream().allMatch(JsonNode::isTextual)) {
                return list.valueStream().map(JsonNode::textValue).toList();
            }
        } catch (JsonProcessingException _) { // its text would quote the request
            throw new IllegalArgumentException("Not JSON");
        }
        throw new IllegalArgumentException("Not a list of texts");
    }
}
