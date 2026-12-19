ALTER TABLE orchestration.task ADD COLUMN retry_at timestamp with time zone;
ALTER TABLE orchestration.task ADD COLUMN instruction text;
ALTER TABLE orchestration.task ADD COLUMN reused_from integer;

CREATE TABLE orchestration.plan_revision (
    workflow_id uuid REFERENCES orchestration.workflow,
    version integer NOT NULL,
    source_version integer,
    kind varchar(24) NOT NULL,
    actor varchar(100) NOT NULL,
    reason text NOT NULL,
    requirement text NOT NULL,
    answer text,
    created_at timestamp with time zone NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (workflow_id, version)
);

INSERT INTO orchestration.plan_revision(workflow_id, version, kind, actor, reason, requirement, answer)
SELECT id, version, 'BASELINE', 'system', 'Imported active plan', requirement, answer
FROM orchestration.workflow;
