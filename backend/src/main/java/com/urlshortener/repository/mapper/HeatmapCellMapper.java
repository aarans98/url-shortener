package com.urlshortener.repository.mapper;

import com.urlshortener.model.HeatmapCell;
import org.jdbi.v3.core.mapper.RowMapper;
import org.jdbi.v3.core.statement.StatementContext;

import java.sql.ResultSet;
import java.sql.SQLException;

public final class HeatmapCellMapper implements RowMapper<HeatmapCell> {

    @Override
    public HeatmapCell map(ResultSet resultSet, StatementContext context) throws SQLException {
        return new HeatmapCell(
                resultSet.getInt("days_of_week"),
                resultSet.getInt("hour"),
                resultSet.getLong("clicks")
        );
    }
}
