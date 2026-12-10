/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
/**
 * Phone and fax numbers as CARLOS stores, reads and shows them.
 *
 * <p>A number is stored as E.164 with an optional RFC 3966 extension
 * ({@code +16045551234;ext=22}) and shown in a readable form
 * ({@code 604-555-1234 ext. 22}). {@link io.github.carlos_emr.carlos.phone.PhoneNumber} is the
 * value object every caller reads through.
 *
 * <p>Boundary: the libphonenumber library ({@code com.google.i18n.phonenumbers}) may be named only
 * by classes in this package and its subpackages; {@code PhoneLibraryBoundaryUnitTest} enforces it.
 */
package io.github.carlos_emr.carlos.phone;
