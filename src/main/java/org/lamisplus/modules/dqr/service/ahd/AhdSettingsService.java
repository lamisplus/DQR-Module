package org.lamisplus.modules.dqr.service.ahd;

import lombok.RequiredArgsConstructor;
import org.lamisplus.modules.dqr.domain.ahd.AhdSettings;
import org.lamisplus.modules.dqr.domain.ahd.entity.AhdSetting;
import org.lamisplus.modules.dqr.repository.ahd.AhdSettingRepository;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class AhdSettingsService {

    private final AhdSettingRepository repository;

    public AhdSettings current() {
        Map<String, String> values = new HashMap<>();
        repository.findAll().forEach(s -> values.put(s.getSettingKey(), s.getSettingValue()));
        return AhdSettings.from(values);
    }

    public List<AhdSetting> all() {
        return repository.findAllByOrderBySettingKey();
    }
}
