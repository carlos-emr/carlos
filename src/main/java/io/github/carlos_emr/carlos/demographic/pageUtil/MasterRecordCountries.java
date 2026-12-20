/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.demographic.pageUtil;

import java.time.Duration;
import java.util.List;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.github.benmanes.caffeine.cache.Ticker;
import com.google.common.base.Ascii;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.commn.dao.CountryCodeDao;

/**
 * Application-local projection of the clinic's country reference table. Both forms use
 * the same unfiltered, all-locales query. Country selection belongs to the request.
 */
@Service
public final class MasterRecordCountries {
    private enum Catalog { ALL_LOCALES }

    private final CountryCodeDao countries;
    private final Cache<Catalog, List<Option>> cache;

    /**
     * One immutable option in the original directory order.
     *
     * @param countryId stored country code
     * @param countryName display label from the reference table
     */
    public record Option(String countryId, String countryName) {
    }

    /** @param countries clinic country reference data */
    @Autowired
    public MasterRecordCountries(CountryCodeDao countries) {
        this(countries, Ticker.systemTicker());
    }

    MasterRecordCountries(CountryCodeDao countries, Ticker ticker) {
        this.countries = countries;
        cache = Caffeine.newBuilder().maximumSize(1).expireAfterWrite(Duration.ofMinutes(5)).ticker(ticker).build();
    }

    /**
     * Loads once across concurrent reads. Exceptions propagate and leave no failed entry.
     *
     * @return immutable country options, with duplicate codes and original order preserved
     */
    public List<Option> options() {
        return cache.get(Catalog.ALL_LOCALES, ignored -> countries.getAllCountryCodes().stream()
                .map(row -> new Option(row.getCountryId(), row.getCountryName())).toList());
    }

    /** Discard the snapshot after a reference table refresh. */
    public void invalidate() {
        cache.invalidateAll();
    }

    /**
     * Resolve the selected label from the exact snapshot offered on this page.
     *
     * @param options all available countries
     * @param id current country code
     * @return first matching option, or null for no selection or an unknown code
     */
    static Option selected(List<Option> options, String id) {
        if (id == null || id.isEmpty() || "-1".equals(id)) {
            return null;
        }
        return options.stream().filter(option -> option.countryId() != null && Ascii.equalsIgnoreCase(id, option.countryId())).findFirst().orElse(null);
    }
}
