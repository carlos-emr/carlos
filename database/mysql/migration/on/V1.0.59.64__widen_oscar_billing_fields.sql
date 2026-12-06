-- SPDX-License-Identifier: GPL-2.0-or-later
-- Preserve the historical strings, including leading zeroes and trailing spaces.
-- Check every affected definition before the first implicitly committed ALTER.
CALL carlos_widen_o19_text_63('billing_on_cheader1', 'hin', FALSE, FALSE);
CALL carlos_widen_o19_text_63('billing_on_filename', 'providerohipno', FALSE, FALSE);
CALL carlos_widen_o19_text_63('billing_on_header', 'provider_reg_num', FALSE, FALSE);
CALL carlos_widen_o19_text_63('billing_on_header', 'specialty', FALSE, FALSE);
CALL carlos_widen_o19_text_63('billing_on_cheader1', 'hin', FALSE, TRUE);
CALL carlos_widen_o19_text_63('billing_on_filename', 'providerohipno', FALSE, TRUE);
CALL carlos_widen_o19_text_63('billing_on_header', 'provider_reg_num', FALSE, TRUE);
CALL carlos_widen_o19_text_63('billing_on_header', 'specialty', FALSE, TRUE);
