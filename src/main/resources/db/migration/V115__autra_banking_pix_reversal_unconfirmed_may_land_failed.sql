alter table autra_banking_pix_reversal
    drop constraint autra_banking_pix_reversal_reads_failed_only_while_unconfirmed,
    add constraint autra_banking_pix_reversal_reads_failed_only_while_unconfirmed
        check (reads_before_landing = 'ACCEPTED'
            or (lands_as in ('COMPLETED', 'FAILED') and lands_at > created_at));
