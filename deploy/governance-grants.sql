GRANT SELECT, INSERT, UPDATE (status, version) ON governance_submissions TO kehoach_app;
GRANT SELECT, INSERT ON governance_reviews TO kehoach_app;
GRANT USAGE, SELECT ON SEQUENCE governance_submissions_id_seq TO kehoach_app;
