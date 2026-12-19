// Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
const recordSearchData = document.currentScript.dataset;

var DOB_FORMAT_MESSAGE = recordSearchData.dobFormatMessage;

/**
 * Extracts Health Identification Number (HIN) from Ontario health card barcode format.
 * Ontario health card barcodes follow the %b610054 prefix format with HIN at positions 8-18.
 *
 * @param {string} input - Raw barcode input string
 * @returns {string|null} - Validated 10-digit HIN or null if invalid
 */
function extractHINFromBarcode(input) {
    const BARCODE_PREFIX = '%b610054';
    const BARCODE_MIN_LENGTH = 18;
    const HIN_START_INDEX = 8;
    const HIN_END_INDEX = 18;

    if (input.indexOf(BARCODE_PREFIX) === 0 && input.length >= BARCODE_MIN_LENGTH) {
        const hin = input.substring(HIN_START_INDEX, HIN_END_INDEX).trim();
        // Validate Ontario HIN format: exactly 10 digits
        if (/^\d{10}$/.test(hin)) {
            return hin;
        }
    }
    return null;
}

// Global Barcode Scanner Listener
// Captures health card swipes even when cursor isn't in search box
// Only enabled on standalone search page via window.enableGlobalBarcodeSearch flag
// to prevent unwanted form submissions on edit/add patient pages
if (window.enableGlobalBarcodeSearch) {
    (function() {
        let barcodeBuffer = '';
        let barcodeTimeout = null;
        const BARCODE_PREFIX = '%b610054';
        const BARCODE_MIN_LENGTH = 18;
        // Maximum buffer size to prevent unbounded growth
        const MAX_BUFFER_LENGTH = 50;
        // Timeout to distinguish scanner (fast) from human typing (slow)
        const TYPING_TIMEOUT = 100;

    /**
     * Submits HIN search and resets barcode buffer state.
     * Centralizes the submit logic to ensure consistent behavior across all barcode detection paths.
     *
     * @param {string} hin - The validated 10-digit Health Identification Number
     * @param {Event} event - The keyboard event to prevent default behavior on
     */
    function submitHIN(hin, event) {
        const searchInput = document.getElementById('keyword');
        const searchMode = document.getElementById('search_mode');

        if (searchInput && searchMode) {
            searchInput.value = hin;
            searchMode.value = 'search_hin';
            document.titlesearch.submit();
        }

        barcodeBuffer = '';
        event.preventDefault();
    }

    document.addEventListener('keydown', function(e) {
        // Ignore if already focused on search input
        if (document.activeElement === document.getElementById('keyword')) {
            return;
        }

        // Only process single printable characters
        if (e.key.length !== 1) {
            return;
        }

        // Clear buffer after typing pause (human typing vs scanner)
        if (barcodeTimeout) {
            clearTimeout(barcodeTimeout);
        }

        // Add character to buffer
        barcodeBuffer += e.key;

        // Prevent unbounded buffer growth
        if (barcodeBuffer.length > MAX_BUFFER_LENGTH) {
            barcodeBuffer = '';
            return;
        }

        // Check for Enter key to finalize barcode scan
        // Many scanners send Enter after the barcode data
        if (e.key === 'Enter' && barcodeBuffer.length >= BARCODE_MIN_LENGTH) {
            const hin = extractHINFromBarcode(barcodeBuffer);

            if (hin) {
                submitHIN(hin, e);
                return;
            }
        }

        // Also check if buffer has complete barcode without Enter
        // (for scanners that don't send Enter)
        if (barcodeBuffer.length >= BARCODE_MIN_LENGTH &&
            barcodeBuffer.indexOf(BARCODE_PREFIX) === 0) {

            const hin = extractHINFromBarcode(barcodeBuffer);

            if (hin) {
                submitHIN(hin, e);
                return;
            }
        }

        // Reset buffer after short delay (human typing is slower)
        barcodeTimeout = setTimeout(function() {
            barcodeBuffer = '';
        }, TYPING_TIMEOUT);
    });
    })();
}

function checkdbstatus() {
    if (document.titlesearch.search_mode.value === 'search_band_number') {
        document.titlesearch.dboperation.value = 'search_status_id';
    } else {
        document.titlesearch.dboperation.value = 'search_titlename';
    }
}

function searchInactive() {
    document.titlesearch.ptstatus.value = "inactive";
    if (checkTypeIn()) document.titlesearch.submit();
}

function searchAll() {
    document.titlesearch.ptstatus.value = "";
    if (checkTypeIn()) document.titlesearch.submit();
}

function searchOutOfDomain() {
    document.titlesearch.outofdomain.value = "true";
    if (checkTypeIn()) document.titlesearch.submit();
}

// DOB formatting/validation lives in share/javascript/dobSearchKeyword.js so the
// grammar (YYYY, YYYY-MM, YYYY-MM-DD, % as a whole-segment wildcard) can be unit
// tested against the server-side DobSearchPattern parser (issue #3956).
function formatDateInput(input) {
    CarlosDobSearch.formatInput(input);
}

function checkTypeIn() {
    const keyword = document.titlesearch.keyword;
    let typeInOK = true;

    // Health Card Barcode Scanner Support (Ontario format)
    // Detects barcode swipe input starting with %b610054 and extracts HIN
    const hin = extractHINFromBarcode(keyword.value);
    if (hin !== null) {
        document.titlesearch.keyword.value = hin;
        document.titlesearch.search_mode.value = 'search_hin';
        return true;
    }

    // Convert name searches to lowercase for consistency
    if (document.titlesearch.search_mode.value === 'search_name') {
        document.titlesearch.keyword.value = keyword.value.toLowerCase();
    }

    // DOB format validation. An empty keyword is left to the server as before;
    // anything else must be YYYY, YYYY-MM or YYYY-MM-DD with optional % segments.
    if (document.titlesearch.search_mode.value === 'search_dob') {
        let dobValue = keyword.value.trim();
        // Preserve compact dates restored/populated without an input event.
        if (/^[0-9]{8}$/.test(dobValue)) {
            keyword.value = CarlosDobSearch.format(dobValue);
            dobValue = keyword.value;
        }
        if (dobValue.length > 0 && !CarlosDobSearch.isValid(dobValue)) {
            alert(DOB_FORMAT_MESSAGE);
            typeInOK = false;
        }
    }
    return typeInOK;
}
