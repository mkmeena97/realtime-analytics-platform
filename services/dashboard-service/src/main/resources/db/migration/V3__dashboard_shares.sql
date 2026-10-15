-- Dashboards shared with other users, view only. The recipient is stored by Keycloak user id (looked
-- up from the email when sharing), so a later change of email address can never redirect a share.
CREATE TABLE dashboard_shares (
    dashboard_id     UUID          NOT NULL REFERENCES dashboards (id) ON DELETE CASCADE,
    recipient_id     VARCHAR(64)   NOT NULL,
    recipient_email  VARCHAR(320)  NOT NULL,   -- for display
    recipient_name   VARCHAR(200),
    shared_by_name   VARCHAR(200),
    created_at       TIMESTAMPTZ   NOT NULL,
    PRIMARY KEY (dashboard_id, recipient_id)
);

CREATE INDEX ix_dashboard_shares_recipient ON dashboard_shares (recipient_id);
