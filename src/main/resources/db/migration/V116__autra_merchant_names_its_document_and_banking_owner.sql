alter table autra_merchant
    alter column document_id set not null,
    drop constraint autra_merchant_has_an_acquiring_or_banking_identity,
    drop constraint autra_merchant_owner_belongs_to_a_banking_account,
    add constraint autra_merchant_owner_names_its_banking_account
        check ((owner_id is null) = (banking_account_uuid is null));
