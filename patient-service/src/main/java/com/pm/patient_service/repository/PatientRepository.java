package com.pm.patient_service.repository;

import com.pm.patient_service.model.Patient;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Repository;


import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

@Repository
public interface PatientRepository extends JpaRepository<Patient, UUID> {
    Page<Patient> findByNameContainingIgnoreCaseOrEmailContainingIgnoreCase(
            String name, String email, Pageable pageable);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT patient FROM Patient patient WHERE patient.id = :id")
    Optional<Patient> findLockedById(@Param("id") UUID id);

    //Query to check email already exists in table
    boolean existsByEmail(String email);
    //Query to search database for any patients that have email or patient we try to update
    //But it will ignore the patient we're trying to update in its search results
    boolean existsByEmailAndIdNot(String email, UUID id);
}
