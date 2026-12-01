package org.lamisplus.modules.dqr.repository.ahd;

import org.lamisplus.modules.dqr.domain.ahd.entity.AhdAction;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface AhdActionRepository extends JpaRepository<AhdAction, Long> {

    Optional<AhdAction> findByIdAndFacilityId(Long id, Long facilityId);

    List<AhdAction> findByFacilityIdAndPersonUuidOrderByFirstDetectedAtDesc(Long facilityId, String personUuid);
}
