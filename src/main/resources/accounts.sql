CREATE TABLE IF NOT EXISTS accounts (
    username VARCHAR(40) PRIMARY KEY,
    password_hash VARCHAR(60) NOT NULL,
    user_role VARCHAR(12) NOT NULL CHECK (user_role IN ('ADMIN','MEMBER','VIEWER')),
    person_id BIGINT UNIQUE REFERENCES people(id),
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    version BIGINT NOT NULL DEFAULT 0,
    CHECK (user_role='ADMIN' OR person_id IS NOT NULL)
);
CREATE TABLE IF NOT EXISTS project_members (
    username VARCHAR(40) NOT NULL REFERENCES accounts(username),
    project_id BIGINT NOT NULL REFERENCES projects(id) ON DELETE CASCADE,
    PRIMARY KEY(username, project_id)
);
CREATE INDEX IF NOT EXISTS members_project ON project_members(project_id);
CREATE TABLE IF NOT EXISTS auth_limits (
    subject_key VARCHAR(128) PRIMARY KEY,
    deadline BIGINT NOT NULL,
    attempts INT NOT NULL
);
CREATE INDEX IF NOT EXISTS limits_deadline ON auth_limits(deadline);
