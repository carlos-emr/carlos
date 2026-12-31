-- Only an authenticated save can attest to a signer. Never backfill from client-supplied values.
ALTER TABLE eform_data ADD COLUMN stamp_signer VARCHAR(255) DEFAULT NULL;
