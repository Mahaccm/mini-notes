-- Read-only check: does the existing "notes" table look the way migration V1 expects?
-- Run before baselining an existing database:  psql notes_app -f scripts/verify-notes-schema.sql
DO $$
DECLARE
  problems text := '';
BEGIN
  IF to_regclass('public.notes') IS NULL THEN
    RAISE EXCEPTION 'No public.notes table: this is a FRESH database. Skip baselining and just run flyway:migrate.';
  END IF;
  IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema='public' AND table_name='notes'
                 AND column_name='id' AND data_type='bigint') THEN problems := problems || ' id(bigint)'; END IF;
  IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema='public' AND table_name='notes'
                 AND column_name='title' AND data_type='text' AND is_nullable='NO') THEN problems := problems || ' title(text not null)'; END IF;
  IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema='public' AND table_name='notes'
                 AND column_name='description' AND data_type='text') THEN problems := problems || ' description(text)'; END IF;
  IF (SELECT count(*) FROM information_schema.columns WHERE table_schema='public' AND table_name='notes') <> 3 THEN
    problems := problems || ' (unexpected extra columns)';
  END IF;
  IF to_regclass('public.flyway_schema_history') IS NOT NULL THEN
    problems := problems || ' (flyway_schema_history already exists: do NOT baseline again)';
  END IF;
  IF problems <> '' THEN
    RAISE EXCEPTION 'notes table does not match what V1 expects:%', problems;
  END IF;
  RAISE NOTICE 'OK: notes table matches V1 (% rows). Safe to baseline at version 0.', (SELECT count(*) FROM public.notes);
END $$;
