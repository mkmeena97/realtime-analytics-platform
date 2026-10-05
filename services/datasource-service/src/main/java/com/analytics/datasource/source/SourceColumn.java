package com.analytics.datasource.source;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;

import java.util.Objects;

@Embeddable
public class SourceColumn {

    @Column(name = "name", nullable = false, length = 255)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(name = "data_type", nullable = false, length = 20)
    private ColumnType dataType;

    protected SourceColumn() {
        // for JPA
    }

    public SourceColumn(String name, ColumnType dataType) {
        this.name = Objects.requireNonNull(name);
        this.dataType = Objects.requireNonNull(dataType);
    }

    public String getName() { return name; }
    public ColumnType getDataType() { return dataType; }
}
