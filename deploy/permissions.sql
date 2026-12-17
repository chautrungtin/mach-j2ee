\set ON_ERROR_STOP on
BEGIN;
SET password_encryption = 'scram-sha-256';
\set db_pass `cat /run/db/app.password`
CREATE ROLE kehoach_app LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE PASSWORD :'db_pass';
REVOKE ALL ON DATABASE kehoach FROM PUBLIC;
REVOKE ALL ON SCHEMA public FROM PUBLIC;
GRANT CONNECT ON DATABASE kehoach TO kehoach_app;
GRANT USAGE ON SCHEMA public TO kehoach_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON projects, people, tasks, risks, costs TO kehoach_app;
GRANT SELECT, INSERT ON events TO kehoach_app;
GRANT USAGE, SELECT ON ALL SEQUENCES IN SCHEMA public TO kehoach_app;
COMMIT;
