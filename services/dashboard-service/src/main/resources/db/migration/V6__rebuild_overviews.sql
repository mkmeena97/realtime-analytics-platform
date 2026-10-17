-- Two clean-ups for overview dashboards:
--  1. Duplicates: two requests at the same moment could create the same overview twice.
--  2. Overviews now contain many more charts.
-- Automatic overviews nobody has changed or shared are removed, with their charts (when no other
-- dashboard uses them), and their records are cleared, so each data source gets one new overview
-- the next time the home page opens. Anything a user changed or shared is kept as it is.
CREATE TEMP TABLE unchanged_overviews ON COMMIT DROP AS
SELECT d.id
FROM dashboards d
WHERE d.description LIKE 'Created automatically from %'
  AND d.updated_at - d.created_at < INTERVAL '2 seconds'
  AND NOT EXISTS (SELECT 1 FROM dashboard_shares s WHERE s.dashboard_id = d.id)
  AND NOT EXISTS (SELECT 1 FROM dashboard_widgets w JOIN charts c ON c.id = w.chart_id
                  WHERE w.dashboard_id = d.id AND c.updated_at - c.created_at >= INTERVAL '2 seconds');

DELETE FROM starter_dashboards WHERE dashboard_id IN (SELECT id FROM unchanged_overviews);

DELETE FROM charts c
WHERE EXISTS (SELECT 1 FROM dashboard_widgets w
              WHERE w.chart_id = c.id AND w.dashboard_id IN (SELECT id FROM unchanged_overviews))
  AND NOT EXISTS (SELECT 1 FROM dashboard_widgets w
                  WHERE w.chart_id = c.id AND w.dashboard_id NOT IN (SELECT id FROM unchanged_overviews));

DELETE FROM dashboards WHERE id IN (SELECT id FROM unchanged_overviews);
