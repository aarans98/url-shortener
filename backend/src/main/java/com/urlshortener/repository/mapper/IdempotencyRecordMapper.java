package com.urlshortener.repository.mapper;

import com.urlshortener.model.IdempotencyRecord;
import org.jdbi.v3.core.mapper.RowMapper;
import org.jdbi.v3.core.statement.StatementContext;

import java.sql.ResultSet;
import java.sql.SQLException;

public final class IdempotencyRecordMapper implements RowMapper<IdempotencyRecord> {

    @Override
    public IdempotencyRecord map(ResultSet resultSet, StatementContext context) throws SQLException {
        return new IdempotencyRecord(
                resultSet.getString("request_hash"),
                resultSet.getString("short_code")
        );
    }
}
