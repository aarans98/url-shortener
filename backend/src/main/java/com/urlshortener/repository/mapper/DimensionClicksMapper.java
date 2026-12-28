package com.urlshortener.repository.mapper;

import com.urlshortener.model.DimensionClicks;
import org.jdbi.v3.core.mapper.RowMapper;
import org.jdbi.v3.core.statement.StatementContext;

import java.sql.ResultSet;
import java.sql.SQLException;

public final class DimensionClicksMapper implements RowMapper<DimensionClicks> {

    @Override
    public DimensionClicks map(ResultSet resultSet, StatementContext context) throws SQLException {
        return new DimensionClicks(resultSet.getString("value"), resultSet.getLong("clicks"));
    }
}
