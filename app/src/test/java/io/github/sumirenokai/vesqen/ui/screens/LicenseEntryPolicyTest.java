package io.github.sumirenokai.vesqen.ui.screens;

import io.github.sumirenokai.vesqen.premium.LicenseState;
import org.junit.Test;
import static org.junit.Assert.assertTrue;

public class LicenseEntryPolicyTest {
    @Test public void anActiveInstallationCanEnterAReplacementCode() {
        assertTrue("The activation form must remain available with an active license",
            LicenseEntryPolicyKt.canEnterLicenseCode(new LicenseState.Active("MPD7-YR0C-NMCS-WWM4", 4)));
    }
}
