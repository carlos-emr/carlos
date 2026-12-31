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
 * Modifications by CARLOS Contributors, 2026: rewritten from Demographic2Action.java.
 */
package io.github.carlos_emr.carlos.demographic.service;

import java.io.IOException;
import java.io.InputStream;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import org.springframework.stereotype.Service;

/**
 * The countries and their provinces with the codes of ISO 3166-2, in the order of {@code iso-3166-2.json}.
 *
 * @since 2026-12-31
 */
@Service
public class CountryProvinceLoader {

    private final Map<String, Country> countries;

    /** One line of a list on a page. */
    public record Option(String value, String label) {
    }

    private record Country(String name, LinkedHashMap<String, String> divisions) {
    }

    /** @throws IOException when the list is missing or damaged; CARLOS does not start without it */
    public CountryProvinceLoader() throws IOException {
        try (InputStream list = CountryProvinceLoader.class.getResourceAsStream("/iso-3166-2.json")) {
            countries = new ObjectMapper().readValue(list, new TypeReference<LinkedHashMap<String, Country>>() { });
        }
    }

    public List<Option> countries() {
        return countries.entrySet().stream()
                .map(country -> new Option(country.getKey(), country.getValue().name())).toList();
    }

    /** The provinces of a country, or nothing when there is no country with this code. */
    public Optional<List<Option>> provinces(String country) {
        return Optional.ofNullable(countries.get(country)).map(found -> found.divisions().entrySet().stream()
                .map(province -> new Option(province.getKey(), province.getValue())).toList());
    }
}
