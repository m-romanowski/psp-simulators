alter table autra_banking_pix_reversal
    add column reads_before_landing varchar(16) not null default 'ACCEPTED';

alter table autra_banking_pix_reversal
    alter column reads_before_landing drop default,
    add constraint autra_banking_pix_reversal_reads_before_landing_known
        check (reads_before_landing in ('ACCEPTED', 'FAILED')),
    add constraint autra_banking_pix_reversal_reads_failed_only_while_unconfirmed
        check (reads_before_landing = 'ACCEPTED' or (lands_as = 'COMPLETED' and lands_at > created_at));
