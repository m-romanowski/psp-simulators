alter table autra_merchant
    add column owner_id text,
    add column incubating varchar(64)[] not null default '{}',
    add constraint autra_merchant_owner_belongs_to_a_banking_account
        check (owner_id is null or banking_account_uuid is not null),
    add constraint autra_merchant_incubating
        check (incubating <@ array['REVERSAL_CORRELATION', 'REVERSAL_EVENT_FILTER']::varchar(64)[]),
    add constraint autra_merchant_incubates_a_banking_account
        check (cardinality(incubating) = 0 or banking_account_uuid is not null);

alter table autra_merchant
    alter column incubating drop default;
