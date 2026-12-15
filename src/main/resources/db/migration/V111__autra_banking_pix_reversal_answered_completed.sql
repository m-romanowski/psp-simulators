alter table autra_banking_pix_reversal
    add column answered_completed boolean not null default false;

alter table autra_banking_pix_reversal
    alter column answered_completed drop default,
    add constraint autra_banking_pix_reversal_answered_completed_at_acceptance
        check (not answered_completed or (lands_as = 'COMPLETED' and lands_at = created_at));
