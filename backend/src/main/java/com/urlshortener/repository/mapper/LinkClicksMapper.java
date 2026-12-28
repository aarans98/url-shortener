package com.urlshortener.repository.mapper;

import com.urlshortener.model.LinkClicks;
import org.jdbi.v3.core.mapper.RowMapper;
import org.jdbi.v3.core.statement.StatementContext;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;

public final class LinkClicksMapper implements RowMapper<LinkClicks> {

    @Override
    public LinkClicks map(ResultSet resultSet, StatementContext context) throws SQLException {
        OffsetDateTime lastClickedAt = resultSet.getObject("last_clicked_at", OffsetDateTime.class);
        return new LinkClicks(
                resultSet.getString("short_code"),
                resultSet.getLong("clicks"),
                lastClickedAt == null ? null : lastClickedAt.toInstant()
        );
    }
}
