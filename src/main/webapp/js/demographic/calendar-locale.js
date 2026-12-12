// Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
// This view supplies the locale synchronously through an integrity-checked link.
// Do not let the legacy shim fetch a second, unverified copy on first use.
Calendar._pendingLocaleUrl = null;
if (!flatpickr.l10ns[Calendar._flatpickrLocale]) {
    throw new Error('Failed to initialize the configured calendar language');
}
