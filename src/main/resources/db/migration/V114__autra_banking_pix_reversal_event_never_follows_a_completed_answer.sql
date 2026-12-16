create function autra_banking_pix_reversal_event_never_follows_a_completed_answer() returns trigger
    language plpgsql
    set search_path from current as
$$
begin
    if exists (select 1
               from autra_banking_pix_reversal_event e
                        join autra_banking_pix_reversal v
                             on v.test_run_id = e.test_run_id and v.control_id = e.control_id
               where e.test_run_id = new.test_run_id
                 and e.control_id = new.control_id
                 and v.answered_completed) then
        raise exception 'a Pix Banking reversal its POST answered COMPLETED stores no pix_reversal.completed event'
            using errcode = 'check_violation';
    end if;
    return new;
end;
$$;

create constraint trigger autra_banking_pix_reversal_event_never_follows_a_completed_answer
    after insert or update on autra_banking_pix_reversal_event
    for each row
execute function autra_banking_pix_reversal_event_never_follows_a_completed_answer();

create constraint trigger autra_banking_pix_reversal_completed_answer_never_has_an_event
    after insert or update of answered_completed, control_id, test_run_id on autra_banking_pix_reversal
    for each row
execute function autra_banking_pix_reversal_event_never_follows_a_completed_answer();
