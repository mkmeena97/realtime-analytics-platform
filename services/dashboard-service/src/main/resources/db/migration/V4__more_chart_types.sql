-- Area, scatter and table charts.
ALTER TABLE charts DROP CONSTRAINT ck_charts_type;
ALTER TABLE charts ADD CONSTRAINT ck_charts_type
    CHECK (chart_type IN ('BAR', 'LINE', 'AREA', 'PIE', 'KPI', 'SCATTER', 'TABLE'));
