-- Overview dashboards now let people drill down: clicking a bar or slice of a category shows it
-- by the other categories (e.g. region, then city). Automatic overviews nobody has changed or
-- shared are removed with their charts and recreated the next time the home page opens, so they
-- get this too. Anything a user changed or shared is kept as it is.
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
