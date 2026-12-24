// Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-3.0-or-later.
const recordProvincesData = document.currentScript.dataset;

jQuery(document).ready(function () {

    jQuery("#country").on('change', function () {
        updateProvinces('');
    });

    jQuery("#residentialCountry").on('change', function () {
        updateResidentialProvinces('');
    });

    function postback(id) {
        return document.getElementById(id)?.dataset?.phonePostback;
    }
    function initialProvince(country, province, stored) {
        if (postback(province) === undefined) return provinceListStart(stored, configuredProvince);
        return { country: postback(country) ?? provinceListStart(stored, '').country, province: stored };
    }
    var demoProvince = postback('province') ?? recordProvincesData.province;
    var resiProvince = postback('residentialProvince') ?? recordProvincesData.residentialProvince;
    var configuredProvince = recordProvincesData.defaultProvince;

    jQuery.ajax({
        type: "POST",
        url: recordProvincesData.contextPath + '/demographicSupport',
        data: { method: 'getCountryAndProvinceCodes' },
        dataType: 'json',
        success: function (data) {
            jQuery('#country').append(jQuery('<option>').text('').attr('value', ''));
            jQuery('#residentialCountry').append(jQuery('<option>').text('').attr('value', ''));
            jQuery.each(data, function (i, value) {
                jQuery('#country').append(jQuery('<option>').text(value.label).attr('value', value.value));
                jQuery('#residentialCountry').append(jQuery('<option>').text(value.label).attr('value', value.value));
            });

            // Each list starts on what the record holds (#6986). The configured default
            // stands in only for a record that holds nothing.
            startProvinceList('#country', '#province', initialProvince('country', 'province', demoProvince),
                function (province) { updateProvinces(province, true); }, rememberStartingProvince);
            // The residential list is started on its own so it cannot overwrite the mailing one.
            startProvinceList('#residentialCountry', '#residentialProvince',
                initialProvince('residentialCountry', 'residentialProvince', resiProvince), updateResidentialProvinces);
        },
        error: function (xhr, status, error) {
            console.error('Failed to load country codes:', error);
            jQuery('#country').empty().append(jQuery('<option>').text('Unable to load countries').attr('value', ''));
            jQuery('#residentialCountry').empty().append(jQuery('<option>').text('Unable to load countries').attr('value', ''));
            // Without the lists a save still has to post the provinces the record holds.
            selectProvinceKeepingStored('#province', demoProvince);
            rememberStartingProvince();
            selectProvinceKeepingStored('#residentialProvince', resiProvince);
        }
    });
});
