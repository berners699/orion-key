package com.orionkey.license;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
public class CardLicenseStockLock {
    private final JdbcTemplate jdbc;

    public CardLicenseStockLock(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    // Reserve the same namespace for generated codes and matching legacy imports until commit.
    public void lock() {
        jdbc.query("SELECT pg_advisory_xact_lock(217058053, 1927)", rs -> {});
    }
}
