package org.lamisplus.modules.dqr.installers;

import com.foreach.across.core.annotations.Installer;
import com.foreach.across.core.installers.AcrossLiquibaseInstaller;
import org.springframework.core.annotation.Order;

// Bump the version whenever a new changeSet is added, otherwise Across skips the installer.
@Order(2)
@Installer(name = "dqr-ahd-schema",
        description = "Creates the AHD Alert Monitoring tables",
        version = 1)
public class AhdSchemaInstaller extends AcrossLiquibaseInstaller {
    public AhdSchemaInstaller() {
        super("classpath:installers/dqr/ahd/ahd-schema-1.xml");
    }
}
