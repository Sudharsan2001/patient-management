package com.pm.patient_service;

import com.pm.patient_service.model.Patient;
import com.pm.patient_service.repository.PatientRepository;
import com.pm.patient_service.service.BillingClient;
import com.pm.patient_service.service.BillingClient.BillingUnavailable;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class PatientServiceApplicationTests {
    @Autowired MockMvc mvc;
    @Autowired PatientRepository repository;
    @Autowired JdbcTemplate jdbc;
    @MockitoBean BillingClient billing;

    @Test
    void paginationFiltersAndReturnsFixedSizePages() throws Exception {
        for (int i = 0; i < 41; i++) {
            var patient = new Patient();
            patient.setName("Pagination %02d".formatted(i));
            patient.setEmail("page" + i + "@example.test");
            patient.setAddress("Synthetic address");
            patient.setDateOfBirth(LocalDate.of(1990, 1, 1));
            patient.setRegisteredDate(LocalDate.of(2020, 1, 1));
            repository.save(patient);
        }
        mvc.perform(get("/patients/search").param("q", "Pagination").param("page", "1"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.size").value(20))
                .andExpect(jsonPath("$.totalElements").value(41)).andExpect(jsonPath("$.totalPages").value(3))
                .andExpect(jsonPath("$.content.length()").value(20))
                .andExpect(jsonPath("$.content[0].name").value("Pagination 20"));
        mvc.perform(get("/patients/search").param("q", "Pagination").param("page", "2"))
                .andExpect(jsonPath("$.content.length()").value(1));
        mvc.perform(get("/patients/search").param("page", "-1")).andExpect(status().isBadRequest());
    }

    @Test
    void createPersistsOutboxAndInvokesBilling() throws Exception {
        mvc.perform(post("/patients").contentType(MediaType.APPLICATION_JSON).content(request("created@example.test")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.id").isString());
        UUID id = jdbc.queryForObject("SELECT id FROM patient WHERE email = ?", UUID.class, "created@example.test");
        verify(billing).openAccount(id);
        assertEquals("CREATED", jdbc.queryForObject(
                "SELECT event_type FROM patient_event_outbox WHERE patient_id = ?", String.class, id));
    }

    @Test
    void billingFailureRollsBackPatientAndEvent() throws Exception {
        long eventsBefore = jdbc.queryForObject("SELECT COUNT(*) FROM patient_event_outbox", Long.class);
        doThrow(new BillingUnavailable("billing_circuit_open", null)).when(billing).openAccount(any());
        mvc.perform(post("/patients").contentType(MediaType.APPLICATION_JSON).content(request("rollback@example.test")))
                .andExpect(status().isServiceUnavailable()).andExpect(jsonPath("$.code").value("billing_circuit_open"));
        assertEquals(0L, jdbc.queryForObject("SELECT COUNT(*) FROM patient WHERE email = ?", Long.class,
                "rollback@example.test"));
        assertEquals(eventsBefore, jdbc.queryForObject("SELECT COUNT(*) FROM patient_event_outbox", Long.class));
    }

    @Test
    void malformedDatesAndMissingPatientsReturnClientErrors() throws Exception {
        mvc.perform(post("/patients").contentType(MediaType.APPLICATION_JSON)
                .content(request("date@example.test").replace("1990-01-01", "1990-02-31")))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/patients/{id}", UUID.randomUUID())).andExpect(status().isNotFound());
    }

    private static String request(String email) {
        return """
                {"name":"Synthetic","email":"%s","address":"Synthetic address",
                 "dateOfBirth":"1990-01-01","registeredDate":"2020-01-01"}
                """.formatted(email);
    }
}
