package com.ccm.notes.reports;

import java.util.List;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface ReportRepository extends JpaRepository<Report, Long> {

    List<Report> findByClinicIdOrderByUploadedAtDescIdDesc(String clinicId, Pageable limit);

    List<Report> findAllByOrderByUploadedAtDescIdDesc(Pageable limit);

    @Query("select new com.ccm.notes.reports.ClinicUsageRow(r.clinicId, count(r), coalesce(sum(r.sizeBytes), 0)) "
            + "from Report r group by r.clinicId")
    List<ClinicUsageRow> usageByClinic();

    @Query("select coalesce(sum(r.sizeBytes), 0) from Report r where r.clinicId = :clinicId")
    long totalBytesForClinic(@org.springframework.data.repository.query.Param("clinicId") String clinicId);
}
