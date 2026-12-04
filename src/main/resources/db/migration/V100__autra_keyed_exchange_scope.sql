alter table autra_keyed_exchange
    add column scope jsonb not null default '{}';

alter table autra_keyed_exchange
    drop constraint autra_keyed_exchange_pkey,
    add primary key (test_run_id, account_id, key_name, key_value, scope, seq);
