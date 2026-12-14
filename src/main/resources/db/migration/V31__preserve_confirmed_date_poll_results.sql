ALTER TABLE meetings
    ADD COLUMN date_poll_confirmed_with_explicit_responses BOOLEAN NOT NULL DEFAULT FALSE;
