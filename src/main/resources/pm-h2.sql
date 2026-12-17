ALTER TABLE tasks ADD CONSTRAINT IF NOT EXISTS pm_task_project UNIQUE(id,project_id);
