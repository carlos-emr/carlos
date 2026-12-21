<!-- Copyright (c) 2026 CARLOS Contributors
     SPDX-License-Identifier: GPL-3.0-or-later -->

# Updating the CARLOS EMR MCEDT account

The account is shared by the clinic. Before changing its password, deploy the updated MCEDT reader to every application node. Confirm that each node has the same protected `encryption.util.secret.key` used by `EncryptionUtils`. Preserve that key with the clinic’s protected backup material. Changing it without re-encrypting existing values prevents decryption.

New database values carry a `{MCEDT:1}` version marker. Existing plaintext account settings remain readable, including those that start with `{ENC}`. To replace an existing plaintext database value, save the current password once from **MCEDT → Menu → Change Password** after deployment. A successful save stores authenticated ciphertext in `mcedt_account_password` and invalidates the delegates on that node. Restart any other nodes holding cached MCEDT clients before using the updated account. If the key is absent or invalid, the save fails and leaves the previous value in place.

Verify the change with the usual mailbox listing. Keep credentials out of logs, screenshots and diagnostic exports. For rollback, restore compatible application and configuration versions together. An older reader would treat the encrypted property as a literal password.
