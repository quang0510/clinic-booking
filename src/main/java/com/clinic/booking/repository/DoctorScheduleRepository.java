package com.clinic.booking.repository;

import com.clinic.booking.entity.DoctorSchedule;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;

public interface DoctorScheduleRepository extends JpaRepository<DoctorSchedule, Long> {

    List<DoctorSchedule> findByDoctorIdAndWorkDateOrderByStartTimeAsc(Long doctorId, LocalDate workDate);
}
