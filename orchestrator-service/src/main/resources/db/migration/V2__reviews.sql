CREATE TABLE orchestration.review (
    id uuid PRIMARY KEY,
    workflow_id uuid NOT NULL REFERENCES orchestration.workflow,
    version integer NOT NULL,
    stage varchar(32) NOT NULL,
    digest varchar(64) NOT NULL,
    policy_version varchar(32) NOT NULL,
    expires_at timestamp with time zone NOT NULL,
    status varchar(24) NOT NULL,
    reviewer varchar(100),
    reason varchar(1000),
    decided_at timestamp with time zone
);
CREATE INDEX review_lookup ON orchestration.review(workflow_id, status);
-- Legacy drafts have no verifiable gate history. Preserve evidence and prevent execution.
UPDATE orchestration.workflow SET state='SAFE_STOPPED'
WHERE state IN ('RUNNING', 'WAITING_FOR_APPROVAL');
