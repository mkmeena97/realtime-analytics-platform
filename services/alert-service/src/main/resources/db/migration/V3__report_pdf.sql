-- Reports can carry the dashboard as a PDF attachment.
ALTER TABLE report_schedules ADD COLUMN attach_pdf BOOLEAN NOT NULL DEFAULT FALSE;
