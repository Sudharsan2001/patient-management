package com.pm.patient_service.service;

import com.pm.patient_service.dto.PatientRequestDTO;
import com.pm.patient_service.dto.PatientResponseDTO;
import com.pm.patient_service.exception.EmailAlreadyExistsException;
import com.pm.patient_service.exception.PatientNotFoundException;
import com.pm.patient_service.mapper.PatientMapper;
import com.pm.patient_service.model.Patient;
import com.pm.patient_service.repository.PatientRepository;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PatientService {
    private final PatientRepository patientRepository;
    private final BillingClient billing;
    private final PatientEvents events;

    public PatientService(PatientRepository patientRepository, BillingClient billing, PatientEvents events) {
        this.patientRepository = patientRepository;
        this.billing = billing;
        this.events = events;
    }

    public List<PatientResponseDTO> getPatients() {
        return patientRepository.findAll().stream().map(PatientMapper::toDTO).toList();
    }

    public PatientResponseDTO getPatient(UUID id) {
        return patientRepository.findById(id).map(PatientMapper::toDTO).orElseThrow(PatientService::notFound);
    }

    @Transactional
    public PatientResponseDTO createPatient(PatientRequestDTO request) {
        if (patientRepository.existsByEmail(request.getEmail())) {
            throw new EmailAlreadyExistsException("Email already exists");
        }
        Patient patient = patientRepository.saveAndFlush(PatientMapper.toModel(request));
        events.enqueue(patient.getId(), PatientEvents.Type.CREATED);
        billing.openAccount(patient.getId());
        return PatientMapper.toDTO(patient);
    }

    @Transactional
    public PatientResponseDTO updatePatient(UUID id, PatientRequestDTO request) {
        Patient patient = patientRepository.findLockedById(id).orElseThrow(PatientService::notFound);
        if (patientRepository.existsByEmailAndIdNot(request.getEmail(), id)) {
            throw new EmailAlreadyExistsException("Email already exists");
        }
        patient.setName(request.getName());
        patient.setEmail(request.getEmail());
        patient.setAddress(request.getAddress());
        patient.setDateOfBirth(LocalDate.parse(request.getDateOfBirth()));
        events.enqueue(id, PatientEvents.Type.UPDATED);
        return PatientMapper.toDTO(patient);
    }

    @Transactional
    public void deletePatient(UUID id) {
        patientRepository.findLockedById(id).ifPresent(patient -> {
            patientRepository.delete(patient);
            events.enqueue(id, PatientEvents.Type.DELETED);
        });
    }

    private static PatientNotFoundException notFound() {
        return new PatientNotFoundException("Patient not found with id");
    }
}
