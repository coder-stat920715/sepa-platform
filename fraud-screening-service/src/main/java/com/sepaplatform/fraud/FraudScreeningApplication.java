package com.sepaplatform.fraud;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

@SpringBootApplication
@ConfigurationPropertiesScan
@EntityScan(basePackages = {"com.sepaplatform.fraud", "com.sepaplatform.common.outbox"})
@EnableJpaRepositories(basePackages = {"com.sepaplatform.fraud", "com.sepaplatform.common.outbox"})
public class FraudScreeningApplication {

    public static void main(String[] args) {
        SpringApplication.run(FraudScreeningApplication.class, args);
    }
}
