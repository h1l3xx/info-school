DO $$ BEGIN
    IF (SELECT grade FROM submissions WHERE id=1) <> 3 THEN RAISE EXCEPTION 'derived grade'; END IF;
    IF (SELECT auto_score FROM submissions WHERE id=1) <> 2 THEN RAISE EXCEPTION 'auto score'; END IF;
    IF (SELECT auto_max_score FROM submissions WHERE id=1) <> 2 THEN RAISE EXCEPTION 'historical auto max'; END IF;
    IF (SELECT score FROM submission_answers WHERE id=1) <> 2 THEN RAISE EXCEPTION 'answer score'; END IF;
    IF NOT (SELECT is_correction FROM submissions WHERE id=2) THEN RAISE EXCEPTION 'returned then correction'; END IF;
    IF NOT (SELECT is_correction FROM submissions WHERE id=4) THEN RAISE EXCEPTION 'ungraded return then correction'; END IF;
    IF (SELECT is_correction FROM submissions WHERE id=6) THEN RAISE EXCEPTION 'ordinary retry must remain ordinary'; END IF;
    IF (SELECT grade FROM submissions WHERE id=3) <> 42 THEN RAISE EXCEPTION 'do not invent missing open scores'; END IF;
    IF (SELECT grade FROM submissions WHERE id=7) IS NOT NULL THEN RAISE EXCEPTION 'unproven auto remains untouched'; END IF;
    IF (SELECT previous_row->>'grade' FROM statistics_repair_audit_20260928 WHERE submission_id=1) <> '999'
        THEN RAISE EXCEPTION 'preserve original grade on rerun'; END IF;
    IF (SELECT previous_row->>'score' FROM statistics_answer_repair_audit_20260928 WHERE answer_id=1) <> '99'
        THEN RAISE EXCEPTION 'preserve original answer on rerun'; END IF;
    IF (SELECT count(*) FROM statistics_repair_audit_20260928) <> 3 THEN RAISE EXCEPTION 'idempotent audit count'; END IF;
    IF (SELECT count(*) FROM statistics_answer_repair_audit_20260928) <> 1 THEN RAISE EXCEPTION 'idempotent answer audit'; END IF;
END $$;
SELECT 'Statistics integrity and idempotency: PASS' AS result;
