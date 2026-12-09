alter table autra_merchant
    alter column document_id drop not null,
    add column banking_account_uuid varchar(36),
    add column tenant_id varchar(36),
    add constraint autra_merchant_banking_identity_is_complete
        check ((banking_account_uuid is null) = (tenant_id is null)),
    add constraint autra_merchant_has_an_acquiring_or_banking_identity
        check (document_id is not null or banking_account_uuid is not null),
    add constraint autra_merchant_banking_account_is_a_canonical_uuid
        check (banking_account_uuid ~ '^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$'),
    add constraint autra_merchant_tenant_is_a_canonical_uuid
        check (tenant_id ~ '^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$');

create unique index autra_merchant_by_banking_account
    on autra_merchant (test_run_id, banking_account_uuid);

create unique index autra_merchant_by_tenant
    on autra_merchant (test_run_id, tenant_id);
