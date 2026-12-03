create table autra_tenant_webhook_secret (
    test_run_id varchar(64) not null,
    account_id varchar(128) not null,
    secret text not null,
    primary key (test_run_id, account_id),
    constraint autra_tenant_webhook_secret_is_long_enough check (length(secret) >= 32)
);

create table autra_banking_pix_subscription (
    test_run_id varchar(64) not null,
    account_id varchar(128) not null,
    id varchar(36) not null,
    tenant_id varchar(36) not null,
    url text not null,
    event_types text[] not null,
    enabled boolean not null,
    created_at timestamptz not null,
    updated_at timestamptz not null,
    primary key (test_run_id, id),
    unique (test_run_id, account_id)
);
