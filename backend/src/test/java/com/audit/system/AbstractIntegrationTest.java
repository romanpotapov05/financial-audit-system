package com.audit.system;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.jdbc.Sql;

@SpringBootTest
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
@ContextConfiguration(initializers = TestJwtKeyInitializer.class)
@Sql("/reset-database.sql")
public abstract class AbstractIntegrationTest {
}
