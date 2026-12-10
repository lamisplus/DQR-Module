package org.lamisplus.modules.dqr.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;

// Same reason as CbsConfig: the AHD refresh writes thousands of rows at once in JDBC batches.
@Configuration
public class AhdConfig {

    @Bean(name = "ahdJdbcTemplate")
    public NamedParameterJdbcTemplate ahdJdbcTemplate(DataSource dataSource) {
        return new NamedParameterJdbcTemplate(dataSource);
    }

    @Bean(name = "ahdTransactionTemplate")
    public TransactionTemplate ahdTransactionTemplate(DataSource dataSource) {
        return new TransactionTemplate(new DataSourceTransactionManager(dataSource));
    }
}
