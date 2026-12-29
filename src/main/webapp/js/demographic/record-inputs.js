// Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-3.0-or-later.
// The helpers inspect the current form only. Keep user input, including accents and spacing, intact.
const recordInputs = Object.freeze({
    checkNames(form, notify, message) {
        for (const field of [form.last_name, form.first_name]) {
            if (!field.value.trim()) {
                if (field.validity?.valueMissing) {
                    field.reportValidity();
                    return false;
                }
                notify(message);
                field.focus();
                return false;
            }
        }
        return true;
    },

    // Retain the existing spaced and unspaced Canadian formats. This is syntax, not delivery verification.
    checkPostal(field, message) {
        if (/^\s*([a-z]\s?\d\s?){3}\s*$/i.test(field.value)) return true;
        field.focus();
        alert(message);
        return false;
    },

    // Only the derived code uses this transliteration. Do not rewrite the patient's entered name.
    foldName(value) {
        return value.toLowerCase().normalize('NFD').replaceAll('æ', 'ae').replaceAll('œ', 'oe').replace(/\W/g, '');
    },

    birthDateAllowed(year, month, day, earliestYear, today = new Date()) {
        if (!/^\d{4}$/.test(year) || !/^\d{1,2}$/.test(month) || !/^\d{1,2}$/.test(day)) return false;
        const date = new Date(Number(year), Number(month) - 1, Number(day));
        return date.getFullYear() === Number(year) && date.getMonth() === Number(month) - 1
            && date.getDate() === Number(day) && Number(year) >= earliestYear && date <= today;
    }
});
