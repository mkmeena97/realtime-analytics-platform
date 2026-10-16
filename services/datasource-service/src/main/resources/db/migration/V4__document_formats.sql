-- Word, Markdown and plain-text uploads.
ALTER TABLE data_sources DROP CONSTRAINT ck_data_sources_file_format;
ALTER TABLE data_sources ADD CONSTRAINT ck_data_sources_file_format
    CHECK (file_format IS NULL OR file_format IN ('CSV', 'EXCEL', 'JSON', 'DOCX', 'MARKDOWN', 'TEXT'));
