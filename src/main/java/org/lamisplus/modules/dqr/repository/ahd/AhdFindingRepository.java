package org.lamisplus.modules.dqr.repository.ahd;

import org.lamisplus.modules.dqr.domain.ahd.entity.AhdFinding;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface AhdFindingRepository extends JpaRepository<AhdFinding, Long> {

    Optional<AhdFinding> findByIdAndFacilityId(Long id, Long facilityId);

    List<AhdFinding> findByFacilityIdAndPersonUuidOrderByFirstDetectedAtDesc(Long facilityId, String personUuid);
}
