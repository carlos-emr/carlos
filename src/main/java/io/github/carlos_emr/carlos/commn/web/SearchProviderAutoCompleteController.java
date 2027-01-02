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
package io.github.carlos_emr.carlos.commn.web;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import jakarta.servlet.http.HttpServletResponse;

import org.apache.commons.lang3.ObjectUtils;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;
import io.github.carlos_emr.carlos.commn.model.ProviderData;
import io.github.carlos_emr.carlos.utility.JsonResponseWriter;

/** The active providers whom a search field lists while the user types "last name" or "last name, first name". */
@Controller
@RequiresPrivilege("_admin")
public class SearchProviderAutoCompleteController {

    private final ProviderDataDao providers;

    public SearchProviderAutoCompleteController(ProviderDataDao providers) {
        this.providers = providers;
    }

    /** The first of the three names that is there counts. */
    @GetOrPostMapping(value = "/provider/SearchProvider", params = "!method")
    public void search(@RequestParam(required = false) String providerKeyword, @RequestParam(required = false) String query,
                       @RequestParam(required = false) String name, HttpServletResponse response) throws IOException {
        String words = ObjectUtils.firstNonNull(providerKeyword, query, name);
        if (words == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        JsonResponseWriter.write(response, Map.of("results", find(words).stream().map(provider -> {
            Map<String, String> entry = new LinkedHashMap<>();
            entry.put("providerNo", provider.getId());
            entry.put("firstName", provider.getFirstName());
            entry.put("lastName", provider.getLastName());
            entry.put("ohipNo", provider.getOhipNo());
            return entry;
        }).toList()));
    }

    /** The same providers as a jQuery UI field expects them: what it shows, and the number that it sends. */
    @GetMapping("/provider/SearchProviderForLab")
    public void searchForLab(@RequestParam String term, HttpServletResponse response) throws IOException {
        JsonResponseWriter.write(response, find(term).stream().map(provider -> Map.of(
                "label", provider.getLastName() + ", " + provider.getFirstName(),
                "value", String.valueOf(provider.getId()))).toList());
    }

    private List<ProviderData> find(String words) {
        String[] name = words.split(",", -1);
        return providers.findByName(name.length > 1 ? name[1].trim() : null, name[0].trim(), true);
    }
}
