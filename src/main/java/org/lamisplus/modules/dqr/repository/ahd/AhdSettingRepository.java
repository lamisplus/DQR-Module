package org.lamisplus.modules.dqr.repository.ahd;

import org.lamisplus.modules.dqr.domain.ahd.entity.AhdSetting;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface AhdSettingRepository extends JpaRepository<AhdSetting, String> {
    List<AhdSetting> findAllByOrderBySettingKey();
}
