-- Recovery codes for two-factor authentication.
--
-- Turning 2FA on and losing the phone meant losing every client record, with no documented way back:
-- the product offered no backup codes at any point. Ten codes are issued with the secret, each usable
-- once, and the plain text exists only in the response that creates them.
create table totp_recovery_codes (
    id           bigserial primary key,
    therapist_id bigint not null references therapists (id) on delete cascade,
    code_hash    text not null,
    used_at      timestamptz,
    created_at   timestamptz not null default now()
);

create index ix_totp_recovery_therapist on totp_recovery_codes (therapist_id, used_at);
create unique index uq_totp_recovery_hash on totp_recovery_codes (code_hash);
