// Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
const provinceListsData = document.currentScript.dataset;

// Province lists (#6986).
//
// With iso3166.2.enabled the two province lists hold ISO 3166-2 codes (CA-BC). A record
// can hold something else: OSCAR 19 and the CDS import store a bare Canadian code (BC),
// and the older list stored OT (other) and US. Each list has to start on what the record
// holds. A list that started on anything else would store that on the next save, whatever
// the save was for; this page used to start every such record on Ontario.
var CANADIAN_PROVINCE_CODES = ['AB', 'BC', 'MB', 'NB', 'NL', 'NS', 'NT', 'NU', 'ON', 'PE', 'QC', 'SK', 'YT'];

/**
 * Where a province list starts for the value a record holds: the country to load and
 * the option to select. `configuredDefault` stands in only when the record holds nothing.
 * A value that names no country (blank, OT, US, an unknown code) loads no country.
 */
function provinceListStart(stored, configuredDefault) {
    var value = (stored || configuredDefault || '').trim();
    var hyphen = value.indexOf('-');
    if (hyphen > 0) {
        return { country: value.substring(0, hyphen), province: value };
    }
    var bare = value.toUpperCase();
    if (CANADIAN_PROVINCE_CODES.indexOf(bare) >= 0) {
        return { country: 'CA', province: 'CA-' + bare };
    }
    return { country: '', province: stored || configuredDefault || '' };
}

/**
 * Selects `province` in a province list. A list without that option gets one, so the
 * record's value is what the list shows and what the next save posts.
 */
function selectProvinceKeepingStored(provinceSelector, province) {
    var list = jQuery(provinceSelector);
    list.val(province);
    if (list.val() !== province) {
        list.append(jQuery('<option>').text(province).attr('value', province));
        list.val(province);
    }
}

/**
 * Starts one country and province pair. With a country the list has, `loadProvinces`
 * fills the province list and selects the province. Without one the province list
 * holds the record's value alone.
 */
function startProvinceList(countrySelector, provinceSelector, start, loadProvinces, afterSelect) {
    jQuery(countrySelector).val(start.country);
    if (jQuery(countrySelector).val()) {
        loadProvinces(start.province);
        return;
    }
    selectProvinceKeepingStored(provinceSelector, start.province);
    if (afterSelect) {
        afterSelect();
    }
}

// ISO selectors normalize legacy codes (ON -> CA-ON).
// Remember the rendered starting value only on initialization.
function rememberStartingProvince() {
    document.updatedelete.postal.dataset.originalProvince = jQuery("#province").val() || '';
}

/**
 * Fills a province list with the divisions of the country chosen beside it, then
 * selects `province`. An empty `province` (the user chose another country) selects nothing.
 */
function loadProvinceList(countrySelector, provinceSelector, province, afterSelect) {
    var country = jQuery(countrySelector).val();
    if(country == '') {
        console.log('empty country');
        return;
    }
    jQuery.ajax({
        type: "POST",
        url: provinceListsData.contextPath + '/demographicSupport',
        data: { method: 'getCountryAndProvinceCodes', country: country },
        dataType: 'json',
        success: function (data) {
            jQuery(provinceSelector).empty();
            jQuery.each(data, function (i, value) {
                jQuery(provinceSelector).append(jQuery('<option>').text(value.label).attr('value', value.value));
            });

            if (province) {
                selectProvinceKeepingStored(provinceSelector, province);
            } else if (province != null) {
                jQuery(provinceSelector).val(province);
            }
            if (afterSelect) {
                afterSelect();
            }
        },
        error: function (xhr, status, error) {
            console.error('Failed to load provinces:', error);
            jQuery(provinceSelector).empty().append(jQuery('<option>').text('Unable to load provinces').attr('value', ''));
            // The record's province has to outlive a failed load, or the next save
            // would post the blank option above in its place.
            if (province) {
                selectProvinceKeepingStored(provinceSelector, province);
            }
            if (afterSelect) {
                afterSelect();
            }
        }
    });
}

function updateProvinces(province, initialSelection) {
    loadProvinceList('#country', '#province', province, initialSelection ? rememberStartingProvince : null);
}

function updateResidentialProvinces(province) {
    loadProvinceList('#residentialCountry', '#residentialProvince', province, null);
}
