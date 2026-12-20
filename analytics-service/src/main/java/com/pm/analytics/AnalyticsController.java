package com.pm.analytics;

import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.enums.SecuritySchemeType;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.security.SecurityScheme;
import io.swagger.v3.oas.annotations.servers.Server;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

@OpenAPIDefinition(servers = @Server(url = "/"))
@SecurityScheme(name = "bearerAuth", type = SecuritySchemeType.HTTP, scheme = "bearer", bearerFormat = "JWT")
@SecurityRequirement(name = "bearerAuth")
@RestController
@RequestMapping("/analytics")
class AnalyticsController {
    private final JdbcTemplate jdbc;

    AnalyticsController(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @GetMapping("/summary")
    Summary summary() {
        return jdbc.queryForObject("""
                SELECT COUNT(CASE WHEN event_type = 'CREATED' THEN 1 END) AS created,
                    COUNT(CASE WHEN event_type = 'UPDATED' THEN 1 END) AS updated,
                    COUNT(CASE WHEN event_type = 'DELETED' THEN 1 END) AS deleted
                FROM processed_patient_event
                """, (rs, row) -> new Summary(rs.getLong("created"), rs.getLong("updated"), rs.getLong("deleted")));
    }

    @GetMapping("/activity")
    List<Activity> activity(@RequestParam(defaultValue = "7") @jakarta.validation.constraints.Min(1)
                            @jakarta.validation.constraints.Max(90) int days) {
        LocalDate start = LocalDate.now(ZoneOffset.UTC).minusDays(days - 1L);
        return jdbc.query("""
                SELECT CAST(occurred_at AT TIME ZONE 'UTC' AS DATE) AS day, event_type, COUNT(*) AS event_count
                FROM processed_patient_event
                WHERE occurred_at >= ?
                GROUP BY 1, 2 ORDER BY 1, 2
                """, (rs, row) -> new Activity(rs.getObject("day", LocalDate.class), rs.getString("event_type"),
                rs.getLong("event_count")), start.atStartOfDay().atOffset(ZoneOffset.UTC));
    }

    record Summary(long created, long updated, long deleted) {}
    record Activity(LocalDate day, String type, long count) {}
}
