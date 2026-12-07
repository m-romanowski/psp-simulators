alter table autra_banking_pix_reversal
    add column released_at timestamptz;

alter table autra_banking_pix_reversal
    add constraint autra_banking_pix_reversal_released_once_landed_failed
        check (released_at is null or (lands_as <> 'COMPLETED' and released_at >= lands_at));

create function autra_banking_pix_reversal_release_is_one_way() returns trigger
    language plpgsql as
$$
begin
    if old.released_at is not null and new.released_at is distinct from old.released_at then
        raise exception 'a released Pix Banking reversal stays released at the moment it was released'
            using errcode = 'check_violation';
    end if;
    return new;
end;
$$;

create trigger autra_banking_pix_reversal_release_is_one_way
    before update on autra_banking_pix_reversal
    for each row
execute function autra_banking_pix_reversal_release_is_one_way();
