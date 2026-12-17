CREATE TABLE IF NOT EXISTS charters (
    project_id BIGINT PRIMARY KEY REFERENCES projects(id) ON DELETE CASCADE,
    version BIGINT NOT NULL CHECK (version>0),
    purpose VARCHAR(1600) NOT NULL,
    in_scope VARCHAR(2400) NOT NULL,
    out_scope VARCHAR(2400) NOT NULL,
    success_criteria VARCHAR(2400) NOT NULL,
    sponsor VARCHAR(160) NOT NULL
);
CREATE TABLE IF NOT EXISTS work_packages (
    project_id BIGINT NOT NULL REFERENCES charters(project_id) ON DELETE CASCADE,
    package_no INTEGER NOT NULL CHECK (package_no>0),
    title VARCHAR(160) NOT NULL,
    PRIMARY KEY(project_id,package_no)
);
CREATE TABLE IF NOT EXISTS package_tasks (
    project_id BIGINT NOT NULL,
    package_no INTEGER NOT NULL,
    task_id BIGINT PRIMARY KEY,
    FOREIGN KEY(project_id,package_no) REFERENCES work_packages(project_id,package_no) ON DELETE CASCADE,
    FOREIGN KEY(task_id,project_id) REFERENCES tasks(id,project_id)
);
CREATE INDEX IF NOT EXISTS package_contents ON package_tasks(project_id,package_no);
CREATE TABLE IF NOT EXISTS package_roles (
    project_id BIGINT NOT NULL,
    package_no INTEGER NOT NULL,
    person_id BIGINT NOT NULL REFERENCES people(id),
    duty CHAR(1) NOT NULL CHECK (duty IN ('R','A','C','I')),
    PRIMARY KEY(project_id,package_no,person_id),
    FOREIGN KEY(project_id,package_no) REFERENCES work_packages(project_id,package_no) ON DELETE CASCADE
);
CREATE INDEX IF NOT EXISTS package_staff ON package_roles(person_id);
