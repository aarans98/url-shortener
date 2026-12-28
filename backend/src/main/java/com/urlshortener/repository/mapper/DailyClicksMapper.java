package com.urlshortener.repository.mapper;

import com.urlshortener.model.DailyClicks;
import org.jdbi.v3.core.mapper.RowMapper;
import org.jdbi.v3.core.statement.StatementContext;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;

public final class DailyClicksMapper implements RowMapper<DailyClicks> {

    @Override
    public DailyClicks map(ResultSet resultSet, StatementContext context) throws SQLException {
        return new DailyClicks(
                resultSet.getObject("stat_date", LocalDate.class),
                resultSet.getLong("clicks")
        );
    }
}
