-- Recovery codes move from a bare SHA-256 to the password encoder.
--
-- The code is ten characters of a 32-character alphabet — fifty bits, which is the right size for
-- something a person copies off paper and the wrong size to stand behind an unsalted digest: one pass
-- over the keyspace recovers every row in the table at once, because the same code always hashes to the
-- same string. That is also why the unique index has to go: a salted hash differs per row by design.
--
-- Existing codes cannot be re-hashed — we do not have them in plain text — so they are voided. A
-- therapist with 2FA on draws a fresh sheet from Settings; the migration is written now, while the
-- feature is hours old and the only sheets in existence are on this machine.
delete from totp_recovery_codes;

drop index if exists uq_totp_recovery_hash;
