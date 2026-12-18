package com.messaging;

import java.util.TimeZone;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.context.ConfigurableApplicationContext;

@SpringBootApplication(scanBasePackages = {"com.messaging.auth", "com.messaging.chat"})
@ConfigurationPropertiesScan({"com.messaging.auth", "com.messaging.chat"})
public class ProcessingApplication {

    public static void main(String[] args) {
        // The JDBC driver sends the JVM zone to Postgres, which rejects legacy ids such as "Asia/Calcutta".
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        ConfigurableApplicationContext context = SpringApplication.run(ProcessingApplication.class, args);
        // The migrate profile is run as a Kubernetes Job: apply Liquibase, then exit.
        if (context.getEnvironment().matchesProfiles("migrate")) {
            System.exit(SpringApplication.exit(context));
        }
    }
}
