package com.analytics.dashboard.board;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

import java.util.UUID;

/** A chart placed on a dashboard's 12-column grid. */
@Embeddable
public class Widget {

    @Column(name = "widget_id", nullable = false)
    private UUID id;

    @Column(name = "chart_id", nullable = false)
    private UUID chartId;

    @Column(name = "grid_x", nullable = false)
    private int x;

    @Column(name = "grid_y", nullable = false)
    private int y;

    @Column(name = "grid_w", nullable = false)
    private int w;

    @Column(name = "grid_h", nullable = false)
    private int h;

    protected Widget() {
        // for JPA
    }

    public Widget(UUID id, UUID chartId, int x, int y, int w, int h) {
        this.id = id;
        this.chartId = chartId;
        this.x = x;
        this.y = y;
        this.w = w;
        this.h = h;
    }

    public UUID getId() { return id; }
    public UUID getChartId() { return chartId; }
    public int getX() { return x; }
    public int getY() { return y; }
    public int getW() { return w; }
    public int getH() { return h; }
}
