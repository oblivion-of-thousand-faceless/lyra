-- A psychologist's own methods: they either write them from scratch or copy one from the LYRA catalogue and adapt it.
-- therapist_id is null means a catalogue method (shared, and some of those are paid); otherwise it is the author's private method.
alter table methods
    add column therapist_id bigint references therapists (id) on delete cascade,
    add column copied_from  bigint references methods (id) on delete set null;

-- code is unique only within the catalogue: for a therapist's own methods it is an internal value and may repeat across psychologists
alter table methods drop constraint methods_code_key;
create unique index uq_methods_catalogue_code on methods (code) where therapist_id is null;
create index ix_methods_therapist on methods (therapist_id);
