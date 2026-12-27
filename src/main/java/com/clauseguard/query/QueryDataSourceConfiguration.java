package com.clauseguard.query;

import com.zaxxer.hikari.HikariDataSource;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.jdbc.DataSourceBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.transaction.PlatformTransactionManager;

import javax.sql.DataSource;
import jakarta.persistence.EntityManagerFactory;

@Configuration
public class QueryDataSourceConfiguration {
    @Bean
    @Primary
    public DataSource dataSource(
            @Value("${spring.datasource.url}") String url,
            @Value("${spring.datasource.username}") String username,
            @Value("${spring.datasource.password}") String password,
            @Value("${spring.datasource.driver-class-name}") String driverClassName) {
        return DataSourceBuilder.create().type(HikariDataSource.class)
                .url(url).username(username).password(password).driverClassName(driverClassName).build();
    }

    @Bean(name = "queryDataSource")
    public DataSource queryDataSource(
            @Value("${clauseguard.query-datasource.url}") String url,
            @Value("${clauseguard.query-datasource.username}") String username,
            @Value("${clauseguard.query-datasource.password}") String password,
            @Value("${spring.datasource.driver-class-name}") String driverClassName) {
        return DataSourceBuilder.create().type(HikariDataSource.class)
                .url(url).username(username).password(password).driverClassName(driverClassName).build();
    }

    @Bean
    public NamedParameterJdbcTemplate clauseJdbcTemplate(@Qualifier("dataSource") DataSource dataSource) {
        return new NamedParameterJdbcTemplate(dataSource);
    }

    @Bean
    public NamedParameterJdbcTemplate queryJdbcTemplate(
            @Qualifier("queryDataSource") DataSource queryDataSource) {
        return new NamedParameterJdbcTemplate(queryDataSource);
    }

    @Bean(name = "queryTransactionManager")
    public PlatformTransactionManager queryTransactionManager(
            @Qualifier("queryDataSource") DataSource queryDataSource) {
        return new DataSourceTransactionManager(queryDataSource);
    }

    @Bean(name = "transactionManager")
    @Primary
    public PlatformTransactionManager transactionManager(EntityManagerFactory entityManagerFactory) {
        return new JpaTransactionManager(entityManagerFactory);
    }
}
