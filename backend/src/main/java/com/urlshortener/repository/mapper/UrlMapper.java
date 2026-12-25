package com.urlshortener.repository.mapper;

import com.urlshortener.model.UrlRecord;
import org.jdbi.v3.core.mapper.RowMapper;
import org.jdbi.v3.core.statement.StatementContext;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;

public final class UrlMapper implements RowMapper<UrlRecord> {

    @Override
    public UrlRecord map(ResultSet resultSet, StatementContext context) throws SQLException {
        return new UrlRecord(
                resultSet.getLong("id"),
                resultSet.getString("short_code"),
                resultSet.getString("actual_url"),
                resultSet.getObject("created_at", OffsetDateTime.class).toInstant(),
                resultSet.getObject("expires_at", OffsetDateTime.class).toInstant()
        );
    }
}
