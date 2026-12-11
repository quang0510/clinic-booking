package com.clinic.booking.service;

import com.clinic.booking.dto.SpecialtyResponse;
import com.clinic.booking.repository.SpecialtyRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class SpecialtyService {

    private final SpecialtyRepository specialtyRepository;

    @Transactional(readOnly = true)
    public List<SpecialtyResponse> getActiveSpecialties() {
        return specialtyRepository.findAllByIsActiveTrueOrderByNameAsc()
                .stream()
                .map(s -> new SpecialtyResponse(
                        s.getId(),
                        s.getCode(),
                        s.getName(),
                        s.getDescription(),
                        s.getIsActive()
                ))
                .toList();
    }
}
